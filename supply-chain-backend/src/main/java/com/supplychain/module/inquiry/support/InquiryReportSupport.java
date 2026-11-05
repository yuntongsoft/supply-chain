package com.supplychain.module.inquiry.support;

import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.inquiry.dto.ProductPriceHistoryDTO;
import com.supplychain.module.inquiry.dto.QuoteComparisonReportDTO;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static com.supplychain.common.util.ValueConverter.toDecimal;
import static com.supplychain.common.util.ValueConverter.toInt;
import static com.supplychain.common.util.ValueConverter.toLocalDateTime;
import static com.supplychain.common.util.ValueConverter.toLong;
import static com.supplychain.module.inquiry.support.QuoteScoreCalculator.isValidPrice;
import static com.supplychain.module.inquiry.support.QuoteScoreCalculator.parseCycleDays;

/**
 * 多维比价报告与商品历史价格参考
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InquiryReportSupport {

    /** 商品历史价格翻页查询允许的最大偏移量，防止深分页拖慢查询 */
    private static final int MAX_PRICE_HISTORY_OFFSET = 20000;

    /** 询价单 Mapper */
    private final InquiryOrderMapper inquiryOrderMapper;
    /** 报价单 Mapper */
    private final QuoteMapper quoteMapper;
    /** 供应商 Mapper */
    private final SupplierMapper supplierMapper;
    /** 采购单明细 Mapper，用于回写已下单数量与采购价 */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;

    /**
     * 生成询价单的多维比价报告
     * 汇总各供应商报价与历史采购价，计算商品均价、最低/最高价、价格偏差与综合评分（价格 50%、履约 30%、交期 20%），
     * 标记价格异常与无效报价，并按评分排名
     *
     * @param inquiryId 询价单ID
     * @return 比价报告；询价单无报价时返回空报告
     */
    public QuoteComparisonReportDTO getQuoteComparisonReport(Long inquiryId) {
        log.info("[多维比价报告] 开始生成，询价单ID: {}", inquiryId);

        InquiryOrder inquiryOrder = inquiryOrderMapper.selectById(inquiryId);
        if (inquiryOrder == null) {
            throw new BusinessException("RESOURCE_NOT_FOUND", "询价单不存在");
        }

        List<QuoteDTO> quotes = quoteMapper.selectByInquiryId(inquiryId);
        if (quotes.isEmpty()) {
            return emptyReport(inquiryId, inquiryOrder);
        }

        Map<Long, Supplier> supplierMap = loadSuppliers(quotes);
        Set<Long> productIds = collectProductIds(quotes);
        Map<Long, ProductPriceHistoryDTO> priceHistoryMap = buildPriceHistoryMap(new ArrayList<>(productIds));
        PriceStatistics statistics = buildPriceStatistics(quotes);

        List<String> abnormalWarnings = new ArrayList<>();
        List<QuoteComparisonReportDTO.SupplierQuoteRow> supplierRows =
                buildSupplierRows(quotes, supplierMap, priceHistoryMap, statistics, abnormalWarnings);
        rankSupplierRows(supplierRows);

        List<QuoteComparisonReportDTO.ProductCompareMatrix> productMatrix =
                buildProductMatrix(productIds, quotes, priceHistoryMap, statistics);

        log.info("[多维比价报告] 生成完成，供应商数: {}, 异常告警数: {}", supplierRows.size(), abnormalWarnings.size());
        return QuoteComparisonReportDTO.builder()
                .inquiryId(inquiryId)
                .inquiryNo(inquiryOrder.getInquiryNo())
                .supplierCount(supplierRows.size())
                .abnormalWarnings(abnormalWarnings)
                .supplierRows(supplierRows)
                .productMatrix(productMatrix)
                .build();
    }

    private QuoteComparisonReportDTO emptyReport(Long inquiryId, InquiryOrder inquiryOrder) {
        return QuoteComparisonReportDTO.builder()
                .inquiryId(inquiryId)
                .inquiryNo(inquiryOrder.getInquiryNo())
                .supplierCount(0)
                .abnormalWarnings(Collections.emptyList())
                .supplierRows(Collections.emptyList())
                .productMatrix(Collections.emptyList())
                .build();
    }

    private Map<Long, Supplier> loadSuppliers(List<QuoteDTO> quotes) {
        List<Long> supplierIds = quotes.stream()
                .map(QuoteDTO::getSupplierId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        return supplierIds.isEmpty() ? Collections.emptyMap()
                : supplierMapper.selectBatchIds(supplierIds).stream()
                        .collect(Collectors.toMap(Supplier::getId, supplier -> supplier));
    }

    private Set<Long> collectProductIds(List<QuoteDTO> quotes) {
        return quotes.stream()
                .filter(quote -> quote.getItems() != null)
                .flatMap(quote -> quote.getItems().stream())
                .map(item -> item.getProductId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    private PriceStatistics buildPriceStatistics(List<QuoteDTO> quotes) {
        Map<Long, Map<Long, BigDecimal>> supplierPriceByProduct = new HashMap<>();
        Map<Long, Map<Long, BigDecimal>> supplierAllPriceByProduct = new HashMap<>();
        for (QuoteDTO quote : quotes) {
            if (quote.getItems() == null) {
                continue;
            }
            for (var item : quote.getItems()) {
                if (item.getProductId() == null || item.getUnitPrice() == null) {
                    continue;
                }
                supplierAllPriceByProduct
                        .computeIfAbsent(item.getProductId(), k -> new HashMap<>())
                        .put(quote.getSupplierId(), item.getUnitPrice());
                if (!isValidPrice(item.getUnitPrice())) {
                    continue;
                }
                supplierPriceByProduct
                        .computeIfAbsent(item.getProductId(), k -> new HashMap<>())
                        .put(quote.getSupplierId(), item.getUnitPrice());
            }
        }

        Map<Long, BigDecimal> avgPriceByProduct = new HashMap<>();
        Map<Long, BigDecimal> minPriceByProduct = new HashMap<>();
        Map<Long, BigDecimal> maxPriceByProduct = new HashMap<>();
        for (Map.Entry<Long, Map<Long, BigDecimal>> entry : supplierPriceByProduct.entrySet()) {
            Collection<BigDecimal> prices = entry.getValue().values();
            BigDecimal sum = prices.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            avgPriceByProduct.put(entry.getKey(), sum.divide(BigDecimal.valueOf(prices.size()), 4, RoundingMode.HALF_UP));
            minPriceByProduct.put(entry.getKey(), prices.stream().min(BigDecimal::compareTo).orElse(BigDecimal.ZERO));
            maxPriceByProduct.put(entry.getKey(), prices.stream().max(BigDecimal::compareTo).orElse(BigDecimal.ZERO));
        }

        List<QuoteDTO> validQuotes = quotes.stream()
                .filter(quote -> isValidPrice(quote.getTotalAmount()))
                .collect(Collectors.toList());
        BigDecimal totalAmountSum = validQuotes.stream()
                .map(QuoteDTO::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal averageTotalAmount = validQuotes.isEmpty() ? BigDecimal.ZERO
                : totalAmountSum.divide(BigDecimal.valueOf(validQuotes.size()), 4, RoundingMode.HALF_UP);
        BigDecimal minTotalAmount = validQuotes.stream()
                .map(QuoteDTO::getTotalAmount)
                .min(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
        BigDecimal maxTotalAmount = validQuotes.stream()
                .map(QuoteDTO::getTotalAmount)
                .max(BigDecimal::compareTo).orElse(BigDecimal.ZERO);

        List<Integer> supplyCycleDays = quotes.stream()
                .map(quote -> parseCycleDays(quote.getSupplyCycle()))
                .filter(days -> days > 0)
                .collect(Collectors.toList());
        int minCycleDays = supplyCycleDays.isEmpty() ? 1 : supplyCycleDays.stream().min(Integer::compareTo).orElse(1);
        int maxCycleDays = supplyCycleDays.isEmpty() ? 1 : supplyCycleDays.stream().max(Integer::compareTo).orElse(1);

        return new PriceStatistics(supplierAllPriceByProduct, avgPriceByProduct, minPriceByProduct,
                maxPriceByProduct, averageTotalAmount, minTotalAmount, maxTotalAmount,
                minCycleDays, maxCycleDays, !validQuotes.isEmpty());
    }

    private List<QuoteComparisonReportDTO.SupplierQuoteRow> buildSupplierRows(
            List<QuoteDTO> quotes, Map<Long, Supplier> supplierMap,
            Map<Long, ProductPriceHistoryDTO> priceHistoryMap, PriceStatistics statistics,
            List<String> abnormalWarnings) {
        List<QuoteComparisonReportDTO.SupplierQuoteRow> supplierRows = new ArrayList<>();
        for (QuoteDTO quote : quotes) {
            supplierRows.add(buildSupplierQuoteRow(quote, supplierMap.get(quote.getSupplierId()),
                    priceHistoryMap, statistics, abnormalWarnings));
        }
        return supplierRows;
    }

    private QuoteComparisonReportDTO.SupplierQuoteRow buildSupplierQuoteRow(
            QuoteDTO quote, Supplier supplier, Map<Long, ProductPriceHistoryDTO> priceHistoryMap,
            PriceStatistics statistics, List<String> abnormalWarnings) {
        BigDecimal totalAmount = quote.getTotalAmount() != null ? quote.getTotalAmount() : BigDecimal.ZERO;
        boolean quoteValid = isValidPrice(totalAmount);
        String abnormalRemark = null;

        BigDecimal deviation;
        boolean priceAbnormal;
        if (!quoteValid) {
            deviation = BigDecimal.ZERO;
            priceAbnormal = true;
            abnormalRemark = "数据异常，需人工核实（报价金额≤0）";
            abnormalWarnings.add(String.format("供应商[%s]报价金额为 %s，数据异常，已置底，需人工核实",
                    quote.getSupplierName(), totalAmount.toPlainString()));
        } else {
            deviation = statistics.averageTotalAmount().compareTo(BigDecimal.ZERO) == 0 ? BigDecimal.ZERO
                    : totalAmount.subtract(statistics.averageTotalAmount())
                            .divide(statistics.averageTotalAmount(), 4, RoundingMode.HALF_UP)
                            .multiply(BigDecimal.valueOf(100));
            priceAbnormal = deviation.abs().compareTo(BigDecimal.valueOf(20)) > 0;
            if (priceAbnormal) {
                abnormalWarnings.add(String.format("供应商[%s]报价偏离均值 %.1f%%，请关注",
                        quote.getSupplierName(), deviation.doubleValue()));
            }
        }

        BigDecimal priceScore = QuoteScoreCalculator.priceScore(totalAmount, quoteValid,
                statistics.minTotalAmount(), statistics.maxTotalAmount(), statistics.hasValidQuote());
        BigDecimal performanceScore = QuoteScoreCalculator.performanceScore(
                supplier != null ? supplier.getPerformanceScore() : null);

        int cycleDays = parseCycleDays(quote.getSupplyCycle());
        BigDecimal cycleScore = QuoteScoreCalculator.cycleScore(
                cycleDays, statistics.minCycleDays(), statistics.maxCycleDays());
        if (cycleDays <= 0) {
            log.warn("[多维比价报告] 供应商[{}]交期无法解析: {}, 交期得分按中性分 60 计算",
                    quote.getSupplierName(), quote.getSupplyCycle());
        }

        BigDecimal comprehensiveScore = QuoteScoreCalculator.comprehensiveScore(
                priceScore, performanceScore, cycleScore, quoteValid);

        return QuoteComparisonReportDTO.SupplierQuoteRow.builder()
                .quoteId(quote.getId())
                .supplierId(quote.getSupplierId())
                .supplierName(quote.getSupplierName())
                .supplierLevel(supplier != null ? supplier.getLevel() : null)
                .performanceScore(supplier != null ? supplier.getPerformanceScore() : null)
                .winRate(supplier != null ? supplier.getWinRate() : null)
                .winCount(supplier != null ? supplier.getWinCount() : null)
                .totalAmount(totalAmount)
                .supplyCycle(quote.getSupplyCycle())
                .deliveryMode(quote.getDeliveryMode())
                .afterSaleDesc(quote.getAfterSaleDesc())
                .status(quote.getStatus())
                .comprehensiveScore(comprehensiveScore)
                .priceDeviationPct(deviation.setScale(2, RoundingMode.HALF_UP))
                .priceAbnormal(priceAbnormal)
                .quoteValid(quoteValid)
                .abnormalRemark(abnormalRemark)
                .productRows(buildProductRows(quote, priceHistoryMap, statistics))
                .build();
    }

    private List<QuoteComparisonReportDTO.ProductQuoteRow> buildProductRows(
            QuoteDTO quote, Map<Long, ProductPriceHistoryDTO> priceHistoryMap, PriceStatistics statistics) {
        List<QuoteComparisonReportDTO.ProductQuoteRow> productRows = new ArrayList<>();
        if (quote.getItems() == null) {
            return productRows;
        }
        for (var item : quote.getItems()) {
            ProductPriceHistoryDTO history = item.getProductId() != null
                    ? priceHistoryMap.get(item.getProductId()) : null;
            BigDecimal averagePrice = item.getProductId() != null
                    ? statistics.avgPriceByProduct().get(item.getProductId()) : null;
            BigDecimal minPrice = item.getProductId() != null
                    ? statistics.minPriceByProduct().get(item.getProductId()) : null;
            BigDecimal maxPrice = item.getProductId() != null
                    ? statistics.maxPriceByProduct().get(item.getProductId()) : null;
            boolean itemValid = isValidPrice(item.getUnitPrice());
            BigDecimal deviationPct = (itemValid && averagePrice != null && averagePrice.compareTo(BigDecimal.ZERO) != 0)
                    ? item.getUnitPrice().subtract(averagePrice).divide(averagePrice, 4, RoundingMode.HALF_UP)
                            .multiply(BigDecimal.valueOf(100))
                    : BigDecimal.ZERO;

            productRows.add(QuoteComparisonReportDTO.ProductQuoteRow.builder()
                    .productId(item.getProductId())
                    .productName(item.getProductName())
                    .specification(item.getSpecification())
                    .unit(item.getUnit())
                    .unitPrice(item.getUnitPrice())
                    .quantity(item.getQuantity())
                    .subtotal(item.getSubtotal())
                    .maxSupplyQuantity(item.getMaxSupplyQuantity())
                    .actualSupplyQuantity(item.getActualSupplyQuantity() != null
                            ? item.getActualSupplyQuantity() : item.getMaxSupplyQuantity())
                    .avgPrice(averagePrice)
                    .minPrice(minPrice)
                    .maxPrice(maxPrice)
                    .deviationPct(deviationPct)
                    .isLowestPrice(itemValid && minPrice != null && item.getUnitPrice().compareTo(minPrice) == 0)
                    .priceAbnormal(!itemValid)
                    .abnormalRemark(itemValid ? null : "数据异常，需人工核实（单价≤0）")
                    .historicalLowestPrice(history != null ? history.getHistoricalLowestPrice() : null)
                    .lastPurchasePrice(history != null ? history.getLastPurchasePrice() : null)
                    .avgPriceLastSixMonths(history != null ? history.getAvgPriceLastSixMonths() : null)
                    .build());
        }
        return productRows;
    }

    private void rankSupplierRows(List<QuoteComparisonReportDTO.SupplierQuoteRow> supplierRows) {
        supplierRows.sort((a, b) -> {
            boolean aValid = Boolean.TRUE.equals(a.getQuoteValid());
            boolean bValid = Boolean.TRUE.equals(b.getQuoteValid());
            if (aValid != bValid) {
                return aValid ? -1 : 1;
            }
            return b.getComprehensiveScore().compareTo(a.getComprehensiveScore());
        });
        for (int i = 0; i < supplierRows.size(); i++) {
            supplierRows.get(i).setRank(i + 1);
        }
    }

    private List<QuoteComparisonReportDTO.ProductCompareMatrix> buildProductMatrix(
            Set<Long> productIds, List<QuoteDTO> quotes,
            Map<Long, ProductPriceHistoryDTO> priceHistoryMap, PriceStatistics statistics) {
        List<QuoteComparisonReportDTO.ProductCompareMatrix> productMatrix = new ArrayList<>();
        for (Long productId : productIds) {
            String productName = null;
            String specification = null;
            String unit = null;
            outer:
            for (QuoteDTO quote : quotes) {
                if (quote.getItems() == null) {
                    continue;
                }
                for (var item : quote.getItems()) {
                    if (productId.equals(item.getProductId())) {
                        productName = item.getProductName();
                        specification = item.getSpecification();
                        unit = item.getUnit();
                        break outer;
                    }
                }
            }

            List<QuoteComparisonReportDTO.SupplierPriceCell> cells = new ArrayList<>();
            Map<Long, BigDecimal> supplierPrices = statistics.supplierAllPriceByProduct()
                    .getOrDefault(productId, Collections.emptyMap());
            BigDecimal minPrice = statistics.minPriceByProduct().get(productId);
            BigDecimal averagePrice = statistics.avgPriceByProduct().get(productId);

            for (QuoteDTO quote : quotes) {
                BigDecimal supplierPrice = supplierPrices.get(quote.getSupplierId());
                if (supplierPrice == null) {
                    continue;
                }
                boolean priceValid = isValidPrice(supplierPrice);
                boolean cellAbnormal = !priceValid || ((averagePrice != null && averagePrice.compareTo(BigDecimal.ZERO) != 0)
                        && supplierPrice.subtract(averagePrice).abs().divide(averagePrice, 4, RoundingMode.HALF_UP)
                                .compareTo(BigDecimal.valueOf(0.2)) > 0);
                cells.add(QuoteComparisonReportDTO.SupplierPriceCell.builder()
                        .supplierId(quote.getSupplierId())
                        .supplierName(quote.getSupplierName())
                        .unitPrice(supplierPrice)
                        .isLowestPrice(priceValid && minPrice != null && supplierPrice.compareTo(minPrice) == 0)
                        .priceAbnormal(cellAbnormal)
                        .abnormalRemark(priceValid ? null : "数据异常，需人工核实（单价≤0）")
                        .build());
            }

            ProductPriceHistoryDTO history = priceHistoryMap.get(productId);
            productMatrix.add(QuoteComparisonReportDTO.ProductCompareMatrix.builder()
                    .productId(productId)
                    .productName(productName)
                    .specification(specification)
                    .unit(unit)
                    .avgPrice(statistics.avgPriceByProduct().get(productId))
                    .minPrice(statistics.minPriceByProduct().get(productId))
                    .maxPrice(statistics.maxPriceByProduct().get(productId))
                    .historicalLowestPrice(history != null ? history.getHistoricalLowestPrice() : null)
                    .lastPurchasePrice(history != null ? history.getLastPurchasePrice() : null)
                    .avgPriceLastSixMonths(history != null ? history.getAvgPriceLastSixMonths() : null)
                    .supplierPrices(cells)
                    .build());
        }
        return productMatrix;
    }

    private record PriceStatistics(
            Map<Long, Map<Long, BigDecimal>> supplierAllPriceByProduct,
            Map<Long, BigDecimal> avgPriceByProduct,
            Map<Long, BigDecimal> minPriceByProduct,
            Map<Long, BigDecimal> maxPriceByProduct,
            BigDecimal averageTotalAmount,
            BigDecimal minTotalAmount,
            BigDecimal maxTotalAmount,
            int minCycleDays,
            int maxCycleDays,
            boolean hasValidQuote) {
    }

    /**
     * 查询商品的历史成交价格参考，含上次采购价、历史高低价、近 6 个月均价与分页成交记录
     *
     * @param productId 商品ID
     * @param page      页码，从 1 开始
     * @param size      每页记录数，最大 100
     * @return 商品历史价格信息
     */
    public ProductPriceHistoryDTO getProductPriceHistory(Long productId, int page, int size) {
        log.info("[历史价格参考] 查询商品ID: {}, page={}, size={}", productId, page, size);
        return buildProductPriceHistory(productId, page, size);
    }

    /**
     * 汇总商品历史价格统计并分页查询成交记录
     * 翻页偏移超过上限时直接报错，避免深分页
     */
    private ProductPriceHistoryDTO buildProductPriceHistory(Long productId, int page, int size) {
        Map<Long, ProductPriceHistoryDTO> stats = buildPriceHistoryMap(Collections.singletonList(productId));
        ProductPriceHistoryDTO stat = stats.get(productId);
        if (stat == null) {
            return emptyPriceHistory(productId);
        }

        int totalCount = stat.getTotalHistoryCount() != null ? stat.getTotalHistoryCount() : 0;
        if (totalCount == 0) {
            return stat;
        }

        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        int offset = (safePage - 1) * safeSize;
        if (offset > MAX_PRICE_HISTORY_OFFSET) {
            throw new BusinessException("PARAM_INVALID", "翻页过深，请缩小查询范围后重试");
        }
        List<ProductPriceHistoryDTO.PriceRecord> pagedHistory =
                purchaseOrderItemMapper.selectPriceHistoryByProduct(productId, safeSize, offset);

        return ProductPriceHistoryDTO.builder()
                .productId(productId)
                .lastPurchasePrice(stat.getLastPurchasePrice())
                .lastPurchaseTime(stat.getLastPurchaseTime())
                .lastSupplierName(stat.getLastSupplierName())
                .historicalLowestPrice(stat.getHistoricalLowestPrice())
                .historicalHighestPrice(stat.getHistoricalHighestPrice())
                .avgPriceLastSixMonths(stat.getAvgPriceLastSixMonths())
                .minPriceLastSixMonths(stat.getMinPriceLastSixMonths())
                .purchaseCountLastSixMonths(stat.getPurchaseCountLastSixMonths())
                .totalHistoryCount(totalCount)
                .history(pagedHistory)
                .build();
    }

    /**
     * 批量汇总多个商品的历史价格统计，一次性查询后按商品ID映射
     * 无成交记录的商品会填入空统计对象，便于调用方直接使用
     *
     * @param productIds 商品ID列表
     * @return 商品ID与其历史价格统计的映射
     */
    private Map<Long, ProductPriceHistoryDTO> buildPriceHistoryMap(List<Long> productIds) {
        Map<Long, ProductPriceHistoryDTO> result = new HashMap<>();
        if (productIds == null || productIds.isEmpty()) {
            return result;
        }
        List<Long> ids = productIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (ids.isEmpty()) {
            return result;
        }
        for (Long pid : ids) {
            result.put(pid, emptyPriceHistory(pid));
        }

        LocalDateTime sixMonthsAgo = LocalDateTime.now().minusMonths(6);
        List<Map<String, Object>> statRows =
                purchaseOrderItemMapper.selectPriceStatsByProducts(ids, sixMonthsAgo);
        for (Map<String, Object> row : statRows) {
            Long pid = toLong(row.get("productId"));
            if (pid == null) continue;
            int recentCount = toInt(row.get("recentCount"));
            BigDecimal recentSum = toDecimal(row.get("recentSum"));
            BigDecimal avgSix = recentCount > 0
                    ? recentSum.divide(BigDecimal.valueOf(recentCount), 4, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            result.put(pid, ProductPriceHistoryDTO.builder()
                    .productId(pid)
                    .historicalLowestPrice(toDecimal(row.get("historicalLowest")))
                    .historicalHighestPrice(toDecimal(row.get("historicalHighest")))
                    .avgPriceLastSixMonths(avgSix)
                    .minPriceLastSixMonths(toDecimal(row.get("recentMin")))
                    .purchaseCountLastSixMonths(recentCount)
                    .totalHistoryCount(toInt(row.get("totalCount")))
                    .history(Collections.emptyList())
                    .build());
        }

        Set<Long> latestPicked = new HashSet<>();
        for (Map<String, Object> row : purchaseOrderItemMapper.selectLatestPriceByProducts(ids)) {
            Long pid = toLong(row.get("productId"));
            if (pid == null || !latestPicked.add(pid)) continue;
            ProductPriceHistoryDTO dto = result.get(pid);
            if (dto == null) continue;
            dto.setLastPurchasePrice(toDecimal(row.get("lastPrice")));
            dto.setLastPurchaseTime(toLocalDateTime(row.get("lastPurchaseTime")));
            Object supplierName = row.get("lastSupplierName");
            dto.setLastSupplierName(supplierName != null ? supplierName.toString() : null);
        }
        return result;
    }

    /**
     * 构建无历史成交记录时的空价格信息（成交次数为 0）
     */
    private ProductPriceHistoryDTO emptyPriceHistory(Long productId) {
        return ProductPriceHistoryDTO.builder()
                .productId(productId)
                .totalHistoryCount(0)
                .history(Collections.emptyList())
                .build();
    }
}
