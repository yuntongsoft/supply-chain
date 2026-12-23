package com.supplychain.module.report.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductCategory;
import com.supplychain.module.product.mapper.ProductCategoryMapper;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.mapper.PurchaseRequestMapper;
import com.supplychain.module.purchase.support.PurchaseOrderCompletionSupport;
import com.supplychain.module.report.dto.PurchaseStatsDTO;
import com.supplychain.module.report.dto.StoreStatsDTO;
import com.supplychain.module.report.dto.SupplierStatsDTO;
import com.supplychain.module.report.service.ReportService;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 报表统计 Service 实现
 *
 * @author LiuShengDong
 * @since 2026-07-23
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportServiceImpl implements ReportService {

    /** 门店 Mapper，用于统计门店数量与门店明细 */
    private final StoreMapper storeMapper;
    /** 要货单 Mapper，用于统计要货单数量 */
    private final PurchaseRequestMapper purchaseRequestMapper;
    /** 采购单 Mapper，用于统计采购金额与履约情况 */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /** 采购单明细 Mapper，用于按门店、商品、分类拆分统计 */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    /** 供应商 Mapper，用于统计供应商数量与明细 */
    private final SupplierMapper supplierMapper;
    /** 报价单 Mapper，用于统计供应商报价与中标情况 */
    private final QuoteMapper quoteMapper;
    /** 商品分类 Mapper，用于采购品类分析 */
    private final ProductCategoryMapper productCategoryMapper;
    /** 商品 Mapper，用于采购品类与商品维度统计 */
    private final ProductMapper productMapper;
    /** 采购单完结事件：已完结金额与单量的归期依据 */
    private final PurchaseOrderCompletionSupport purchaseOrderCompletionSupport;

    /**
     * 统计门店维度数据
     * 汇总活跃门店数、要货单量、已完结采购金额与订单履约率，并按采购金额降序输出各门店明细
     * 日期为空时默认统计近 1 个月
     *
     * @param startDate 统计起始日期，可为空
     * @param endDate   统计结束日期，可为空
     * @return 门店统计汇总与明细
     */
    @Override
    public StoreStatsDTO getStoreStats(LocalDate startDate, LocalDate endDate) {
        LocalDateTime start = startDate != null ? startDate.atStartOfDay() : LocalDate.now().minusMonths(1).atStartOfDay();
        LocalDateTime end = endDate != null ? endDate.atTime(LocalTime.MAX) : LocalDateTime.now();

        // 构建统计汇总
        Long activeStoreCount = storeMapper.selectCount(
                new LambdaQueryWrapper<Store>().eq(Store::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));

        // 要货单量按门店提交时刻归期：补录进来的单据，建档日不是要货发生日
        Long totalRequestCount = purchaseRequestMapper.selectCount(
                new LambdaQueryWrapper<PurchaseRequest>()
                        .apply("COALESCE(submit_time, create_time) >= {0}", start)
                        .apply("COALESCE(submit_time, create_time) <= {0}", end));

        // 已完结金额按完结事件归期：最后一笔收货或异常解除落在窗口内才算本期
        Map<Long, LocalDateTime> completionTimes = purchaseOrderCompletionSupport.completionTimesBetween(start, end);
        List<PurchaseOrder> orders = completedOrders(completionTimes.keySet());
        BigDecimal totalAmount = orders.stream()
                .map(o -> o.getTotalAmount() != null ? o.getTotalAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // 履约率的分母是窗口内进入履约的订单，分子是其中后来已完结的；两者同一批订单，跨月完成才不会超过 100%
        Long allOrderCount = purchaseOrderMapper.selectCount(enteredFulfillment(start, end));
        Long completedCount = purchaseOrderMapper.selectCount(enteredFulfillment(start, end)
                .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.RECEIVED.getValue()));
        double fulfillmentRate = 0;
        if (allOrderCount > 0) {
            fulfillmentRate = Math.round(completedCount * 1000.0 / allOrderCount) / 10.0;
        }

        StoreStatsDTO.Stats stats = StoreStatsDTO.Stats.builder()
                .activeStoreCount(activeStoreCount)
                .totalRequestCount(totalRequestCount)
                .totalAmount(totalAmount)
                .fulfillmentRate(fulfillmentRate)
                .build();

        // 构建门店明细列表
        List<Store> stores = storeMapper.selectList(
                new LambdaQueryWrapper<Store>().eq(Store::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));
        List<StoreStatsDTO.StoreRecord> records = new ArrayList<>();

        if (!stores.isEmpty()) {
            List<Long> storeIds = stores.stream().map(Store::getId).collect(Collectors.toList());

            // 批量查询各门店要货单数量（按门店分组），归期同要货总量
            List<PurchaseRequest> allRequests = purchaseRequestMapper.selectList(
                    new LambdaQueryWrapper<PurchaseRequest>()
                            .in(PurchaseRequest::getStoreId, storeIds)
                            .apply("COALESCE(submit_time, create_time) >= {0}", start)
                            .apply("COALESCE(submit_time, create_time) <= {0}", end)
                            .select(PurchaseRequest::getStoreId));
            Map<Long, Long> requestCountByStore = allRequests.stream()
                    .collect(Collectors.groupingBy(PurchaseRequest::getStoreId, Collectors.counting()));

            // 批量查询所有门店的采购单明细（只取storeId和orderId字段）
            List<PurchaseOrderItem> allStoreItems = purchaseOrderItemMapper.selectList(
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .in(PurchaseOrderItem::getStoreId, storeIds)
                            .select(PurchaseOrderItem::getStoreId, PurchaseOrderItem::getOrderId,
                                    PurchaseOrderItem::getSubtotal));
            // 按门店分组，得到每个门店关联的orderId集合
            Map<Long, Set<Long>> orderIdsByStore = allStoreItems.stream()
                    .collect(Collectors.groupingBy(
                            PurchaseOrderItem::getStoreId,
                            Collectors.mapping(PurchaseOrderItem::getOrderId, Collectors.toSet())));

            // 窗口内完结的订单已在上面按完结事件取好，门店明细只认这批订单
            Set<Long> completedOrderIds = orders.stream()
                    .map(PurchaseOrder::getId).collect(Collectors.toSet());

            // 单张采购单可能拆给多个门店，门店金额只能按明细小计汇总，不能重复累加整单金额
            Map<Long, BigDecimal> amountByStore = new HashMap<>();
            for (PurchaseOrderItem item : allStoreItems) {
                if (!completedOrderIds.contains(item.getOrderId())) {
                    continue;
                }
                amountByStore.merge(item.getStoreId(),
                        item.getSubtotal() != null ? item.getSubtotal() : BigDecimal.ZERO, BigDecimal::add);
            }

            for (Store store : stores) {
                long requestCount = requestCountByStore.getOrDefault(store.getId(), 0L);
                Set<Long> storeOrderIds = orderIdsByStore.getOrDefault(store.getId(), Collections.emptySet());

                BigDecimal storeAmount = amountByStore.getOrDefault(store.getId(), BigDecimal.ZERO);
                int orderCount = (int) storeOrderIds.stream().filter(completedOrderIds::contains).count();

                records.add(StoreStatsDTO.StoreRecord.builder()
                        .name(store.getStoreName())
                        .requestCount(requestCount)
                        .amount(storeAmount)
                        .orderCount(orderCount)
                        .build());
            }
        }
        
        // 按金额降序排序
        records.sort((a, b) -> b.getAmount().compareTo(a.getAmount()));

        return StoreStatsDTO.builder()
                .stats(stats)
                .records(records)
                .build();
    }

    /**
     * 统计采购维度数据
     * 汇总已完结采购单总额与单量、在用品类数、异常单占比，并按一级品类输出采购金额、订单数与供应商数明细
     * 日期为空时默认统计近 6 个月
     *
     * @param startDate 统计起始日期，可为空
     * @param endDate   统计结束日期，可为空
     * @return 采购统计汇总与品类明细
     */
    @Override
    public PurchaseStatsDTO getPurchaseStats(LocalDate startDate, LocalDate endDate) {
        LocalDateTime start = startDate != null ? startDate.atStartOfDay() : LocalDate.now().minusMonths(6).atStartOfDay();
        LocalDateTime end = endDate != null ? endDate.atTime(LocalTime.MAX) : LocalDateTime.now();

        // 已完结金额按完结事件归期：最后一笔收货或异常解除落在窗口内才算本期
        Map<Long, LocalDateTime> completionTimes = purchaseOrderCompletionSupport.completionTimesBetween(start, end);
        List<PurchaseOrder> orders = completedOrders(completionTimes.keySet());
        BigDecimal totalAmount = orders.stream()
                .map(o -> o.getTotalAmount() != null ? o.getTotalAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Long categoryCount = productCategoryMapper.selectCount(
                new LambdaQueryWrapper<ProductCategory>()
                        .eq(ProductCategory::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));

        // 异常率的分母是窗口内进入履约的订单，分子是其中当前处于异常态的，两者同一批订单
        Long allOrderCount = purchaseOrderMapper.selectCount(enteredFulfillment(start, end));
        Long abnormalCount = purchaseOrderMapper.selectCount(enteredFulfillment(start, end)
                .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue()));
        double abnormalRate = allOrderCount > 0 ? (abnormalCount * 100.0 / allOrderCount) : 0.0;

        PurchaseStatsDTO.Stats stats = PurchaseStatsDTO.Stats.builder()
                .totalAmount(totalAmount)
                .totalOrderCount((long) orders.size())
                .categoryCount(categoryCount)
                .abnormalRate(Math.round(abnormalRate * 10.0) / 10.0)
                .build();

        // 批量查询所有已完结订单的明细项
        List<PurchaseStatsDTO.CategoryRecord> records = new ArrayList<>();
        
        if (!orders.isEmpty()) {
            List<Long> completedOrderIds = orders.stream()
                    .map(PurchaseOrder::getId)
                    .collect(Collectors.toList());
            
            List<PurchaseOrderItem> allItems = purchaseOrderItemMapper.selectList(
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .select(PurchaseOrderItem::getOrderId, PurchaseOrderItem::getProductId,
                                    PurchaseOrderItem::getSubtotal)
                            .in(PurchaseOrderItem::getOrderId, completedOrderIds));
            
            Map<Long, List<PurchaseOrderItem>> orderItemsMap = allItems.stream()
                    .collect(Collectors.groupingBy(PurchaseOrderItem::getOrderId));
            
            // 只查询与这些订单明细相关的商品（非全量）
            Set<Long> involvedProductIds = allItems.stream()
                    .map(PurchaseOrderItem::getProductId).filter(Objects::nonNull).collect(Collectors.toSet());
            List<Product> allProducts = involvedProductIds.isEmpty() ? new ArrayList<>() :
                    productMapper.selectList(new LambdaQueryWrapper<Product>()
                            .select(Product::getId, Product::getCategoryId)
                            .in(Product::getId, involvedProductIds));
            
            List<ProductCategory> categories = productCategoryMapper.selectList(
                    new LambdaQueryWrapper<ProductCategory>()
                            .eq(ProductCategory::getStatus, StatusEnum.CommontStatus.ENABLED.getValue())
                            .eq(ProductCategory::getLevel, 1));
            
            Map<Long, Long> categoryToTopLevelMap = new HashMap<>();
            for (ProductCategory category : categories) {
                categoryToTopLevelMap.put(category.getId(), category.getId());
            }
            
            List<ProductCategory> allCategories = productCategoryMapper.selectList(
                    new LambdaQueryWrapper<ProductCategory>()
                            .eq(ProductCategory::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));
            
            Map<Long, Long> categoryCache = new HashMap<>();
            for (ProductCategory category : allCategories) {
                if (category.getLevel() == 1) {
                    categoryToTopLevelMap.put(category.getId(), category.getId());
                    categoryCache.put(category.getId(), category.getId());
                } else if (category.getParentId() != null) {
                    Long topLevelId = findTopLevelCategoryIdWithCache(category.getParentId(), allCategories, categoryCache);
                    if (topLevelId != null) {
                        categoryToTopLevelMap.put(category.getId(), topLevelId);
                    }
                }
            }
            
            Map<Long, Long> productCategoryMap = new HashMap<>();
            for (Product product : allProducts) {
                if (product.getCategoryId() != null) {
                    Long topLevelCategoryId = categoryToTopLevelMap.get(product.getCategoryId());
                    if (topLevelCategoryId != null) {
                        productCategoryMap.put(product.getId(), topLevelCategoryId);
                    }
                }
            }
            
            Map<Long, BigDecimal> categoryAmountMap = new HashMap<>();
            Map<Long, Integer> categoryOrderCountMap = new HashMap<>();
            Map<Long, Set<Long>> categorySupplierMap = new HashMap<>();
            
            for (PurchaseOrder order : orders) {
                List<PurchaseOrderItem> items = orderItemsMap.getOrDefault(order.getId(), new ArrayList<>());
                Set<Long> processedCategories = new HashSet<>();
                
                for (PurchaseOrderItem item : items) {
                    Long categoryId = productCategoryMap.get(item.getProductId());
                    if (categoryId != null) {
                        BigDecimal itemSubtotal = item.getSubtotal() != null ? item.getSubtotal() : BigDecimal.ZERO;
                        categoryAmountMap.merge(categoryId, itemSubtotal, BigDecimal::add);
                        
                        if (!processedCategories.contains(categoryId)) {
                            categoryOrderCountMap.merge(categoryId, 1, Integer::sum);
                            processedCategories.add(categoryId);
                        }
                        
                        if (order.getSupplierId() != null) {
                            categorySupplierMap.computeIfAbsent(categoryId, k -> new HashSet<>())
                                    .add(order.getSupplierId());
                        }
                    }
                }
            }
            
            for (ProductCategory category : categories) {
                BigDecimal amount = categoryAmountMap.getOrDefault(category.getId(), BigDecimal.ZERO);
                if (amount.compareTo(BigDecimal.ZERO) > 0) {
                    records.add(PurchaseStatsDTO.CategoryRecord.builder()
                            .category(category.getCategoryName())
                            .amount(amount)
                            .orderCount(categoryOrderCountMap.getOrDefault(category.getId(), 0))
                            .supplierCount(categorySupplierMap.getOrDefault(category.getId(), new HashSet<>()).size())
                            .build());
                }
            }
        }
        
        records.sort((a, b) -> b.getAmount().compareTo(a.getAmount()));

        return PurchaseStatsDTO.builder()
                .stats(stats)
                .records(records)
                .build();
    }

    /**
     * 统计供应商维度数据
     * 汇总活跃供应商数、新增供应商数、平均履约评分、报价总数与准时交付率，并按中标率降序输出各供应商明细
     * 日期为空时默认统计近 3 个月
     *
     * @param startDate 统计起始日期，可为空
     * @param endDate   统计结束日期，可为空
     * @return 供应商统计汇总与明细
     */
    @Override
    public SupplierStatsDTO getSupplierStats(LocalDate startDate, LocalDate endDate) {
        LocalDateTime start = startDate != null ? startDate.atStartOfDay() : LocalDate.now().minusMonths(3).atStartOfDay();
        LocalDateTime end = endDate != null ? endDate.atTime(LocalTime.MAX) : LocalDateTime.now();

        // 基础统计
        Long activeSupplierCount = supplierMapper.selectCount(
                new LambdaQueryWrapper<Supplier>().eq(Supplier::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));

        // 新增入驻按审核通过时刻归期：待审核与驳回的申请还没入驻，不进本期
        Long newSupplierCount = supplierMapper.selectCount(
                new LambdaQueryWrapper<Supplier>()
                        .eq(Supplier::getAuditStatus, StatusEnum.AuditStatus.APPROVED.getValue())
                        .apply("COALESCE(audit_time, create_time) >= {0}", start)
                        .apply("COALESCE(audit_time, create_time) <= {0}", end));

        List<Supplier> allSuppliers = supplierMapper.selectList(
                new LambdaQueryWrapper<Supplier>().select(Supplier::getPerformanceScore));
        double avgScore = allSuppliers.stream()
                .filter(s -> s.getPerformanceScore() != null)
                .mapToDouble(s -> s.getPerformanceScore().doubleValue())
                .average()
                .orElse(4.8);

        Long totalQuotes = quoteMapper.selectCount(
                new LambdaQueryWrapper<Quote>().between(Quote::getQuoteSubmitTime, start, end));

        // 批量查询所有供应商的报价单和采购单
        List<Supplier> suppliers = supplierMapper.selectList(
                new LambdaQueryWrapper<Supplier>().eq(Supplier::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));

        List<Long> supplierIds = suppliers.stream()
                .map(Supplier::getId)
                .collect(Collectors.toList());

        if (supplierIds.isEmpty()) {
            SupplierStatsDTO.Stats emptyStats = SupplierStatsDTO.Stats.builder()
                    .activeSupplierCount(activeSupplierCount)
                    .newSupplierCount(newSupplierCount)
                    .avgScore(Math.round(avgScore * 10.0) / 10.0)
                    .totalQuotes(totalQuotes)
                    .onTimeDeliveryRate(100.0)
                    .build();
            return SupplierStatsDTO.builder()
                    .stats(emptyStats)
                    .records(new ArrayList<>())
                    .build();
        }

        // 批量查询所有报价单（含状态与提交时间，报价次数/中标次数按报价单口径统计）；归期用提交时间而不是录入时间
        List<Quote> allQuotes = quoteMapper.selectList(
                new LambdaQueryWrapper<Quote>()
                        .select(Quote::getId, Quote::getSupplierId, Quote::getStatus, Quote::getQuoteSubmitTime)
                        .in(Quote::getSupplierId, supplierIds)
                        .between(Quote::getQuoteSubmitTime, start, end));

        Map<Long, List<Quote>> quotesBySupplier = allQuotes.stream()
                .collect(Collectors.groupingBy(Quote::getSupplierId));

        // 成交金额按「进入履约」归期：审核通过优先，定标建单没有审核时间时就是建单时刻
        List<PurchaseOrder> allOrders = purchaseOrderMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrder>()
                        .select(PurchaseOrder::getSupplierId, PurchaseOrder::getTotalAmount)
                        .in(PurchaseOrder::getSupplierId, supplierIds)
                        .notIn(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.INACTIVE_VALUES)
                        .apply("COALESCE(audit_time, create_time) >= {0}", start)
                        .apply("COALESCE(audit_time, create_time) <= {0}", end));

        Map<Long, List<PurchaseOrder>> ordersBySupplier = allOrders.stream()
                .collect(Collectors.groupingBy(PurchaseOrder::getSupplierId));

        List<SupplierStatsDTO.SupplierRecord> records = new ArrayList<>();
        for (Supplier supplier : suppliers) {
            // 报价次数只统计已提交的报价单，中标次数按报价单状态计（与供应商评分重算口径一致）
            List<Quote> supplierQuotes = quotesBySupplier.getOrDefault(supplier.getId(), new ArrayList<>());
            long quoteCount = supplierQuotes.size();
            long winCount = supplierQuotes.stream()
                    .filter(quote -> StatusEnum.QuoteStatus.WON.getValue().equals(quote.getStatus())
                            || StatusEnum.QuoteStatus.PARTIALLY_WON.getValue().equals(quote.getStatus()))
                    .count();

            double winRate = quoteCount > 0 ? (winCount * 100.0 / quoteCount) : 0.0;

            List<PurchaseOrder> supplierOrders = ordersBySupplier.getOrDefault(supplier.getId(), new ArrayList<>());
            BigDecimal totalAmount = supplierOrders.stream()
                    .filter(order -> order.getTotalAmount() != null)
                    .map(PurchaseOrder::getTotalAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            records.add(SupplierStatsDTO.SupplierRecord.builder()
                    .name(supplier.getSupplierName())
                    .quoteCount(quoteCount)
                    .winCount(winCount)
                    .winRate((int) Math.round(winRate))
                    .totalAmount(totalAmount)
                    .build());
        }

        records.sort((a, b) -> Integer.compare(b.getWinRate(), a.getWinRate()));

        // 准时交付率只看窗口内进入履约、且已经走到终态的订单：已完结与异常，仍在途的不进分母
        Long completedOrders = purchaseOrderMapper.selectCount(enteredFulfillment(start, end)
                .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.RECEIVED.getValue()));
        Long abnormalOrders = purchaseOrderMapper.selectCount(enteredFulfillment(start, end)
                .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue()));
        long totalTerminal = completedOrders + abnormalOrders;
        double deliveryRate = totalTerminal > 0 ? Math.round(completedOrders * 1000.0 / totalTerminal) / 10.0 : 100.0;

        SupplierStatsDTO.Stats stats = SupplierStatsDTO.Stats.builder()
                .activeSupplierCount(activeSupplierCount)
                .newSupplierCount(newSupplierCount)
                .avgScore(Math.round(avgScore * 10.0) / 10.0)
                .totalQuotes(totalQuotes)
                .onTimeDeliveryRate(deliveryRate)
                .build();

        return SupplierStatsDTO.builder()
                .stats(stats)
                .records(records)
                .build();
    }

    /**
     * 按完结事件圈定窗口后再按状态过滤：事件落在窗口内、但当前已不在完结态的订单不计入
     */
    private List<PurchaseOrder> completedOrders(Collection<Long> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return new ArrayList<>();
        }
        return purchaseOrderMapper.selectBatchIds(orderIds).stream()
                .filter(order -> StatusEnum.PurchaseOrderStatus.RECEIVED.getValue().equals(order.getStatus()))
                .collect(Collectors.toList());
    }

    /**
     * 窗口内进入履约的订单：直接采购看审核通过时间，定标建单没有审核时间就看建单时刻，
     * 与台账下单承诺的归期同源；待审核/已驳回/已作废没进入履约，不参与比例分母
     */
    private LambdaQueryWrapper<PurchaseOrder> enteredFulfillment(LocalDateTime start, LocalDateTime end) {
        return new LambdaQueryWrapper<PurchaseOrder>()
                .notIn(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.INACTIVE_VALUES)
                .apply("COALESCE(audit_time, create_time) >= {0}", start)
                .apply("COALESCE(audit_time, create_time) <= {0}", end);
    }

    /**
     * 按报表类型生成 Excel 并写入输出流
     * 使用流式工作簿避免大报表占用过多内存，未知类型仅记录告警而不生成数据
     *
     * @param reportType   报表类型：store-门店、purchase-采购品类、supplier-供应商绩效
     * @param startDate    统计起始日期，可为空
     * @param endDate      统计结束日期，可为空
     * @param outputStream 报表输出流
     */
    @Override
    public void exportReport(String reportType, LocalDate startDate, LocalDate endDate, OutputStream outputStream) {
        log.info("导出报表, type: {}, start: {}, end: {}", reportType, startDate, endDate);
        
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(100)) {
            switch (reportType) {
                case "store" -> buildStoreExcel(workbook, startDate, endDate);
                case "purchase" -> buildPurchaseExcel(workbook, startDate, endDate);
                case "supplier" -> buildSupplierExcel(workbook, startDate, endDate);
                default -> log.warn("未知报表类型: {}", reportType);
            }
            workbook.write(outputStream);
            workbook.dispose();
        } catch (Exception e) {
            log.error("导出报表失败", e);
            throw new BusinessException("EXPORT_REPORT_FAILED", "导出报表失败，请稍后重试", e);
        }
    }

    // Excel 生成辅助方法

    /**
     * 创建表头样式：加粗、浅蓝底色、细边框、居中
     */
    private CellStyle createHeaderStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 12);
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    /**
     * 创建报表标题样式：加粗、14 号字、居中
     */
    private CellStyle createTitleStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 14);
        style.setFont(font);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    /**
     * 创建数据单元格样式：细边框、垂直居中
     */
    private CellStyle createDataStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    /**
     * 生成门店报表工作表：标题、汇总指标、门店排名明细
     */
    private void buildStoreExcel(SXSSFWorkbook workbook, LocalDate startDate, LocalDate endDate) {
        StoreStatsDTO data = getStoreStats(startDate, endDate);
        StoreStatsDTO.Stats stats = data.getStats();
        List<StoreStatsDTO.StoreRecord> records = data.getRecords();

        SXSSFSheet sheet = workbook.createSheet("门店多维分析");
        // 流式工作簿要先 track 才能 autoSize，否则 autoSizeColumn 直接抛异常
        sheet.trackAllColumnsForAutoSizing();
        CellStyle titleStyle = createTitleStyle(workbook);
        CellStyle headerStyle = createHeaderStyle(workbook);
        CellStyle dataStyle = createDataStyle(workbook);

        // 标题
        Row titleRow = sheet.createRow(0);
        Cell titleCell = titleRow.createCell(0);
        titleCell.setCellValue("门店数据报表");
        titleCell.setCellStyle(titleStyle);
        sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 3));

        // 汇总统计
        Row statRow1 = sheet.createRow(2);
        statRow1.createCell(0).setCellValue("活跃门店数");
        statRow1.createCell(1).setCellValue(stats.getActiveStoreCount());
        statRow1.createCell(2).setCellValue("要货总量");
        statRow1.createCell(3).setCellValue(stats.getTotalRequestCount());

        Row statRow2 = sheet.createRow(3);
        statRow2.createCell(0).setCellValue("采购总额(元)");
        statRow2.createCell(1).setCellValue(stats.getTotalAmount().doubleValue());
        statRow2.createCell(2).setCellValue("订单履约率(%)");
        statRow2.createCell(3).setCellValue(stats.getFulfillmentRate());

        // 表头
        Row headerRow = sheet.createRow(5);
        String[] headers = {"排名", "门店名称", "要货数量", "采购金额(元)", "订单总数"};
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
        }

        // 数据行
        int rowNum = 6;
        for (int i = 0; i < records.size(); i++) {
            StoreStatsDTO.StoreRecord rec = records.get(i);
            Row row = sheet.createRow(rowNum++);
            row.createCell(0).setCellStyle(dataStyle);
            row.getCell(0).setCellValue(i + 1);
            Cell nameCell = row.createCell(1);
            nameCell.setCellValue(rec.getName());
            nameCell.setCellStyle(dataStyle);
            Cell reqCell = row.createCell(2);
            reqCell.setCellValue(rec.getRequestCount());
            reqCell.setCellStyle(dataStyle);
            Cell amtCell = row.createCell(3);
            amtCell.setCellValue(rec.getAmount().doubleValue());
            amtCell.setCellStyle(dataStyle);
            Cell ordCell = row.createCell(4);
            ordCell.setCellValue(rec.getOrderCount());
            ordCell.setCellStyle(dataStyle);
        }

        for (int i = 0; i < headers.length; i++) {
            sheet.autoSizeColumn(i);
        }
    }

    /**
     * 生成采购品类报表工作表：标题、汇总指标、各品类采购明细
     */
    private void buildPurchaseExcel(SXSSFWorkbook workbook, LocalDate startDate, LocalDate endDate) {
        PurchaseStatsDTO data = getPurchaseStats(startDate, endDate);
        PurchaseStatsDTO.Stats stats = data.getStats();
        List<PurchaseStatsDTO.CategoryRecord> records = data.getRecords();

        SXSSFSheet sheet = workbook.createSheet("采购品类分析");
        sheet.trackAllColumnsForAutoSizing();
        CellStyle titleStyle = createTitleStyle(workbook);
        CellStyle headerStyle = createHeaderStyle(workbook);
        CellStyle dataStyle = createDataStyle(workbook);

        Row titleRow = sheet.createRow(0);
        Cell titleCell = titleRow.createCell(0);
        titleCell.setCellValue("采购品类分析报表");
        titleCell.setCellStyle(titleStyle);
        sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 3));

        Row statRow1 = sheet.createRow(2);
        statRow1.createCell(0).setCellValue("采购总额(元)");
        statRow1.createCell(1).setCellValue(stats.getTotalAmount().doubleValue());
        statRow1.createCell(2).setCellValue("订单总数");
        statRow1.createCell(3).setCellValue(stats.getTotalOrderCount());

        Row statRow2 = sheet.createRow(3);
        statRow2.createCell(0).setCellValue("覆盖品类");
        statRow2.createCell(1).setCellValue(stats.getCategoryCount());
        statRow2.createCell(2).setCellValue("异常单率");
        statRow2.createCell(3).setCellValue(stats.getAbnormalRate() + "%");

        Row headerRow = sheet.createRow(5);
        String[] headers = {"品类名称", "采购金额(元)", "订单数", "供应商数"};
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
        }

        int rowNum = 6;
        for (PurchaseStatsDTO.CategoryRecord rec : records) {
            Row row = sheet.createRow(rowNum++);
            Cell catCell = row.createCell(0);
            catCell.setCellValue(rec.getCategory());
            catCell.setCellStyle(dataStyle);
            Cell amtCell = row.createCell(1);
            amtCell.setCellValue(rec.getAmount().doubleValue());
            amtCell.setCellStyle(dataStyle);
            Cell ordCell = row.createCell(2);
            ordCell.setCellValue(rec.getOrderCount());
            ordCell.setCellStyle(dataStyle);
            Cell supCell = row.createCell(3);
            supCell.setCellValue(rec.getSupplierCount());
            supCell.setCellStyle(dataStyle);
        }

        for (int i = 0; i < headers.length; i++) {
            sheet.autoSizeColumn(i);
        }
    }

    /**
     * 生成供应商绩效报表工作表：标题、汇总指标、各供应商报价与中标明细
     */
    private void buildSupplierExcel(SXSSFWorkbook workbook, LocalDate startDate, LocalDate endDate) {
        SupplierStatsDTO data = getSupplierStats(startDate, endDate);
        SupplierStatsDTO.Stats stats = data.getStats();
        List<SupplierStatsDTO.SupplierRecord> records = data.getRecords();

        SXSSFSheet sheet = workbook.createSheet("供应商绩效分析");
        sheet.trackAllColumnsForAutoSizing();
        CellStyle titleStyle = createTitleStyle(workbook);
        CellStyle headerStyle = createHeaderStyle(workbook);
        CellStyle dataStyle = createDataStyle(workbook);

        Row titleRow = sheet.createRow(0);
        Cell titleCell = titleRow.createCell(0);
        titleCell.setCellValue("供应商绩效分析报表");
        titleCell.setCellStyle(titleStyle);
        sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 5));

        Row statRow1 = sheet.createRow(2);
        statRow1.createCell(0).setCellValue("合作供应商");
        statRow1.createCell(1).setCellValue(stats.getActiveSupplierCount());
        statRow1.createCell(2).setCellValue("新增入驻");
        statRow1.createCell(3).setCellValue(stats.getNewSupplierCount());

        Row statRow2 = sheet.createRow(3);
        statRow2.createCell(0).setCellValue("平均评分");
        statRow2.createCell(1).setCellValue(stats.getAvgScore());
        statRow2.createCell(2).setCellValue("准时交付率");
        statRow2.createCell(3).setCellValue(stats.getOnTimeDeliveryRate() + "%");

        Row headerRow = sheet.createRow(5);
        String[] headers = {"排名", "供应商名称", "报价次数", "中标次数", "中标率(%)", "成交总金额(元)"};
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
        }

        int rowNum = 6;
        for (int i = 0; i < records.size(); i++) {
            SupplierStatsDTO.SupplierRecord rec = records.get(i);
            Row row = sheet.createRow(rowNum++);
            row.createCell(0).setCellStyle(dataStyle);
            row.getCell(0).setCellValue(i + 1);
            Cell nameCell = row.createCell(1);
            nameCell.setCellValue(rec.getName());
            nameCell.setCellStyle(dataStyle);
            Cell quoteCell = row.createCell(2);
            quoteCell.setCellValue(rec.getQuoteCount());
            quoteCell.setCellStyle(dataStyle);
            Cell winCell = row.createCell(3);
            winCell.setCellValue(rec.getWinCount());
            winCell.setCellStyle(dataStyle);
            Cell rateCell = row.createCell(4);
            rateCell.setCellValue(rec.getWinRate());
            rateCell.setCellStyle(dataStyle);
            Cell amtCell = row.createCell(5);
            amtCell.setCellValue(rec.getTotalAmount().doubleValue());
            amtCell.setCellStyle(dataStyle);
        }

        for (int i = 0; i < headers.length; i++) {
            sheet.autoSizeColumn(i);
        }
    }

    /**
     * 递归查找顶级父分类ID（使用缓存避免重复查询）
     */
    private Long findTopLevelCategoryIdWithCache(Long parentId, List<ProductCategory> allCategories, Map<Long, Long> cache) {
        if (parentId == null) {
            return null;
        }
        
        if (cache.containsKey(parentId)) {
            return cache.get(parentId);
        }
        
        ProductCategory parentCategory = allCategories.stream()
                .filter(c -> c.getId().equals(parentId))
                .findFirst()
                .orElse(null);
        
        if (parentCategory == null) {
            cache.put(parentId, null);
            return null;
        }
        
        if (parentCategory.getLevel() == 1) {
            cache.put(parentId, parentCategory.getId());
            return parentCategory.getId();
        }
        
        Long topLevelId = findTopLevelCategoryIdWithCache(parentCategory.getParentId(), allCategories, cache);
        cache.put(parentId, topLevelId);
        return topLevelId;
    }
}
