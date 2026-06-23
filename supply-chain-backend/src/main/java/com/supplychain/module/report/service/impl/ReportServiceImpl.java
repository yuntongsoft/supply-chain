package com.supplychain.module.report.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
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
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportServiceImpl implements ReportService {

    private final StoreMapper storeMapper;
    private final PurchaseRequestMapper purchaseRequestMapper;
    private final PurchaseOrderMapper purchaseOrderMapper;
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    private final SupplierMapper supplierMapper;
    private final QuoteMapper quoteMapper;
    private final QuoteItemMapper quoteItemMapper;
    private final ProductCategoryMapper productCategoryMapper;
    private final ProductMapper productMapper;

    @Override
    public StoreStatsDTO getStoreStats(LocalDate startDate, LocalDate endDate) {
        LocalDateTime start = startDate != null ? startDate.atStartOfDay() : LocalDate.now().minusMonths(1).atStartOfDay();
        LocalDateTime end = endDate != null ? endDate.atTime(LocalTime.MAX) : LocalDateTime.now();

        // 构建统计汇总
        Long activeStoreCount = storeMapper.selectCount(
                new LambdaQueryWrapper<Store>().eq(Store::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));

        Long totalRequestCount = purchaseRequestMapper.selectCount(
                new LambdaQueryWrapper<PurchaseRequest>()
                        .between(PurchaseRequest::getCreateTime, start, end));

        // 只统计已完结(状态5)的订单
        List<PurchaseOrder> orders = purchaseOrderMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrder>()
                        .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.RECEIVED.getValue())
                        .between(PurchaseOrder::getCreateTime, start, end));
        BigDecimal totalAmount = orders.stream()
                .map(o -> o.getTotalAmount() != null ? o.getTotalAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // 计算门店订单履约率
        List<PurchaseOrder> allOrders = purchaseOrderMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrder>()
                        .between(PurchaseOrder::getCreateTime, start, end));
        double fulfillmentRate = 0;
        if (!allOrders.isEmpty()) {
            int completedCount = 0;
            for (PurchaseOrder order : allOrders) {
                if (StatusEnum.PurchaseOrderStatus.RECEIVED.getValue().equals(order.getStatus())) {
                    completedCount++;
                }
            }
            fulfillmentRate = Math.round((double) completedCount / allOrders.size() * 1000.0) / 10.0;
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

            // ⭐ 批量查询各门店要货单数量（按门店分组）
            List<PurchaseRequest> allRequests = purchaseRequestMapper.selectList(
                    new LambdaQueryWrapper<PurchaseRequest>()
                            .in(PurchaseRequest::getStoreId, storeIds)
                            .between(PurchaseRequest::getCreateTime, start, end)
                            .select(PurchaseRequest::getStoreId));
            Map<Long, Long> requestCountByStore = allRequests.stream()
                    .collect(Collectors.groupingBy(PurchaseRequest::getStoreId, Collectors.counting()));

            // ⭐ 批量查询所有门店的采购单明细（只取storeId和orderId字段）
            List<PurchaseOrderItem> allStoreItems = purchaseOrderItemMapper.selectList(
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .in(PurchaseOrderItem::getStoreId, storeIds)
                            .select(PurchaseOrderItem::getStoreId, PurchaseOrderItem::getOrderId));
            // 按门店分组，得到每个门店关联的orderId集合
            Map<Long, Set<Long>> orderIdsByStore = allStoreItems.stream()
                    .collect(Collectors.groupingBy(
                            PurchaseOrderItem::getStoreId,
                            Collectors.mapping(PurchaseOrderItem::getOrderId, Collectors.toSet())));

            // ⭐ 汇总所有门店的orderIds，一次批量查询采购单
            Set<Long> allOrderIds = allStoreItems.stream()
                    .map(PurchaseOrderItem::getOrderId).collect(Collectors.toSet());
            Map<Long, PurchaseOrder> orderMap = new HashMap<>();
            if (!allOrderIds.isEmpty()) {
                purchaseOrderMapper.selectList(
                        new LambdaQueryWrapper<PurchaseOrder>()
                                .in(PurchaseOrder::getId, allOrderIds)
                                .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.RECEIVED.getValue())
                                .between(PurchaseOrder::getCreateTime, start, end))
                        .forEach(o -> orderMap.put(o.getId(), o));
            }

            for (Store store : stores) {
                long requestCount = requestCountByStore.getOrDefault(store.getId(), 0L);
                Set<Long> storeOrderIds = orderIdsByStore.getOrDefault(store.getId(), Collections.emptySet());

                BigDecimal storeAmount = BigDecimal.ZERO;
                int orderCount = 0;
                for (Long oid : storeOrderIds) {
                    PurchaseOrder o = orderMap.get(oid);
                    if (o != null) {
                        storeAmount = storeAmount.add(o.getTotalAmount() != null ? o.getTotalAmount() : BigDecimal.ZERO);
                        orderCount++;
                    }
                }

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

    @Override
    public PurchaseStatsDTO getPurchaseStats(LocalDate startDate, LocalDate endDate) {
        LocalDateTime start = startDate != null ? startDate.atStartOfDay() : LocalDate.now().minusMonths(6).atStartOfDay();
        LocalDateTime end = endDate != null ? endDate.atTime(LocalTime.MAX) : LocalDateTime.now();

        // 只统计已完结(状态5)的订单
        List<PurchaseOrder> orders = purchaseOrderMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrder>()
                        .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.RECEIVED.getValue())
                        .between(PurchaseOrder::getCreateTime, start, end));
        BigDecimal totalAmount = orders.stream()
                .map(o -> o.getTotalAmount() != null ? o.getTotalAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Long categoryCount = productCategoryMapper.selectCount(
                new LambdaQueryWrapper<ProductCategory>()
                        .eq(ProductCategory::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));

        // 异常率计算
        List<PurchaseOrder> allOrders = purchaseOrderMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrder>()
                        .between(PurchaseOrder::getCreateTime, start, end));
        Long abnormalCount = purchaseOrderMapper.selectCount(
                new LambdaQueryWrapper<PurchaseOrder>()
                        .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue())
                        .between(PurchaseOrder::getCreateTime, start, end));
        double abnormalRate = allOrders.size() > 0 ? (abnormalCount * 100.0 / allOrders.size()) : 0.0;

        PurchaseStatsDTO.Stats stats = PurchaseStatsDTO.Stats.builder()
                .totalAmount(totalAmount)
                .totalOrderCount((long) orders.size())
                .categoryCount(categoryCount)
                .abnormalRate(Math.round(abnormalRate * 10.0) / 10.0)
                .build();

        // 性能优化：批量查询所有已完结订单的明细项
        List<PurchaseStatsDTO.CategoryRecord> records = new ArrayList<>();
        
        if (!orders.isEmpty()) {
            List<Long> completedOrderIds = orders.stream()
                    .map(PurchaseOrder::getId)
                    .collect(Collectors.toList());
            
            List<PurchaseOrderItem> allItems = purchaseOrderItemMapper.selectList(
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .in(PurchaseOrderItem::getOrderId, completedOrderIds));
            
            Map<Long, List<PurchaseOrderItem>> orderItemsMap = allItems.stream()
                    .collect(Collectors.groupingBy(PurchaseOrderItem::getOrderId));
            
            // ⭐ 只查询与这些订单明细相关的商品（非全量）
            Set<Long> involvedProductIds = allItems.stream()
                    .map(PurchaseOrderItem::getProductId).filter(Objects::nonNull).collect(Collectors.toSet());
            List<Product> allProducts = involvedProductIds.isEmpty() ? new ArrayList<>() :
                    productMapper.selectBatchIds(involvedProductIds);
            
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

    @Override
    public SupplierStatsDTO getSupplierStats(LocalDate startDate, LocalDate endDate) {
        LocalDateTime start = startDate != null ? startDate.atStartOfDay() : LocalDate.now().minusMonths(3).atStartOfDay();
        LocalDateTime end = endDate != null ? endDate.atTime(LocalTime.MAX) : LocalDateTime.now();

        // 基础统计
        Long activeSupplierCount = supplierMapper.selectCount(
                new LambdaQueryWrapper<Supplier>().eq(Supplier::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));

        Long newSupplierCount = supplierMapper.selectCount(
                new LambdaQueryWrapper<Supplier>().between(Supplier::getCreateTime, start, end));

        List<Supplier> allSuppliers = supplierMapper.selectList(new LambdaQueryWrapper<Supplier>());
        double avgScore = allSuppliers.stream()
                .filter(s -> s.getPerformanceScore() != null)
                .mapToDouble(s -> s.getPerformanceScore().doubleValue())
                .average()
                .orElse(4.8);

        Long totalQuotes = quoteMapper.selectCount(
                new LambdaQueryWrapper<Quote>().between(Quote::getCreateTime, start, end));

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

        // 批量查询所有报价单
        List<Quote> allQuotes = quoteMapper.selectList(
                new LambdaQueryWrapper<Quote>()
                        .in(Quote::getSupplierId, supplierIds)
                        .between(Quote::getCreateTime, start, end));

        Map<Long, List<Quote>> quotesBySupplier = allQuotes.stream()
                .collect(Collectors.groupingBy(Quote::getSupplierId));

        // 批量查询所有报价明细
        List<Long> allQuoteIds = allQuotes.stream()
                .map(Quote::getId)
                .collect(Collectors.toList());

        Map<Long, List<QuoteItem>> quoteItemsByQuoteId = new HashMap<>();
        if (!allQuoteIds.isEmpty()) {
            List<QuoteItem> allQuoteItems = quoteItemMapper.selectList(
                    new LambdaQueryWrapper<QuoteItem>()
                            .in(QuoteItem::getQuoteId, allQuoteIds));
            quoteItemsByQuoteId = allQuoteItems.stream()
                    .collect(Collectors.groupingBy(QuoteItem::getQuoteId));
        }

        // 批量查询所有采购单
        List<PurchaseOrder> allOrders = purchaseOrderMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrder>()
                        .in(PurchaseOrder::getSupplierId, supplierIds)
                        .between(PurchaseOrder::getCreateTime, start, end));

        Map<Long, List<PurchaseOrder>> ordersBySupplier = allOrders.stream()
                .collect(Collectors.groupingBy(PurchaseOrder::getSupplierId));

        // 构建结果
        List<SupplierStatsDTO.SupplierRecord> records = new ArrayList<>();
        for (Supplier supplier : suppliers) {
            List<Quote> supplierQuotes = quotesBySupplier.getOrDefault(supplier.getId(), new ArrayList<>());
            long quoteCount = supplierQuotes.size();

            // 统计中标次数
            long winCount = 0;
            for (Quote quote : supplierQuotes) {
                List<QuoteItem> items = quoteItemsByQuoteId.getOrDefault(quote.getId(), new ArrayList<>());
                winCount += items.stream()
                        .filter(item -> StatusEnum.QuoteStatus.WON.getValue().equals(item.getStatus()))
                        .count();
            }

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

        // 准时交付率计算
        Long completedOrders = purchaseOrderMapper.selectCount(
                new LambdaQueryWrapper<PurchaseOrder>()
                        .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.RECEIVED.getValue())
                        .between(PurchaseOrder::getCreateTime, start, end));
        Long abnormalOrders = purchaseOrderMapper.selectCount(
                new LambdaQueryWrapper<PurchaseOrder>()
                        .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue())
                        .between(PurchaseOrder::getCreateTime, start, end));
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

    @Override
    public void exportReport(String reportType, LocalDate startDate, LocalDate endDate, OutputStream outputStream) {
        log.info("导出报表, type: {}, start: {}, end: {}", reportType, startDate, endDate);
        
        try (org.apache.poi.xssf.streaming.SXSSFWorkbook workbook = new org.apache.poi.xssf.streaming.SXSSFWorkbook(100)) {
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
            throw new RuntimeException("导出报表失败: " + e.getMessage());
        }
    }

    // ==================== Excel 生成辅助方法 ====================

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

    private CellStyle createDataStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    private void buildStoreExcel(Workbook workbook, LocalDate startDate, LocalDate endDate) {
        StoreStatsDTO data = getStoreStats(startDate, endDate);
        StoreStatsDTO.Stats stats = data.getStats();
        List<StoreStatsDTO.StoreRecord> records = data.getRecords();

        Sheet sheet = workbook.createSheet("门店多维分析");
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

    private void buildPurchaseExcel(Workbook workbook, LocalDate startDate, LocalDate endDate) {
        PurchaseStatsDTO data = getPurchaseStats(startDate, endDate);
        PurchaseStatsDTO.Stats stats = data.getStats();
        List<PurchaseStatsDTO.CategoryRecord> records = data.getRecords();

        Sheet sheet = workbook.createSheet("采购品类分析");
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

    private void buildSupplierExcel(Workbook workbook, LocalDate startDate, LocalDate endDate) {
        SupplierStatsDTO data = getSupplierStats(startDate, endDate);
        SupplierStatsDTO.Stats stats = data.getStats();
        List<SupplierStatsDTO.SupplierRecord> records = data.getRecords();

        Sheet sheet = workbook.createSheet("供应商绩效分析");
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
