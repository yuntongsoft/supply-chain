package com.supplychain.module.inquiry.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.supplychain.common.ai.AiAdoptionSupport;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.supplier.service.SupplierManagementService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 询价单定标：报价选中、取消选中与相关状态回写
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InquiryAwardSupport {

    private final QuoteMapper quoteMapper;
    private final QuoteItemMapper quoteItemMapper;
    private final InquiryOrderMapper inquiryOrderMapper;
    /**
     * 采购单 Mapper，取消中标前校验是否已生成采购单
     */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /** 供应商管理服务，用于查询供应商等级与履约指标 */
    private final SupplierManagementService supplierManagementService;
    /** AI 采纳回写：定标确认/取消中标都要同步 ai_task_log 的处置状态 */
    private final AiAdoptionSupport aiAdoptionSupport;

    /**
     * 选中报价（标记为已中标）。
     *
     * 中标状态记在报价明细上：同一份报价单可以部分商品中标，因此不能改报价单主状态。
     * 同一询价单的同一商品只保留一个中标供应商，选中后其余报价明细置为未中标。
     */
    public void selectQuote(Long quoteId, Long productId, Integer purchaseQuantity, Long aiTaskId) {
        log.info("[选中报价] 开始，报价单ID: {}, 商品ID: {}, 采购数量: {}", quoteId, productId, purchaseQuantity);

        Quote quote = quoteMapper.selectById(quoteId);
        if (quote == null) {
            throw new BusinessException("QUOTE_NOT_FOUND", "报价单不存在");
        }
        if (StatusEnum.QuoteStatus.CLOSED.getValue().equals(quote.getStatus())
                || StatusEnum.QuoteStatus.EXPIRED.getValue().equals(quote.getStatus())) {
            throw new BusinessException("OPERATION_NOT_ALLOWED", "报价单已关闭或已过期，不能选中");
        }

        InquiryOrder inquiry = lockInquiryForAward(quote.getInquiryId());
        if (purchaseOrderMapper.selectCount(new LambdaQueryWrapper<PurchaseOrder>()
                .eq(PurchaseOrder::getInquiryId, inquiry.getId())) > 0) {
            throw new BusinessException("OPERATION_NOT_ALLOWED",
                    "该询价单已生成采购单，不能调整中标结果；数量差异请在收货时按实收登记，履约异常请走异常处理");
        }

        int updated = quoteItemMapper.update(null,
                new LambdaUpdateWrapper<QuoteItem>()
                        .set(QuoteItem::getStatus, StatusEnum.QuoteStatus.WON.getValue())
                        .set(purchaseQuantity != null && purchaseQuantity > 0, 
                             QuoteItem::getPurchaseQuantity, purchaseQuantity)
                        .eq(QuoteItem::getQuoteId, quoteId)
                        .eq(QuoteItem::getProductId, productId));
        
        if (updated == 0) {
            throw new BusinessException("QUOTE_ITEM_NOT_FOUND", 
                    String.format("未找到对应的报价明细，报价单ID: %d, 商品ID: %d", quoteId, productId));
        }

        List<Long> siblingQuoteIds = quoteMapper.selectList(new LambdaQueryWrapper<Quote>()
                        .select(Quote::getId)
                        .eq(Quote::getInquiryId, inquiry.getId())
                        .ne(Quote::getId, quoteId))
                .stream()
                .map(Quote::getId)
                .toList();
        if (!siblingQuoteIds.isEmpty()) {
            int lost = quoteItemMapper.update(null,
                    new LambdaUpdateWrapper<QuoteItem>()
                            .set(QuoteItem::getStatus, StatusEnum.QuoteStatus.LOST.getValue())
                            .set(QuoteItem::getPurchaseQuantity, null)
                            .in(QuoteItem::getQuoteId, siblingQuoteIds)
                            .eq(QuoteItem::getProductId, productId));
            if (lost > 0) {
                log.info("[选中报价] 商品 {} 的其余 {} 家供应商报价已置为未中标", productId, siblingQuoteIds.size());
                siblingQuoteIds.forEach(this::updateQuoteStatusIfNeeded);
            }
        }
        
        updateQuoteStatusIfNeeded(quoteId);

        log.info("[选中报价] 完成，报价单ID: {}, 商品ID: {} 已标记为已中标", quoteId, productId);

        supplierManagementService.recalculateSupplierStats(quote.getSupplierId());
        aiAdoptionSupport.adopt(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, inquiry.getId(),
                aiTaskId, LoginUserUtil.getOperatorId());
    }

    /**
     * 取消选中报价（取消中标状态）。
     *
     * 同时清空采购数量，避免取消后仍按旧数量生成采购单。
     * 失效回退放在外层：内层有若干条抛异常出口，只有真正取消成功才该把已采纳行退回。
     */
    public void cancelQuoteSelection(Long quoteId, Long productId) {
        InquiryOrder inquiry = doCancelQuoteSelection(quoteId, productId);
        aiAdoptionSupport.invalidate(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, inquiry.getId(),
                null, "取消中标，评标建议退回待处置");
    }

    private InquiryOrder doCancelQuoteSelection(Long quoteId, Long productId) {
        log.info("[取消报价选中] 开始，报价单ID: {}, 商品ID: {}", quoteId, productId);
        
        Quote quote = quoteMapper.selectById(quoteId);
        if (quote == null) {
            throw new BusinessException("QUOTE_NOT_FOUND", "报价单不存在");
        }

        InquiryOrder inquiry = lockInquiryForAward(quote.getInquiryId());
        if (purchaseOrderMapper.selectCount(new LambdaQueryWrapper<PurchaseOrder>()
                .eq(PurchaseOrder::getInquiryId, inquiry.getId())) > 0) {
            throw new BusinessException("OPERATION_NOT_ALLOWED",
                    "该询价单已生成采购单，不能取消中标；数量差异请在收货时按实收登记，履约异常请走异常处理");
        }

        int updated = quoteItemMapper.update(null,
                new LambdaUpdateWrapper<QuoteItem>()
                        .set(QuoteItem::getStatus, StatusEnum.QuoteStatus.PENDING_QUOTE.getValue())
                        .set(QuoteItem::getPurchaseQuantity, null)
                        .eq(QuoteItem::getQuoteId, quoteId)
                        .eq(QuoteItem::getProductId, productId));
        
        if (updated == 0) {
            throw new BusinessException("QUOTE_ITEM_NOT_FOUND", 
                    String.format("未找到对应的报价明细，报价单ID: %d, 商品ID: %d", quoteId, productId));
        }
        
        updateQuoteStatusIfNeeded(quoteId);
        
        log.info("[取消报价选中] 完成，报价单ID: {}, 商品ID: {} 已标记为待评标", quoteId, productId);

        supplierManagementService.recalculateSupplierStats(quote.getSupplierId());
        return inquiry;
    }

    /**
     * 锁定并校验询价单：行锁串行化同一询价单下的定标与取消，避免并发改动互相覆盖；
     * 已完成、已关闭、已过期的询价单不允许再调整中标结果。
     */
    private InquiryOrder lockInquiryForAward(Long inquiryId) {
        InquiryOrder inquiry = inquiryId == null ? null : inquiryOrderMapper.selectOne(
                new LambdaQueryWrapper<InquiryOrder>()
                        .eq(InquiryOrder::getId, inquiryId)
                        .last("FOR UPDATE"));
        if (inquiry == null) {
            throw new BusinessException("INQUIRY_NOT_FOUND", "报价单关联的询价单不存在");
        }
        String status = inquiry.getStatus();
        if (StatusEnum.InquiryStatus.COMPLETED.getValue().equals(status)
                || StatusEnum.InquiryStatus.CLOSED.getValue().equals(status)
                || StatusEnum.InquiryStatus.EXPIRED.getValue().equals(status)) {
            throw new BusinessException("OPERATION_NOT_ALLOWED",
                    "询价单" + StatusEnum.InquiryStatus.getLabel(status) + "，不能调整中标结果");
        }
        return inquiry;
    }

    /**
     * 根据明细状态回写报价单状态：有商品待评标时为平台比价中；全部评标完成后，
     * 按中标/未中标的组合落到已中标、未中标或部分中标。
     */
    private void updateQuoteStatusIfNeeded(Long quoteId) {
        List<QuoteItem> items = quoteItemMapper.selectList(
                new LambdaQueryWrapper<QuoteItem>()
                        .eq(QuoteItem::getQuoteId, quoteId));
            
        if (items == null || items.isEmpty()) {
            log.warn("[更新报价单状态] 报价单没有明细，quoteId={}", quoteId);
            return;
        }
            
        long totalCount = items.size();
            
        long wonCount = items.stream()
                .filter(item -> StatusEnum.QuoteStatus.WON.getValue().equals(item.getStatus()))
                .count();
            
        long lostCount = items.stream()
                .filter(item -> StatusEnum.QuoteStatus.LOST.getValue().equals(item.getStatus()))
                .count();
            
        long pendingCount = totalCount - wonCount - lostCount;
            
        String newStatus;
        if (pendingCount > 0) {
            // 只要还有商品没定标，整单就停留在比价中，不能提前落到中标/未中标
            newStatus = StatusEnum.QuoteStatus.COMPARING.getValue();
        } else if (wonCount > 0 && lostCount > 0) {
            newStatus = StatusEnum.QuoteStatus.PARTIALLY_WON.getValue();
        } else if (wonCount == totalCount) {
            newStatus = StatusEnum.QuoteStatus.WON.getValue();
        } else {
            newStatus = StatusEnum.QuoteStatus.LOST.getValue();
        }
            
        Quote quote = quoteMapper.selectById(quoteId);
        if (quote != null && !newStatus.equals(quote.getStatus())) {
            String oldStatus = quote.getStatus();
            quote.setStatus(newStatus);
            quoteMapper.updateById(quote);
            log.info("[更新报价单状态] 报价单 {} 状态已更新: {} -> {}",
                    quoteId,
                    StatusEnum.QuoteStatus.getLabel(oldStatus),
                    StatusEnum.QuoteStatus.getLabel(newStatus));
        }
    }

    /**
     * 采购方查看报价对比即视为开始评标，仅把“已报价”推进到“评标中”，其余状态不动
     */
    public void updateInquiryStatusToEvaluating(Long inquiryId) {
        InquiryOrder inquiry = inquiryOrderMapper.selectById(inquiryId);
        if (inquiry == null) {
            log.warn("[更新询价单状态] 询价单不存在，inquiryId={}", inquiryId);
            return;
        }
        
        if (StatusEnum.InquiryStatus.QUOTED.getValue().equals(inquiry.getStatus())) {
            inquiry.setStatus(StatusEnum.InquiryStatus.EVALUATING.getValue());
            inquiryOrderMapper.updateById(inquiry);
            log.info("[更新询价单状态] 询价单 {} 状态已更新: {} -> {}",
                    inquiry.getInquiryNo(),
                    StatusEnum.InquiryStatus.QUOTED.getLabel(),
                    StatusEnum.InquiryStatus.EVALUATING.getLabel());
        } else {
            log.debug("[更新询价单状态] 询价单 {} 当前状态为 {}，无需更新",
                    inquiry.getInquiryNo(),
                    StatusEnum.InquiryStatus.getLabel(inquiry.getStatus()));
        }
    }
}
