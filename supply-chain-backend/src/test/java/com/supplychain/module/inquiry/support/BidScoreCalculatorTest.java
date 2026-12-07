package com.supplychain.module.inquiry.support;

import com.supplychain.module.inquiry.support.BidScoreCalculator.Candidate;
import com.supplychain.module.inquiry.support.BidScoreCalculator.Dimension;
import com.supplychain.module.inquiry.support.BidScoreCalculator.ScoredCandidate;
import com.supplychain.module.inquiry.support.BidScoreCalculator.Weights;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BidScoreCalculatorTest {

    @Test
    void singleBidderScoresWithoutClaimingSuperlative() {
        List<ScoredCandidate> scored = BidScoreCalculator.score(List.of(row().build()));

        ScoredCandidate only = scored.get(0);
        assertEquals(1, only.rank());
        assertEquals(0, new BigDecimal("93.00").compareTo(only.score()));
        assertFalse(only.reason().contains("最低"), "独此一家时不能说价格最低: " + only.reason());
        assertFalse(only.reason().contains("最短"), "独此一家时不能说供货周期最短: " + only.reason());
        assertFalse(only.missing().contains(Dimension.WARRANTY));
    }

    @Test
    void sharedDimensionsReuseReportPrimitives() {
        List<Candidate> group = List.of(
                row().index(1).price("100").cycle("7天").performance("4.5").build(),
                row().index(2).price("200").cycle("14天").performance("3.0").build());

        List<ScoredCandidate> scored = BidScoreCalculator.score(group);

        assertEquals(0, QuoteScoreCalculator.priceScore(new BigDecimal("100"), true,
                        new BigDecimal("100"), new BigDecimal("200"), true)
                .compareTo(scored.get(0).dimensionScore(Dimension.PRICE)));
        assertEquals(0, QuoteScoreCalculator.cycleScore(7, 7, 14)
                .compareTo(scored.get(0).dimensionScore(Dimension.CYCLE)));
        assertEquals(0, QuoteScoreCalculator.performanceScore(new BigDecimal("4.5"))
                .compareTo(scored.get(0).dimensionScore(Dimension.PERFORMANCE)));
    }

    @Test
    void missingFieldsAreAnnotatedAndRenormalized() {
        Candidate bare = row().index(1).winRate(null).performance(null).warranty(null).cycle(null).build();

        List<ScoredCandidate> scored = BidScoreCalculator.score(List.of(bare));

        ScoredCandidate result = scored.get(0);
        assertTrue(result.missing().containsAll(
                List.of(Dimension.CYCLE, Dimension.WARRANTY, Dimension.WIN_RATE, Dimension.PERFORMANCE)));
        assertNull(result.dimensionScore(Dimension.WIN_RATE));
        // 剩下价格/可供率/配送三维的权重和是 0.55，两项满分之下加权平均仍是满分
        assertEquals(0, new BigDecimal("100.00").compareTo(result.score()));
        assertTrue(result.reason().contains("未参与评分"), result.reason());
        assertTrue(result.reason().contains("履约评分"), result.reason());
    }

    @Test
    void invalidPriceRowIsFlaggedAndSortedLast() {
        List<ScoredCandidate> scored = BidScoreCalculator.score(List.of(
                row().index(1).price("0").build(),
                row().index(2).price("100").build()));

        ScoredCandidate healthy = scored.get(0);
        assertEquals(1, healthy.rank());
        assertFalse(healthy.dataAbnormal());

        ScoredCandidate broken = scored.get(1);
        assertTrue(broken.dataAbnormal(), "单价为 0 的行要标数据异常");
        assertEquals(2, broken.rank(), "数据异常行排在最后");
        assertEquals(0, BigDecimal.ZERO.compareTo(broken.dimensionScore(Dimension.PRICE)));
        // 单价非正按 0 分计入而不是当缺失剔除：剔除后归一会把其余维度放大成满分，异常行反而靠前
        assertTrue(broken.score().compareTo(healthy.score()) < 0);
        assertTrue(broken.reason().contains("数据异常已置底"), broken.reason());
    }

    @Test
    void heavierWarrantyWeightReordersTheSameData() {
        List<Candidate> group = List.of(
                row().index(1).price("80").warranty("NONE").build(),
                row().index(2).price("100").warranty("DAYS_90").build());

        List<ScoredCandidate> priceFirst = BidScoreCalculator.score(group);
        assertEquals(1, priceFirst.get(0).candidate().supplierIndex(), "默认权重下低价方在前");

        List<ScoredCandidate> warrantyFirst = BidScoreCalculator.score(group,
                Weights.DEFAULT.with(Dimension.PRICE, new BigDecimal("0.05"))
                        .with(Dimension.WARRANTY, new BigDecimal("0.90")));
        assertEquals(2, warrantyFirst.get(0).candidate().supplierIndex(), "质保权重大幅抬高后长质保方在前");
    }

    @Test
    void supplyCoverageCapsAtFullAndCountsZeroAsAnswer() {
        assertEquals(0, new BigDecimal("100").compareTo(
                BidScoreCalculator.score(List.of(row().supply("900").build())).get(0)
                        .dimensionScore(Dimension.SUPPLY)));
        assertEquals(0, BigDecimal.ZERO.compareTo(
                BidScoreCalculator.score(List.of(row().supply("0").build())).get(0)
                        .dimensionScore(Dimension.SUPPLY)));
        assertTrue(BidScoreCalculator.score(List.of(row().supply(null).build())).get(0)
                .missing().contains(Dimension.SUPPLY));
    }

    @Test
    void halfCoverageIsNamedInReason() {
        ScoredCandidate half = BidScoreCalculator.score(List.of(
                row().index(1).supply("50").build(),
                row().index(2).supply("100").build())).stream()
                .filter(s -> s.candidate().supplierIndex() == 1)
                .findFirst().orElseThrow();

        assertTrue(half.reason().contains("只能覆盖本次需求的 50%"), half.reason());
    }

    @Test
    void noUsableDimensionLeavesScoreEmpty() {
        Candidate bare = row().price(null).demand(null).supply(null).cycle(null)
                .delivery(null).warranty(null).winRate(null).performance(null).build();

        ScoredCandidate scored = BidScoreCalculator.score(List.of(bare)).get(0);

        assertNull(scored.score());
        assertTrue(scored.reason().contains("没有任何可评维度"), scored.reason());
        assertEquals(Dimension.values().length, scored.missing().size());
    }

    @Test
    void groupsRankIndependentlyPerItem() {
        List<ScoredCandidate> scored = BidScoreCalculator.score(List.of(
                row().item("201").index(1).price("120").build(),
                row().item("201").index(2).price("100").build(),
                row().item("202").index(1).price("90").build(),
                row().item("202").index(2).price("95").build()));

        assertEquals(4, scored.size());
        assertEquals(List.of("201", "201", "202", "202"),
                scored.stream().map(s -> s.candidate().itemKey()).toList());
        assertEquals(List.of(1, 2, 1, 2), scored.stream().map(ScoredCandidate::rank).toList());
        // 201 里 index2 便宜、202 里 index1 便宜，两组各自的第一名不是同一个供应商
        assertEquals(2, scored.get(0).candidate().supplierIndex());
        assertEquals(1, scored.get(2).candidate().supplierIndex());
    }

    @Test
    void warrantyDictLadderMapsToDays() {
        assertEquals(0, BidScoreCalculator.warrantyDays("NONE"));
        assertEquals(7, BidScoreCalculator.warrantyDays("DAYS_7"));
        assertEquals(90, BidScoreCalculator.warrantyDays("DAYS_90"));
        assertEquals(365, BidScoreCalculator.warrantyDays("YEAR_1"));
        assertNull(BidScoreCalculator.warrantyDays("LIFETIME"));
        assertNull(BidScoreCalculator.warrantyDays(" "));
        assertNull(BidScoreCalculator.warrantyDays(null));
    }

    /** 一家之言的默认行：只有价格与质保按用例改，其余维度取一组「本组内持平」的值，避免断言里塞满无关参数 */
    private static Builder row() {
        return new Builder();
    }

    private static final class Builder {
        private String item = "101";
        private int index = 1;
        private BigDecimal price = dec("100");
        private BigDecimal demand = dec("100");
        private BigDecimal supply = dec("100");
        private String cycle = "7天";
        private String delivery = "DOOR_TO_DOOR";
        private String warranty = "DAYS_30";
        private BigDecimal winRate = dec("50");
        private BigDecimal performance = dec("4.0");

        Builder item(String value) {
            this.item = value;
            return this;
        }

        Builder index(int value) {
            this.index = value;
            return this;
        }

        Builder price(String value) {
            this.price = dec(value);
            return this;
        }

        Builder demand(String value) {
            this.demand = dec(value);
            return this;
        }

        Builder supply(String value) {
            this.supply = dec(value);
            return this;
        }

        Builder cycle(String value) {
            this.cycle = value;
            return this;
        }

        Builder delivery(String value) {
            this.delivery = value;
            return this;
        }

        Builder warranty(String value) {
            this.warranty = value;
            return this;
        }

        Builder winRate(String value) {
            this.winRate = dec(value);
            return this;
        }

        Builder performance(String value) {
            this.performance = dec(value);
            return this;
        }

        Candidate build() {
            return new Candidate(item, index, (long) (index * 100), (long) index, (long) index,
                    price, demand, supply, cycle, delivery, warranty, winRate, performance);
        }

        private static BigDecimal dec(String value) {
            return value == null ? null : new BigDecimal(value);
        }
    }
}
