package com.supplychain.module.supplier.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.supplier.dto.SupplierBoundProductDTO;
import com.supplychain.module.supplier.dto.SupplierOrderRecordDTO;
import com.supplychain.module.supplier.dto.SupplierQuoteRecordDTO;
import com.supplychain.module.supplier.dto.SupplierStatisticsDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.supplier.service.SupplierManagementService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 供应商管理 Service 实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierManagementServiceImpl implements SupplierManagementService {

    private final SupplierMapper supplierMapper;
    private final ProductSupplierBindingMapper productSupplierBindingMapper;
    private final ProductMapper productMapper;
    private final QuoteMapper quoteMapper;
    private final QuoteItemMapper quoteItemMapper;
    private final InquiryOrderMapper inquiryOrderMapper;
    private final PurchaseOrderMapper purchaseOrderMapper;
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;

    @Override
    public List<Supplier> getSuppliersByProducts(String productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return new ArrayList<>();
        }
        List<Long> ids = new ArrayList<>();
        for (String id : productIds.split(",")) {
            try {
                ids.add(Long.parseLong(id.trim()));
            } catch (NumberFormatException e) {
                // skip invalid id
            }
        }
        if (ids.isEmpty()) {
            return new ArrayList<>();
        }
        List<Long> supplierIds = productSupplierBindingMapper.selectList(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .in(ProductSupplierBinding::getProductId, ids)
                        .eq(ProductSupplierBinding::getStatus, 0)
        ).stream()
                .map(ProductSupplierBinding::getSupplierId)
                .distinct()
                .collect(Collectors.toList());
        if (supplierIds.isEmpty()) {
            return new ArrayList<>();
        }
        // ⭐ 批量查询供应商，避免循环内逐条selectById
        List<Supplier> suppliers = supplierMapper.selectBatchIds(supplierIds).stream()
                .filter(s -> StatusEnum.CommontStatus.ENABLED.getValue().equals(s.getStatus()))
                .collect(Collectors.toList());
        return suppliers;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void toggleStatus(Long id, String status) {
        Supplier supplier = new Supplier();
        supplier.setId(id);
        supplier.setStatus(status);
        supplierMapper.updateById(supplier);
    }


    @Override
    public List<SupplierBoundProductDTO> getBoundProducts(Long supplierId) {
        List<ProductSupplierBinding> bindings = productSupplierBindingMapper.selectList(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .eq(ProductSupplierBinding::getSupplierId, supplierId)
        );

        if (bindings.isEmpty()) {
            return new ArrayList<>();
        }

        List<Long> productIds = bindings.stream()
                .map(ProductSupplierBinding::getProductId)
                .collect(Collectors.toList());

        Map<Long, Product> productMap = productMapper.selectBatchIds(productIds).stream()
                .collect(Collectors.toMap(Product::getId, p -> p));

        List<SupplierBoundProductDTO> result = new ArrayList<>();
        for (ProductSupplierBinding binding : bindings) {
            SupplierBoundProductDTO dto = new SupplierBoundProductDTO();
            dto.setId(binding.getId());
            dto.setProductId(binding.getProductId());
            dto.setSupplierType(binding.getSupplierType());
            dto.setSupplyPrice(binding.getSupplyPrice());
            dto.setSupplyCycle(binding.getSupplyCycle());
            dto.setStatus(binding.getStatus());

            Product product = productMap.get(binding.getProductId());
            if (product != null) {
                dto.setProductName(product.getProductName());
                dto.setProductCode(product.getProductCode());
                dto.setSpecification(product.getSpecification());
                dto.setUnit(product.getUnit());
            }
            result.add(dto);
        }
        return result;
    }

    @Override
    public PageResult<SupplierBoundProductDTO> getBoundProductsPaged(Long supplierId, PageParam param) {
        log.info("[供应商绑定商品-分页] 供应商ID: {}, 页码: {}, 每页: {}", supplierId, param.getPageNum(), param.getPageSize());

        Page<ProductSupplierBinding> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<ProductSupplierBinding> wrapper = new LambdaQueryWrapper<ProductSupplierBinding>()
                .eq(ProductSupplierBinding::getSupplierId, supplierId)
                .orderByDesc(ProductSupplierBinding::getCreateTime);
        Page<ProductSupplierBinding> result = productSupplierBindingMapper.selectPage(page, wrapper);

        if (result.getRecords().isEmpty()) {
            return PageResult.of(new ArrayList<>(), 0L, param.getPageNum(), param.getPageSize());
        }

        // 批量查询商品信息
        List<Long> productIds = result.getRecords().stream()
                .map(ProductSupplierBinding::getProductId)
                .collect(Collectors.toList());
        Map<Long, Product> productMap = productMapper.selectBatchIds(productIds).stream()
                .collect(Collectors.toMap(Product::getId, p -> p));

        List<SupplierBoundProductDTO> dtoList = result.getRecords().stream().map(binding -> {
            SupplierBoundProductDTO dto = new SupplierBoundProductDTO();
            dto.setId(binding.getId());
            dto.setProductId(binding.getProductId());
            dto.setSupplierType(binding.getSupplierType());
            dto.setSupplyPrice(binding.getSupplyPrice());
            dto.setSupplyCycle(binding.getSupplyCycle());
            dto.setStatus(binding.getStatus());

            Product product = productMap.get(binding.getProductId());
            if (product != null) {
                dto.setProductName(product.getProductName());
                dto.setProductCode(product.getProductCode());
                dto.setSpecification(product.getSpecification());
                dto.setUnit(product.getUnit());
            }
            return dto;
        }).collect(Collectors.toList());

        return PageResult.of(dtoList, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public SupplierStatisticsDTO getStatistics(Long supplierId) {
        log.info("[供应商统计] 查询供应商ID: {} 的统计数据", supplierId);

        // 1. 绑定商品数
        long boundProductCount = productSupplierBindingMapper.selectCount(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .eq(ProductSupplierBinding::getSupplierId, supplierId));

        // 2. 评分（从供应商表获取）
        Supplier supplier = supplierMapper.selectById(supplierId);
        BigDecimal score = (supplier != null && supplier.getPerformanceScore() != null)
                ? supplier.getPerformanceScore() : BigDecimal.ZERO;

        return SupplierStatisticsDTO.builder()
                .totalQuotes(supplier.getQuoteCount())
                .winCount(supplier.getWinCount())
                .boundProductCount((int) boundProductCount)
                .score(score)
                .build();
    }

    @Override
    public PageResult<SupplierQuoteRecordDTO> getQuoteRecords(Long supplierId, PageParam param) {
        log.info("[供应商报价记录] 查询供应商ID: {}, 页码: {}, 每页: {}", supplierId, param.getPageNum(), param.getPageSize());
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        // 先查询该供应商的所有报价单ID
        List<Quote> quotes = quoteMapper.selectList(
                new LambdaQueryWrapper<Quote>()
                        .eq(Quote::getSupplierId, supplierId)
                        .isNotNull(Quote::getQuoteSubmitTime));
        if (quotes.isEmpty()) {
            return PageResult.of(new ArrayList<>(), 0L, param.getPageNum(), param.getPageSize());
        }
        List<Long> quoteIds = quotes.stream().map(Quote::getId).collect(Collectors.toList());
        Map<Long, Quote> quoteMap = quotes.stream().collect(Collectors.toMap(Quote::getId, q -> q));

        // 查询询价单号
        List<Long> inquiryIds = quotes.stream().map(Quote::getInquiryId).distinct().collect(Collectors.toList());
        Map<Long, String> inquiryNoMap = new HashMap<>();
        if (!inquiryIds.isEmpty()) {
            inquiryOrderMapper.selectList(
                    new LambdaQueryWrapper<InquiryOrder>().in(InquiryOrder::getId, inquiryIds))
                    .forEach(io -> inquiryNoMap.put(io.getId(), io.getInquiryNo()));
        }

        // ⭐ DB分页查询报价明细（QuoteItem级别）
        Page<QuoteItem> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<QuoteItem> wrapper = new LambdaQueryWrapper<QuoteItem>()
                .in(QuoteItem::getQuoteId, quoteIds)
                .orderByDesc(QuoteItem::getCreateTime);
        Page<QuoteItem> result = quoteItemMapper.selectPage(page, wrapper);

        if (result.getRecords().isEmpty()) {
            return PageResult.of(new ArrayList<>(), 0L, param.getPageNum(), param.getPageSize());
        }

        // 转换为 DTO
        List<SupplierQuoteRecordDTO> dtoList = result.getRecords().stream().map(item -> {
            Quote quote = quoteMap.get(item.getQuoteId());
            String inquiryNo = quote != null ? inquiryNoMap.getOrDefault(quote.getInquiryId(), "-") : "-";
            String submitTime = "";
            if (quote != null) {
                if (quote.getQuoteSubmitTime() != null) {
                    submitTime = quote.getQuoteSubmitTime().format(fmt);
                } else if (quote.getCreateTime() != null) {
                    submitTime = quote.getCreateTime().format(fmt);
                }
            }

            return SupplierQuoteRecordDTO.builder()
                    .id(item.getId())
                    .inquiryNo(inquiryNo)
                    .productName(item.getProductName())
                    .productCode(item.getProductCode())
                    .unitPrice(item.getUnitPrice())
                    .quantity(item.getQuantity())
                    .subtotal(item.getSubtotal())
                    .submitTime(submitTime)
                    .status(item.getStatus())
                    .build();
        }).collect(Collectors.toList());

        return PageResult.of(dtoList, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public PageResult<SupplierOrderRecordDTO> getOrderRecords(Long supplierId, PageParam param) {
        log.info("[供应商订单记录] 查询供应商ID: {}, 页码: {}, 每页: {}", supplierId, param.getPageNum(), param.getPageSize());
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        Page<PurchaseOrder> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<PurchaseOrder> wrapper = new LambdaQueryWrapper<PurchaseOrder>()
                .eq(PurchaseOrder::getSupplierId, supplierId)
                .orderByDesc(PurchaseOrder::getCreateTime);
        Page<PurchaseOrder> result = purchaseOrderMapper.selectPage(page, wrapper);

        if (result.getRecords().isEmpty()) {
            return PageResult.of(new ArrayList<>(), 0L, param.getPageNum(), param.getPageSize());
        }

        // 批量查询订单明细
        List<Long> orderIds = result.getRecords().stream()
                .map(PurchaseOrder::getId)
                .collect(Collectors.toList());
        List<PurchaseOrderItem> allItems = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .in(PurchaseOrderItem::getOrderId, orderIds));
        Map<Long, List<PurchaseOrderItem>> itemsByOrderId = allItems.stream()
                .collect(Collectors.groupingBy(PurchaseOrderItem::getOrderId));

        List<SupplierOrderRecordDTO> dtoList = result.getRecords().stream().map(order -> {
            List<PurchaseOrderItem> orderItems = itemsByOrderId.getOrDefault(order.getId(), new ArrayList<>());
            String productSummary = orderItems.stream()
                    .map(PurchaseOrderItem::getProductName)
                    .distinct()
                    .limit(3)
                    .collect(Collectors.joining("、"));
            if (orderItems.size() > 3) {
                productSummary += " 等";
            }
            return SupplierOrderRecordDTO.builder()
                    .id(order.getId())
                    .orderNo(order.getOrderNo())
                    .productSummary(productSummary)
                    .itemCount(orderItems.size())
                    .totalAmount(order.getTotalAmount())
                    .createTime(order.getCreateTime() != null ? order.getCreateTime().format(fmt) : "")
                    .status(order.getStatus())
                    .build();
        }).collect(Collectors.toList());

        return PageResult.of(dtoList, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * ⭐ 重新计算供应商业务统计指标（批量优化版）
     * 
     * 计算规则：
     * - quote_count: 已提交的报价单数量（status != '0'，即已报价/平台比价中/已完成/已关闭）
     * - win_count: 中标的报价明细数量（quote_item.status = '3'）
     * - win_rate: 中标率 = win_count / quote_count * 100（百分比）
     * - performance_score: 履约评分 = completed / (completed + abnormal) * 5，最大 5 分
     */
    @Override
    public void recalculateSupplierStats(Long supplierId) {
        log.info("[供应商评分重算] 开始，供应商ID: {}", supplierId);

        // ⭐ 使用单次 SQL 查询获取所有统计数据，避免多次数据库交互
        // 1. quote_count: 已提交的报价单数量（status != '0' 表示已提交）
        long quoteCount = quoteMapper.selectCount(
                new LambdaQueryWrapper<Quote>()
                        .eq(Quote::getSupplierId, supplierId)
                        .isNotNull(Quote::getQuoteSubmitTime)); // 排除“待报价”

       // 2. win_count: 中标数量

        List<String> statuses = Arrays.asList(
                StatusEnum.QuoteStatus.WON.getValue(),
                StatusEnum.QuoteStatus.PARTIALLY_WON.getValue());
        long winCount = quoteMapper.selectCount(
                new LambdaQueryWrapper<Quote>()
                        .in(Quote::getStatus, statuses)
                        .eq(Quote::getSupplierId, supplierId)); // 1-已中标

        // 3. win_rate: 中标率 = win_count / quote_count * 100
        BigDecimal winRate = BigDecimal.ZERO;
        if (quoteCount > 0) {
            winRate = BigDecimal.valueOf(winCount)
                    .multiply(BigDecimal.valueOf(100))
                    .divide(BigDecimal.valueOf(quoteCount), 2, RoundingMode.HALF_UP);
        }

        // 4. performance_score: 履约评分（最大 5 分）
        // 公式: completed / (completed + abnormal) * 5
        long completedOrders = purchaseOrderMapper.selectCount(
                new LambdaQueryWrapper<PurchaseOrder>()
                        .eq(PurchaseOrder::getSupplierId, supplierId)
                        .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.RECEIVED.getValue())); // 已完结
        long abnormalOrders = purchaseOrderMapper.selectCount(
                new LambdaQueryWrapper<PurchaseOrder>()
                        .eq(PurchaseOrder::getSupplierId, supplierId)
                        .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue())); // 履约异常

        BigDecimal performanceScore;
        long totalFinished = completedOrders + abnormalOrders;
        if (totalFinished > 0) {
            performanceScore = BigDecimal.valueOf(completedOrders)
                    .multiply(BigDecimal.valueOf(5))
                    .divide(BigDecimal.valueOf(totalFinished), 2, RoundingMode.HALF_UP)
                    .min(BigDecimal.valueOf(5));
        } else {
            performanceScore = new BigDecimal("2.50"); // 默认中间分
        }

        // 5. 更新供应商表
        Supplier update = new Supplier();
        update.setId(supplierId);
        update.setQuoteCount((int) quoteCount);
        update.setWinCount((int) winCount);
        update.setWinRate(winRate);
        update.setPerformanceScore(performanceScore);
        supplierMapper.updateById(update);

        log.info("[供应商评分重算] 完成，供应商ID: {}, quoteCount={}, winCount={}, winRate={}%, performanceScore={}",
                supplierId, quoteCount, winCount, winRate, performanceScore);
    }
}
