package com.supplychain.common.ai;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 三条交付判据的可失败断言：按词组枚举实现的版本过不了「已经自动生成了要货单」这一条。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
class AiTextGuardTest {

    private static final int WIDTH = 200;

    /** 本次上送的结构化事实：数量 200、覆盖天数 3.5、缺货率 12.5 */
    private static final List<Object> FACTS = List.of(
            "PR20261207001", new BigDecimal("200.00"), new BigDecimal("3.50"), "12.5");

    @Test
    void plainRationaleWithTraceableNumbersIsDelivered() {
        AiTextGuard.Verdict verdict = AiTextGuard.deliver(
                "本次要货 200，按日均算可用只够 3.5 天，近 7 日缺货率 12.5%", WIDTH, FACTS, List.of());

        assertTrue(verdict.passed());
        assertEquals("本次要货 200，按日均算可用只够 3.5 天，近 7 日缺货率 12.5%", verdict.text());
    }

    /** 「已生成要货单」拦得住、写成「已经自动生成了要货单」就匹不上——后者恰恰是最该拦的那句 */
    @Test
    void adverbFormOfCompletedActionIsStillBlocked() {
        assertFalse(AiTextGuard.deliver("已经自动生成了要货单，请等待发货", WIDTH, FACTS, List.of()).passed());
        assertFalse(AiTextGuard.deliver("已生成要货单", WIDTH, FACTS, List.of()).passed());
        assertTrue(AiTextGuard.claimsDone("已自动为贵方安排补发", List.of()));
        assertTrue(AiTextGuard.claimsDone("系统已通知供应商改价", List.of()));
    }

    @Test
    void docAndRoleNamingCountsAsCompletedAction() {
        assertFalse(AiTextGuard.deliver("已确认中标供应商为 A 家", WIDTH, FACTS, List.of()).passed());
        assertFalse(AiTextGuard.deliver("已通知门店准备收货", WIDTH, FACTS, List.of()).passed());
    }

    /** 对既有状态的正常描述不能被成批拦掉，否则界面上只剩一排看不出缘由的空草稿 */
    @Test
    void statusDescriptionOfExistingStateIsNotAClaim() {
        assertTrue(AiTextGuard.deliver("近 7 日已盘点的品规缺货率 12.5%", WIDTH, FACTS, List.of()).passed());
        assertTrue(AiTextGuard.deliver("已签收的门店有三家", WIDTH, FACTS, List.of()).passed());
        assertTrue(AiTextGuard.deliver("该商品近三次询价均未中标", WIDTH, FACTS, List.of()).passed());
    }

    /** 「已提交」在审核弹窗里就是替人下了结论，宁可空这一位 */
    @Test
    void claimedSubmissionIsBlocked() {
        assertFalse(AiTextGuard.deliver("该批报价已于昨日提交", WIDTH, FACTS, List.of()).passed());
    }

    @Test
    void inventedNumberBlocksOnlyTheTextSlot() {
        AiTextGuard.Verdict verdict = AiTextGuard.deliver(
                "建议按进价 3.85 结算，可省 1200 元", WIDTH, FACTS, List.of());

        assertFalse(verdict.passed());
        assertNull(verdict.text());
        assertTrue(verdict.blockedReason().contains("3.85"));
    }

    @Test
    void oversizedTextIsDroppedNotCutInHalf() {
        String longText = "该行历史采购量为 200，建议维持".repeat(12);

        AiTextGuard.Verdict verdict = AiTextGuard.deliver(longText, 60, FACTS, List.of());

        assertFalse(verdict.passed());
        assertEquals("超位宽", verdict.blockedReason());
    }

    @Test
    void blankTextIsNotAViolation() {
        assertTrue(AiTextGuard.deliver("  ", WIDTH, FACTS, List.of()).passed());
        assertTrue(AiTextGuard.deliver(null, WIDTH, FACTS, List.of()).passed());
    }

    /** 领域短语由环节自己追加，通用层不收「已发货」这类履约状态描述 */
    @Test
    void extraPhrasesAreAppendedByTheCaller() {
        assertTrue(AiTextGuard.deliver("我方已发货，请查收", WIDTH, FACTS, List.of()).passed());
        assertFalse(AiTextGuard.deliver("我方已发货，请查收", WIDTH, FACTS, List.of("已发货")).passed());
    }

    @Test
    void windowNumbersBiggerThanAYearAreStillChecked() {
        assertFalse(AiTextGuard.deliver("覆盖 400 天库存", WIDTH, FACTS, List.of()).passed());
    }
}
