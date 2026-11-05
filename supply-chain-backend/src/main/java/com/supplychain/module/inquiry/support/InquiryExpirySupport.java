package com.supplychain.module.inquiry.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 询价单过期检查与状态批量更新
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InquiryExpirySupport {

    /** 询价单 Mapper */
    private final InquiryOrderMapper inquiryOrderMapper;
    /** 报价单 Mapper */
    private final QuoteMapper quoteMapper;
    /** 报价明细 Mapper */
    private final QuoteItemMapper quoteItemMapper;
    /** 分布式锁，防止多实例重复执行过期检查 */
    private final DistributedLock distributedLock;

    /**
     * 处理过期询价单
     * 使用批量更新代替循环单条更新
     * 并发安全：添加分布式锁，防止多实例重复执行
     */
    public void processExpiredInquiries() {
        // 使用分布式锁，防止多实例重复执行
        boolean locked = distributedLock.tryLock("processExpiredInquiries", 300); // 5分钟超时
        if (!locked) {
            log.warn("[过期检查] 其他实例正在执行，跳过本次调度");
            return;
        }

        try {
            log.info("[过期检查] 开始检查过期询价单");

            LocalDateTime now = LocalDateTime.now();

            // 直接查询已过期的询价单（使用数据库条件过滤）
            List<InquiryOrder> expiredOrders = inquiryOrderMapper.selectList(
                    new LambdaQueryWrapper<InquiryOrder>()
                            .ne(InquiryOrder::getStatus, StatusEnum.InquiryStatus.COMPLETED.getValue())
                            .ne(InquiryOrder::getStatus, StatusEnum.InquiryStatus.CLOSED.getValue())
                            .ne(InquiryOrder::getStatus, StatusEnum.InquiryStatus.EXPIRED.getValue())
                            .lt(InquiryOrder::getDeadline, now));

            if (expiredOrders.isEmpty()) {
                log.debug("[过期检查] 无过期询价单");
                return;
            }

            // 已有中标明细的询价单仍在锁定/建单流程中，置为过期会让已定标数据失去归属
            Set<Long> awardedInquiryIds = findAwardedInquiryIds(
                    expiredOrders.stream().map(InquiryOrder::getId).collect(Collectors.toList()));
            if (!awardedInquiryIds.isEmpty()) {
                expiredOrders.removeIf(order -> awardedInquiryIds.contains(order.getId()));
                log.info("[过期检查] 跳过已定标询价单 {} 张", awardedInquiryIds.size());
            }
            if (expiredOrders.isEmpty()) {
                log.debug("[过期检查] 剩余询价单均已定标，无需过期");
                return;
            }

            List<Long> expiredInquiryIds = expiredOrders.stream()
                    .map(InquiryOrder::getId)
                    .collect(Collectors.toList());

            // 批量更新询价单状态
            batchUpdateInquiryStatus(expiredInquiryIds, StatusEnum.InquiryStatus.EXPIRED.getValue(), now);

            // 批量更新报价单状态
            batchUpdateQuoteStatus(expiredInquiryIds, StatusEnum.QuoteStatus.EXPIRED.getValue());

            log.info("[过期检查] 处理完成，共 {} 张询价单过期", expiredOrders.size());
        } finally {
            // 确保释放锁
            distributedLock.unlock("processExpiredInquiries");
        }
    }

    /**
     * 找出存在中标明细的询价单，用于在过期处理时跳过已定标数据
     */
    private Set<Long> findAwardedInquiryIds(List<Long> inquiryIds) {
        if (inquiryIds.isEmpty()) {
            return Collections.emptySet();
        }
        List<Quote> quotes = quoteMapper.selectList(new LambdaQueryWrapper<Quote>()
                .in(Quote::getInquiryId, inquiryIds));
        if (quotes.isEmpty()) {
            return Collections.emptySet();
        }
        Map<Long, Long> inquiryIdByQuoteId = quotes.stream()
                .collect(Collectors.toMap(Quote::getId, Quote::getInquiryId, (a, b) -> a));

        Set<Long> wonQuoteIds = quoteItemMapper.selectList(new LambdaQueryWrapper<QuoteItem>()
                        .in(QuoteItem::getQuoteId, inquiryIdByQuoteId.keySet())
                        .eq(QuoteItem::getStatus, StatusEnum.QuoteStatus.WON.getValue()))
                .stream()
                .map(QuoteItem::getQuoteId)
                .collect(Collectors.toSet());

        return wonQuoteIds.stream()
                .map(inquiryIdByQuoteId::get)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    /**
     * 批量更新询价单状态
     */
    private void batchUpdateInquiryStatus(List<Long> inquiryIds, String status, LocalDateTime expireTime) {
        if (inquiryIds.isEmpty()) {
            return;
        }
        
        inquiryOrderMapper.update(null,
                new LambdaUpdateWrapper<InquiryOrder>()
                        .set(InquiryOrder::getStatus, status)
                        .set(InquiryOrder::getExpireTime, expireTime)
                        .in(InquiryOrder::getId, inquiryIds));
    }

    /**
     * 批量更新报价单状态
     */
    private void batchUpdateQuoteStatus(List<Long> inquiryIds, String status) {
        if (inquiryIds.isEmpty()) {
            return;
        }
        
        quoteMapper.update(null,
                new LambdaUpdateWrapper<Quote>()
                        .set(Quote::getStatus, status)
                        .in(Quote::getInquiryId, inquiryIds)
                        .in(Quote::getStatus, 
                                StatusEnum.QuoteStatus.PENDING_QUOTE.getValue(),
                                StatusEnum.QuoteStatus.QUOTED.getValue()));
    }

    /**
     * 手动设置询价单为过期状态
     */
    public void expireInquiry(Long id) {
        log.info("[手动过期] 开始，询价单ID: {}", id);
        
        InquiryOrder order = inquiryOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("INQUIRY_NOT_FOUND", "询价单不存在");
        }

        String currentStatus = order.getStatus();
        if (StatusEnum.InquiryStatus.COMPLETED.getValue().equals(currentStatus) ||
            StatusEnum.InquiryStatus.CLOSED.getValue().equals(currentStatus) ||
            StatusEnum.InquiryStatus.EXPIRED.getValue().equals(currentStatus)) {
            throw new BusinessException("INVALID_STATUS", "询价单当前状态不允许设置为过期");
        }

        LocalDateTime now = LocalDateTime.now();
        
        // 更新询价单状态
        batchUpdateInquiryStatus(Collections.singletonList(id), StatusEnum.InquiryStatus.EXPIRED.getValue(), now);

        // 更新相关报价单状态
        batchUpdateQuoteStatus(Collections.singletonList(id), StatusEnum.QuoteStatus.EXPIRED.getValue());
        
        log.info("[手动过期] 询价单 {} 已设置为过期", order.getInquiryNo());
    }
}
