package com.supplychain.module.purchase.support;

import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.purchase.dto.ReplenishmentDailyRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentFirstSaleRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentPendingRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentQtyRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentReceivedRowDTO;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport.Input;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport.Received;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport.Result;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport.StoreProductKey;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 补货口径的逐条断言：多次收货累计、破损不参与到货、退货冲减、无销售、缺供货周期、取整；
 * 已收合格量只是展示位，不得再与可用库存相加
 *
 * @author supply-chain
 * @since 2026-12-07
 */
class ReplenishmentDemandSupportTest {

    private static final LocalDate AS_OF = LocalDate.of(2026, 12, 7);

    private static final long STORE = 1L;

    private static final long PRODUCT = 100L;

    private final ReplenishmentDemandSupport support = new ReplenishmentDemandSupport();

    @Test
    void multiReceiptsOnOneOrderItemAreSummedBeforePendingIsComputed() {
        Map<StoreProductKey, BigDecimal> pending = support.pendingReceipts(List.of(
                pendingRow(11L, PRODUCT, "10", "4"),
                pendingRow(11L, PRODUCT, "10", "6"),
                pendingRow(12L, PRODUCT, "10", "3"),
                pendingRow(13L, 200L, "5", null),
                pendingRow(14L, 200L, "10", "12")));

        assertEquals(0, pending.get(key(PRODUCT)).compareTo(new BigDecimal("7")));
        // 未收过货的明细按全量在途计，超收的明细截到 0
        assertEquals(0, pending.get(key(200L)).compareTo(new BigDecimal("5")));
    }

    @Test
    void damagedRowsStayOutOfQualifiedReceiptsAndOutOfPending() {
        Map<StoreProductKey, Received> received = support.received(List.of(
                receivedRow(PRODUCT, "10", "2"),
                receivedRow(PRODUCT, "5", "0")));

        Received total = received.get(key(PRODUCT));
        assertEquals(0, total.qualified().compareTo(new BigDecimal("13")));
        assertEquals(0, total.damaged().compareTo(new BigDecimal("2")));
    }

    @Test
    void partialReceiptLeavesOnlyTheShortfallPending() {
        Map<StoreProductKey, BigDecimal> pending = support.pendingReceipts(List.of(
                pendingRow(21L, PRODUCT, "10", "2.5")));

        assertEquals(0, pending.get(key(PRODUCT)).compareTo(new BigDecimal("7.5")));
    }

    @Test
    void returnsSubtractFromSalesAndZeroSaleDaysDragTheAverageDown() {
        Map<StoreProductKey, Map<LocalDate, BigDecimal>> daily = support.dailyNet(List.of(
                dailyRow(AS_OF.minusDays(6), "30"),
                dailyRow(AS_OF.minusDays(5), "-10")));
        Result result = support.calculate(input(daily.get(key(PRODUCT)))
                .leadDays(3)
                .firstSaleDate(AS_OF.minusDays(60))
                .build());

        // 28 个日历天摊 20 件，而不是按 2 个有销售的天摊 10 件
        assertEquals(0, result.getNetDemandQty().compareTo(new BigDecimal("20")));
        assertEquals(0, result.getAvgDailyQty().compareTo(new BigDecimal("0.7143")));
    }

    @Test
    void noSalesProducesZeroSuggestionInsteadOfAbsentRow() {
        Result result = support.calculate(input(null)
                .leadDays(3)
                .firstSaleDate(AS_OF.minusDays(60))
                .availableQty(new BigDecimal("4"))
                .build());

        assertEquals(ReplenishmentDemandSupport.STATUS_PENDING, result.getStatus());
        assertEquals(0, result.getAvgDailyQty().compareTo(BigDecimal.ZERO));
        assertEquals(0, result.getSuggestedQty().compareTo(BigDecimal.ZERO));
    }

    @Test
    void qualifiedReceiptsAreDisplayOnlyAndNeverAddedToAvailable() {
        Result result = support.calculate(input(flatDaily("1"))
                .leadDays(3)
                .firstSaleDate(AS_OF.minusDays(60))
                .availableQty(new BigDecimal("5"))
                .receivedQty(new BigDecimal("20"))
                .minOrderQty(new BigDecimal("6"))
                .build());

        // 日均 1 × 10 天 = 10，减可用 5 得 5，按起订量 6 向上取整为 6；若把已收 20 再减一次会成为 0
        assertEquals(0, result.getSuggestedQty().compareTo(new BigDecimal("6")));
        assertEquals(0, result.getReceivedQty().compareTo(new BigDecimal("20")));
    }

    @Test
    void historyShorterThanFourteenDaysIsMarkedInsufficientWithoutNumbers() {
        Result result = support.calculate(input(flatDaily("2"))
                .leadDays(3)
                .firstSaleDate(AS_OF.minusDays(13))
                .build());

        assertEquals(ReplenishmentDemandSupport.STATUS_INSUFFICIENT, result.getStatus());
        assertNull(result.getAvgDailyQty());
        assertNull(result.getSuggestedQty());
        assertEquals(0, result.getNetDemandQty().compareTo(new BigDecimal("56")));
    }

    @Test
    void missingLeadTimeIsMarkedInsufficientEvenWithLongHistory() {
        Result result = support.calculate(input(flatDaily("2"))
                .firstSaleDate(AS_OF.minusDays(60))
                .build());

        assertEquals(ReplenishmentDemandSupport.STATUS_INSUFFICIENT, result.getStatus());
        assertNull(result.getSuggestedQty());
    }

    @Test
    void suggestionIsRoundedUpToTheMinimumOrderMultiple() {
        Result result = support.calculate(input(flatDaily("1"))
                .leadDays(3)
                .firstSaleDate(AS_OF.minusDays(60))
                .availableQty(new BigDecimal("5"))
                .minOrderQty(new BigDecimal("6"))
                .build());

        assertEquals(0, result.getSuggestedQty().compareTo(new BigDecimal("6")));

        Result withoutMinimum = support.calculate(input(flatDaily("1"))
                .leadDays(3)
                .firstSaleDate(AS_OF.minusDays(60))
                .availableQty(new BigDecimal("5"))
                .build());
        // 10 − 5 = 5，未配置起订量时向上取整到整件
        assertEquals(0, withoutMinimum.getSuggestedQty().compareTo(new BigDecimal("5")));
    }

    @Test
    void safetyStockUsesTheConfiguredServiceLevel() {
        Result ninety = support.calculate(input(spreadDaily())
                .leadDays(3)
                .firstSaleDate(AS_OF.minusDays(60))
                .availableQty(new BigDecimal("50"))
                .serviceLevel(new BigDecimal("90"))
                .build());
        Result ninetyFive = support.calculate(input(spreadDaily())
                .leadDays(3)
                .firstSaleDate(AS_OF.minusDays(60))
                .availableQty(new BigDecimal("50"))
                .serviceLevel(new BigDecimal("95"))
                .build());

        assertEquals(1, ninetyFive.getSafetyQty().compareTo(ninety.getSafetyQty()));
    }

    @Test
    void primaryBindingWinsAndBackupMaximumIsUsedOnlyWithoutPrimary() {
        assertEquals(3, support.resolveLeadDays(List.of(binding("0", 3), binding("1", 9)), null));

        assertEquals(12, support.resolveLeadDays(List.of(binding("1", 9), binding("1", 12)), null));

        // 主供行存在但周期为空时回查历史，不拿备选的值凑
        assertEquals(11, support.resolveLeadDays(List.of(binding("0", null), binding("1", 9)),
                List.of(5L, 7L, 9L, 11L)));
    }

    @Test
    void leadTimeFallsBackToHistoryAndTreatsFewerThanThreeSamplesAsMissing() {
        assertEquals(3, support.resolveLeadDays(null, List.of(1L, 2L, 3L)));
        assertNull(support.resolveLeadDays(null, List.of(4L, 6L)));
        assertNull(support.resolveLeadDays(List.of(), List.of()));
    }

    @Test
    void availableQtyAggregatesMultipleWarehouseRows() {
        ReplenishmentQtyRowDTO first = new ReplenishmentQtyRowDTO();
        first.setStoreId(STORE);
        first.setProductId(PRODUCT);
        first.setQty(new BigDecimal("3"));
        ReplenishmentQtyRowDTO second = new ReplenishmentQtyRowDTO();
        second.setStoreId(STORE);
        second.setProductId(PRODUCT);
        second.setQty(new BigDecimal("4"));

        Map<StoreProductKey, BigDecimal> available = support.availableQty(List.of(first, second));
        assertEquals(0, available.get(key(PRODUCT)).compareTo(new BigDecimal("7")));
    }

    @Test
    void firstSaleDateKeepsTheEarliestRow() {
        ReplenishmentFirstSaleRowDTO later = firstSaleRow(AS_OF.minusDays(5));
        ReplenishmentFirstSaleRowDTO earlier = firstSaleRow(AS_OF.minusDays(40));

        assertEquals(AS_OF.minusDays(40),
                support.firstSaleDates(List.of(later, earlier)).get(key(PRODUCT)));
    }

    private static StoreProductKey key(long productId) {
        return new StoreProductKey(STORE, productId);
    }

    private static Input.InputBuilder input(Map<LocalDate, BigDecimal> daily) {
        return Input.builder()
                .asOfDate(AS_OF)
                .lookbackDays(28)
                .reviewDays(7)
                .serviceLevel(new BigDecimal("90"))
                .dailyNetQty(daily);
    }

    /** 28 天每天 1 件，均价与标准差都是确定值，方便只观察其他量 */
    private static Map<LocalDate, BigDecimal> flatDaily(String qty) {
        Map<LocalDate, BigDecimal> daily = new java.util.HashMap<>();
        for (int index = 0; index < 28; index++) {
            daily.put(AS_OF.minusDays(index), new BigDecimal(qty));
        }
        return daily;
    }

    private static Map<LocalDate, BigDecimal> spreadDaily() {
        Map<LocalDate, BigDecimal> daily = new java.util.HashMap<>();
        daily.put(AS_OF.minusDays(1), new BigDecimal("9"));
        return daily;
    }

    private static ReplenishmentDailyRowDTO dailyRow(LocalDate day, String qty) {
        ReplenishmentDailyRowDTO row = new ReplenishmentDailyRowDTO();
        row.setStoreId(STORE);
        row.setProductId(PRODUCT);
        row.setDay(day);
        row.setQty(new BigDecimal(qty));
        return row;
    }

    private static ReplenishmentPendingRowDTO pendingRow(Long orderItemId, long productId,
                                                         String ordered, String actual) {
        ReplenishmentPendingRowDTO row = new ReplenishmentPendingRowDTO();
        row.setStoreId(STORE);
        row.setProductId(productId);
        row.setOrderItemId(orderItemId);
        row.setOrderedQty(new BigDecimal(ordered));
        row.setActualQty(actual == null ? null : new BigDecimal(actual));
        return row;
    }

    private static ReplenishmentReceivedRowDTO receivedRow(long productId, String actual, String damaged) {
        ReplenishmentReceivedRowDTO row = new ReplenishmentReceivedRowDTO();
        row.setStoreId(STORE);
        row.setProductId(productId);
        row.setActualQty(new BigDecimal(actual));
        row.setDamagedQty(new BigDecimal(damaged));
        return row;
    }

    private static ReplenishmentFirstSaleRowDTO firstSaleRow(LocalDate date) {
        ReplenishmentFirstSaleRowDTO row = new ReplenishmentFirstSaleRowDTO();
        row.setStoreId(STORE);
        row.setProductId(PRODUCT);
        row.setFirstDate(date);
        return row;
    }

    private static ProductSupplierBinding binding(String supplierType, Integer cycle) {
        ProductSupplierBinding binding = new ProductSupplierBinding();
        binding.setSupplierType(supplierType);
        binding.setSupplyCycle(cycle);
        return binding;
    }
}
