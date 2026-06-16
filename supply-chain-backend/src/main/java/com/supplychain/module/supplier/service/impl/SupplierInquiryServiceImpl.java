package com.supplychain.module.supplier.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.inquiry.dto.SupplierInquiryDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.system.entity.SysNotification;
import com.supplychain.module.system.mapper.SysNotificationMapper;
import com.supplychain.module.supplier.service.SupplierInquiryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 供应商询价 Service 实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierInquiryServiceImpl implements SupplierInquiryService {

    private final InquiryOrderMapper inquiryOrderMapper;
    private final InquiryOrderItemMapper inquiryOrderItemMapper;
    private final QuoteMapper quoteMapper;
    private final SysNotificationMapper sysNotificationMapper;
    private final QuoteItemMapper quoteItemMapper;

    @Override
    public PageResult<SupplierInquiryDTO> getList(PageParam param, String status, Long supplierId) {
        log.info("========== 开始查询询价单列表 ==========");
        
        // 先查询该供应商的所有报价记录，获取询价单ID列表
        List<Quote> supplierQuotes = quoteMapper.selectList(
                new LambdaQueryWrapper<Quote>()
                        .eq(Quote::getSupplierId, supplierId));
        List<Long> inquiryIds = supplierQuotes.stream()
                .map(Quote::getInquiryId)
                .distinct()
                .collect(Collectors.toList());

        if (inquiryIds.isEmpty()) {
            return PageResult.of(new ArrayList<>(), 0L, param.getPageNum(), param.getPageSize());
        }

        // 只查询该供应商关联的询价单
        Page<InquiryOrder> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<InquiryOrder> wrapper = new LambdaQueryWrapper<InquiryOrder>()
                .in(InquiryOrder::getId, inquiryIds)
                .orderByDesc(InquiryOrder::getCreateTime);
        Page<InquiryOrder> result = inquiryOrderMapper.selectPage(page, wrapper);

        // 转换为DTO
        List<SupplierInquiryDTO> dtoList = new ArrayList<>();
        for (InquiryOrder inquiry : result.getRecords()) {
            SupplierInquiryDTO dto = convertToDTO(inquiry, supplierId);
            dtoList.add(dto);
        }

        return PageResult.of(dtoList, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public SupplierInquiryDTO getDetail(Long id, Long supplierId) {
        // 校验该供应商是否有权查看此询价单
        Quote quote = quoteMapper.selectOne(
                new LambdaQueryWrapper<Quote>()
                        .eq(Quote::getInquiryId, id)
                        .eq(Quote::getSupplierId, supplierId));
        if (quote == null) {
            throw new RuntimeException("无权查看此询价单");
        }

        // 查询询价单基本信息
        InquiryOrder inquiry = inquiryOrderMapper.selectById(id);
        if (inquiry == null) {
            throw new RuntimeException("询价单不存在");
        }
        
        // 转换为DTO
        SupplierInquiryDTO dto = convertToDTO(inquiry, supplierId);
        
        // ⭐ 查询该供应商的报价明细（而非询价单明细）
        List<QuoteItem> quoteItems = quoteItemMapper.selectList(
                new LambdaQueryWrapper<QuoteItem>()
                        .eq(QuoteItem::getQuoteId, quote.getId()));
        
        // ⭐ 将报价明细转换为询价单明细格式（兼容前端）
        List<InquiryOrderItem> items = quoteItems.stream().map(qi -> {
            InquiryOrderItem item = new InquiryOrderItem();
            item.setId(qi.getInquiryItemId());
            item.setInquiryId(inquiry.getId());
            item.setProductId(qi.getProductId());
            item.setProductName(qi.getProductName());
            item.setProductCode(qi.getProductCode());
            item.setSpecification(qi.getSpecification());
            item.setUnit(qi.getUnit());
            item.setQuantity(qi.getQuantity());
            return item;
        }).collect(java.util.stream.Collectors.toList());
        
        dto.setItems(items);
        
        return dto;
    }

    @Override
    public Long getUnreadCount(Long supplierId) {
        return sysNotificationMapper.selectCount(
                new LambdaQueryWrapper<SysNotification>()
                        .eq(SysNotification::getIsRead, 0)
                        .eq(SysNotification::getReceiverType, 1)
                        .eq(SysNotification::getReceiverId, supplierId)
                        .eq(SysNotification::getNotifyType, "inquiry"));
    }

    @Override
    public Map<String, Long> getStats(Long supplierId) {
        // 查询该供应商的所有报价记录
        List<Quote> allQuotes = quoteMapper.selectList(
                new LambdaQueryWrapper<Quote>()
                        .eq(Quote::getSupplierId, supplierId));
        
        // 统计各状态数量
        long pending = allQuotes.stream().filter(q -> StatusEnum.QuoteStatus.PENDING_QUOTE.getValue().equals(q.getStatus())).count();
        long quoted = allQuotes.stream().filter(q -> StatusEnum.QuoteStatus.QUOTED.getValue().equals(q.getStatus())).count();
        long won = allQuotes.stream()
                .filter(q -> StatusEnum.QuoteStatus.WON.getValue().equals(q.getStatus()) ||
                        StatusEnum.QuoteStatus.PARTIALLY_WON.getValue().equals(q.getStatus()))
                .count();

        Map<String, Long> stats = new HashMap<>();
        stats.put("pending", pending);
        stats.put("quoted", quoted);
        stats.put("won", won);

        return stats;
    }

    /**
     * 将询价单实体转换为DTO对象
     */
    private SupplierInquiryDTO convertToDTO(InquiryOrder inquiry, Long supplierId) {
        SupplierInquiryDTO dto = new SupplierInquiryDTO();
        dto.setId(inquiry.getId());
        dto.setOrderNo(inquiry.getInquiryNo());
        dto.setTitle("采购询价单");
        dto.setDeadline(inquiry.getDeadline());
        dto.setSupplyRequirement(inquiry.getSupplyRequirement());
        dto.setStatus(inquiry.getStatus());
        // 格式化截止时间
        if (inquiry.getDeadline() != null) {
            dto.setDeadlineText(inquiry.getDeadline().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
            // 计算倒计时
            LocalDateTime now = LocalDateTime.now();
            if (inquiry.getDeadline().isAfter(now)) {
                Duration duration = Duration.between(now, inquiry.getDeadline());
                long hours = duration.toHours();
                long minutes = duration.toMinutes() % 60;
                long seconds = duration.getSeconds() % 60;
                dto.setCountdown(String.format("%02d:%02d:%02d", hours, minutes, seconds));
            } else {
                dto.setCountdown("已截止");
            }
        }
        // 查询该供应商的报价记录
        Quote quote = quoteMapper.selectOne(
                new LambdaQueryWrapper<Quote>()
                        .eq(Quote::getInquiryId, inquiry.getId())
                        .eq(Quote::getSupplierId, supplierId));
        // 查询商品明细
        List<QuoteItem> items = quoteItemMapper.selectList(
                new LambdaQueryWrapper<QuoteItem>()
                        .eq(QuoteItem::getQuoteId, quote.getId()));
        dto.setProductCount(items.size());
        dto.setTotalQuantity(items.stream()
                .map(QuoteItem::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        // 商品摘要
        if (!items.isEmpty()) {
            dto.setProductSummary(items.get(0).getProductName());
            if (items.size() > 1) {
                dto.setProductSummary(dto.getProductSummary() + " 等" + items.size() + "项");
            }
        }
        if (quote != null) {
            dto.setQuotedPrice(quote.getTotalAmount());
            dto.setQuoteStatus(quote.getStatus());
            dto.setQuoteSubmitTime(quote.getQuoteSubmitTime());
        } else {
            dto.setQuoteStatus(StatusEnum.QuoteStatus.PENDING_QUOTE.getValue());
        }
        
        return dto;
    }
}
