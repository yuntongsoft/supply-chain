package com.supplychain.module.inquiry.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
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

    /** 报价单 Mapper */
    private final QuoteMapper quoteMapper;
    /** 报价明细 Mapper */
    private final QuoteItemMapper quoteItemMapper;
    /** 询价单 Mapper */
    private final InquiryOrderMapper inquiryOrderMapper;
    /**
     * 采购单 Mapper，取消中标前校验是否已生成采购单
     */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /** 供应商管理服务，用于查询供应商等级与履约指标 */
    private final SupplierManagementService supplierManagementService;

    /**
     * 选中报价（标记为已中标）。
     *
     * 中标状态记在报价明细上：同一份报价单可以部分商品中标，因此不能改报价单主状态。
     */
    public void selectQuote(Long quoteId, Long productId, Integer purchaseQuantity) {
        log.info("[选中报价] 开始，报价单ID: {}, 商品ID: {}, 采购数量: {}", quoteId, productId, purchaseQuantity);
        
        // 1. 查询报价单
        Quote quote = quoteMapper.selectById(quoteId);
        if (quote == null) {
            throw new BusinessException("QUOTE_NOT_FOUND", "报价单不存在");
        }
        
        // 2. 更新报价明细状态为"已中标"（商品级别）
        int updated = quoteItemMapper.update(null,
                new LambdaUpdateWrapper<QuoteItem>()
                        .set(QuoteItem::getStatus, StatusEnum.QuoteStatus.WON.getValue()) // 3-已中标
                        .set(purchaseQuantity != null && purchaseQuantity > 0, 
                             QuoteItem::getPurchaseQuantity, purchaseQuantity)
                        .eq(QuoteItem::getQuoteId, quoteId)
                        .eq(QuoteItem::getProductId, productId));
        
        if (updated == 0) {
            throw new BusinessException("QUOTE_ITEM_NOT_FOUND", 
                    String.format("未找到对应的报价明细，报价单ID: %d, 商品ID: %d", quoteId, productId));
        }
        
        // 3. 检查该报价单是否所有商品都已评标（全部中标或未中标）
        updateQuoteStatusIfNeeded(quoteId);
        
        log.info("[选中报价] 完成，报价单ID: {}, 商品ID: {} 已标记为已中标", quoteId, productId);

        // 4. 重新计算供应商统计指标（中标次数、中标率等）
        supplierManagementService.recalculateSupplierStats(quote.getSupplierId());
    }

    /**
     * 取消选中报价（取消中标状态）。
     *
     * 同时清空采购数量，避免取消后仍按旧数量生成采购单。
     */
    public void cancelQuoteSelection(Long quoteId, Long productId) {
        log.info("[取消报价选中] 开始，报价单ID: {}, 商品ID: {}", quoteId, productId);
        
        // 1. 查询报价单
        Quote quote = quoteMapper.selectById(quoteId);
        if (quote == null) {
            throw new BusinessException("QUOTE_NOT_FOUND", "报价单不存在");
        }

        Long purchaseOrderCount = purchaseOrderMapper.selectCount(
                new LambdaQueryWrapper<PurchaseOrder>()
                        .eq(PurchaseOrder::getInquiryId, quote.getInquiryId()));
        if (purchaseOrderCount != null && purchaseOrderCount > 0) {
            throw new BusinessException("OPERATION_NOT_ALLOWED",
                    "该询价单已生成采购单，不能取消中标；如需调整请先作废采购单");
        }

        // 2. 更新报价明细状态为"待评标"（商品级别，0-待评标）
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
        
        // 3. 检查该报价单是否所有商品都已评标
        updateQuoteStatusIfNeeded(quoteId);
        
        log.info("[取消报价选中] 完成，报价单ID: {}, 商品ID: {} 已标记为待评标", quoteId, productId);

        // 4. 重新计算供应商统计指标（中标次数、中标率等）
        supplierManagementService.recalculateSupplierStats(quote.getSupplierId());
    }

    /**
     * 根据明细状态自动更新报价单状态
     * 
     * 业务逻辑：
     * - 所有商品都中标 → 报价单状态 = "3-已中标"
     * - 所有商品都未中标 → 报价单状态 = "4-未中标"
     * - 部分商品中标、部分未中标 → 报价单状态 = "6-部分中标"
     * - 还有商品待评标 → 报价单状态 = "2-平台比价中"
     * - 还未开始评标 → 报价单状态 = "1-已报价"
     */
    private void updateQuoteStatusIfNeeded(Long quoteId) {
        // 1. 查询该报价单的所有明细
        List<QuoteItem> items = quoteItemMapper.selectList(
                new LambdaQueryWrapper<QuoteItem>()
                        .eq(QuoteItem::getQuoteId, quoteId));
            
        if (items == null || items.isEmpty()) {
            log.warn("[更新报价单状态] 报价单没有明细，quoteId={}", quoteId);
            return;
        }
            
        long totalCount = items.size();
            
        // 2. 统计各种状态的明细数量
        long wonCount = items.stream()
                .filter(item -> StatusEnum.QuoteStatus.WON.getValue().equals(item.getStatus())) // 3-已中标
                .count();
            
        long lostCount = items.stream()
                .filter(item -> StatusEnum.QuoteStatus.LOST.getValue().equals(item.getStatus())) // 4-未中标
                .count();
            
        long pendingCount = totalCount - wonCount - lostCount; // 待评标的数量
            
        // 3. 根据统计结果确定报价单状态
        String newStatus;
        if (pendingCount > 0) {
            // 还有商品待评标，保持"平台比价中"
            newStatus = StatusEnum.QuoteStatus.COMPARING.getValue();
        } else if (wonCount > 0 && lostCount > 0) {
            // 部分中标、部分未中标
            newStatus = StatusEnum.QuoteStatus.PARTIALLY_WON.getValue();
        } else if (wonCount == totalCount) {
            // 所有商品都中标
            newStatus = StatusEnum.QuoteStatus.WON.getValue();
        } else {
            // 所有商品都未中标
            newStatus = StatusEnum.QuoteStatus.LOST.getValue();
        }
            
        // 4. 更新报价单状态
        Quote quote = quoteMapper.selectById(quoteId);
        if (quote != null && !newStatus.equals(quote.getStatus())) {
            quote.setStatus(newStatus);
            quoteMapper.updateById(quote);
            log.info("[更新报价单状态] 报价单 {} 状态已更新: {} -> {}",
                    quoteId,
                    StatusEnum.QuoteStatus.getLabel(quote.getStatus()),
                    StatusEnum.QuoteStatus.getLabel(newStatus));
        }
    }

    /**
     * 更新询价单状态为“评标中”
     * 
     * 业务逻辑：
     * - 当采购方查看报价对比时，说明开始评标
     * - 只有当前状态是“已报价”时，才更新为“评标中”
     */
    public void updateInquiryStatusToEvaluating(Long inquiryId) {
        InquiryOrder inquiry = inquiryOrderMapper.selectById(inquiryId);
        if (inquiry == null) {
            log.warn("[更新询价单状态] 询价单不存在，inquiryId={}", inquiryId);
            return;
        }
        
        // 只有当前状态是“已报价(1)”时，才更新为“评标中(2)”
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
