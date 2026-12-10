package com.supplychain.module.inquiry.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 报价明细采购价与实际供货量维护
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InquiryPriceSupport {

    private final QuoteItemMapper quoteItemMapper;
    private final QuoteMapper quoteMapper;
    private final InquiryOrderMapper inquiryOrderMapper;
    private final InquiryOrderItemMapper inquiryOrderItemMapper;
    private final SupplierMapper supplierMapper;

    /**
     * 更新报价明细的采购价，采购价须大于 0
     *
     * @param quoteItemId   报价明细ID
     * @param purchasePrice 采购单价（元）
     */
    public void updateQuoteItemPurchasePrice(Long quoteItemId, BigDecimal purchasePrice) {
        log.info("[更新采购价] quoteItemId: {}, purchasePrice: {}", quoteItemId, purchasePrice);
        if (quoteItemId == null || purchasePrice == null) {
            throw new BusinessException("PARAM_MISSING", "报价明细ID与采购价不能为空");
        }
        if (purchasePrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("PARAM_INVALID", "采购价必须大于0");
        }
        int affected = quoteItemMapper.update(null,
                new LambdaUpdateWrapper<QuoteItem>()
                        .set(QuoteItem::getPurchasePrice, DecimalScale.price(purchasePrice))
                        .eq(QuoteItem::getId, quoteItemId));
        if (affected == 0) {
            throw new BusinessException("RESOURCE_NOT_FOUND", "报价明细不存在");
        }
    }

    /**
     * 更新报价明细的实际供货量，允许为 0 但不能为负
     *
     * @param quoteItemId          报价明细ID
     * @param actualSupplyQuantity 实际可供货数量
     */
    public void updateQuoteItemActualSupplyQuantity(Long quoteItemId, BigDecimal actualSupplyQuantity) {
        log.info("[更新实际供货量] quoteItemId: {}, actualSupplyQuantity: {}", quoteItemId, actualSupplyQuantity);
        if (quoteItemId == null || actualSupplyQuantity == null) {
            throw new BusinessException("PARAM_MISSING", "报价明细ID与实际供货量不能为空");
        }
        if (actualSupplyQuantity.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("PARAM_INVALID", "实际供货量不能为负数");
        }
        int affected = quoteItemMapper.update(null,
                new LambdaUpdateWrapper<QuoteItem>()
                        .set(QuoteItem::getActualSupplyQuantity, DecimalScale.quantity(actualSupplyQuantity))
                        .eq(QuoteItem::getId, quoteItemId));
        if (affected == 0) {
            throw new BusinessException("RESOURCE_NOT_FOUND", "报价明细不存在");
        }
    }

    public void updateQuoteItemPurchasePrices(Map<Long, BigDecimal> purchasePrices) {
        if (purchasePrices == null || purchasePrices.isEmpty()) {
            return;
        }
        purchasePrices.forEach(this::updateQuoteItemPurchasePrice);
    }

    public void updateQuoteItemActualSupplyQuantities(Map<Long, BigDecimal> quantities) {
        if (quantities == null || quantities.isEmpty()) {
            return;
        }
        quantities.forEach(this::updateQuoteItemActualSupplyQuantity);
    }

    public void manualSetQuoteItemPrice(Long inquiryId, Long supplierId, Long productId,
                                        BigDecimal unitPrice, BigDecimal actualSupplyQuantity) {
        log.info("[采购员设定采购价] inquiryId: {}, supplierId: {}, productId: {}, unitPrice: {}, actualSupplyQuantity: {}",
                inquiryId, supplierId, productId, unitPrice, actualSupplyQuantity);

        if (unitPrice == null || unitPrice.compareTo(new BigDecimal("0.01")) < 0) {
            throw new BusinessException("PARAM_INVALID", "采购单价必须大于等于 0.01 元");
        }

        Quote quote = quoteMapper.selectOne(
                new LambdaQueryWrapper<Quote>()
                        .eq(Quote::getInquiryId, inquiryId)
                        .eq(Quote::getSupplierId, supplierId)
                        .eq(Quote::getDeleted, 0));
        if (quote == null) {
            InquiryOrder inquiry = inquiryOrderMapper.selectById(inquiryId);
            if (inquiry == null) throw new BusinessException("RESOURCE_NOT_FOUND", "询价单不存在");
            Supplier supplier = supplierMapper.selectById(supplierId);
            if (supplier == null) throw new BusinessException("RESOURCE_NOT_FOUND", "供应商不存在");

            quote = new Quote();
            quote.setInquiryId(inquiryId);
            quote.setSupplierId(supplierId);
            quote.setSupplierName(supplier.getSupplierName());
            quote.setStatus(StatusEnum.QuoteStatus.PENDING_QUOTE.getValue());
            quoteMapper.insert(quote);
            log.info("[采购员设定采购价] 创建报价单: quoteId={}", quote.getId());
        }

        QuoteItem quoteItem = quoteItemMapper.selectOne(
                new LambdaQueryWrapper<QuoteItem>()
                        .eq(QuoteItem::getQuoteId, quote.getId())
                        .eq(QuoteItem::getProductId, productId)
                        .eq(QuoteItem::getDeleted, 0));
        if (quoteItem == null) {
            InquiryOrderItem inquiryItem = inquiryOrderItemMapper.selectOne(
                    new LambdaQueryWrapper<InquiryOrderItem>()
                            .eq(InquiryOrderItem::getInquiryId, inquiryId)
                            .eq(InquiryOrderItem::getProductId, productId)
                            .eq(InquiryOrderItem::getDeleted, 0));
            if (inquiryItem == null) throw new BusinessException("RESOURCE_NOT_FOUND", "询价明细不存在");

            quoteItem = new QuoteItem();
            quoteItem.setQuoteId(quote.getId());
            quoteItem.setInquiryItemId(inquiryItem.getId());
            quoteItem.setProductId(productId);
            quoteItem.setProductName(inquiryItem.getProductName());
            quoteItem.setProductCode(inquiryItem.getProductCode());
            quoteItem.setSpecification(inquiryItem.getSpecification());
            quoteItem.setUnit(inquiryItem.getUnit());
            quoteItem.setQuantity(inquiryItem.getQuantity());
            quoteItemMapper.insert(quoteItem);
            log.info("[采购员设定采购价] 创建报价明细: quoteItemId={}", quoteItem.getId());
        }

        QuoteItem updateItem = new QuoteItem();
        updateItem.setId(quoteItem.getId());
        updateItem.setUnitPrice(DecimalScale.price(unitPrice));
        updateItem.setActualSupplyQuantity(DecimalScale.quantity(actualSupplyQuantity));
        updateItem.setMaxSupplyQuantity(DecimalScale.quantity(actualSupplyQuantity));
        updateItem.setSubtotal(DecimalScale.subtotal(unitPrice, actualSupplyQuantity));
        quoteItemMapper.updateById(updateItem);

        log.info("[采购员设定采购价] 完成: quoteItemId={}, unitPrice={}, actualSupplyQuantity={}",
                quoteItem.getId(), unitPrice, actualSupplyQuantity);
    }
}
