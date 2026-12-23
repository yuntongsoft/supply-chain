package com.supplychain.module.wms.support;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 效期判定边界：到期当天仍可销售、预警窗口取闭区间、未登记效期不参与判定
 *
 * @author LiuShengDong
 * @since 2026-12-13
 */
class WmsExpirySupportTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 13);

    @Test
    void daysToExpiryShouldBeZeroOnExpiryDayAndNegativeAfter() {
        assertEquals(Integer.valueOf(0), WmsExpirySupport.daysToExpiry(TODAY, TODAY));
        assertEquals(Integer.valueOf(-1), WmsExpirySupport.daysToExpiry(TODAY.minusDays(1), TODAY));
        assertEquals(Integer.valueOf(30), WmsExpirySupport.daysToExpiry(TODAY.plusDays(30), TODAY));
        assertNull(WmsExpirySupport.daysToExpiry(null, TODAY));
    }

    @Test
    void statusShouldTreatExpiryDayAndWindowEdgeAsExpiring() {
        assertEquals(WmsExpirySupport.STATUS_EXPIRED, WmsExpirySupport.status(-1, 30));
        assertEquals(WmsExpirySupport.STATUS_EXPIRING, WmsExpirySupport.status(0, 30));
        assertEquals(WmsExpirySupport.STATUS_EXPIRING, WmsExpirySupport.status(30, 30));
        assertEquals(WmsExpirySupport.STATUS_NORMAL, WmsExpirySupport.status(31, 30));
        assertNull(WmsExpirySupport.status(null, 30));
    }

    @Test
    void statusShouldNotWarnWhenWindowIsZeroOrMissing() {
        assertEquals(WmsExpirySupport.STATUS_NORMAL, WmsExpirySupport.status(0, 0));
        assertEquals(WmsExpirySupport.STATUS_NORMAL, WmsExpirySupport.status(5, -1));
        assertEquals(WmsExpirySupport.STATUS_NORMAL, WmsExpirySupport.status(5, null));
        assertEquals(WmsExpirySupport.STATUS_EXPIRED, WmsExpirySupport.status(-1, 0));
    }

    @Test
    void warningBucketShouldIncludeSeventhDayInWithinSeven() {
        assertEquals(WmsExpirySupport.STATUS_EXPIRED, WmsExpirySupport.warningBucket(-1));
        assertEquals(WmsExpirySupport.STATUS_WITHIN_7, WmsExpirySupport.warningBucket(0));
        assertEquals(WmsExpirySupport.STATUS_WITHIN_7, WmsExpirySupport.warningBucket(6));
        assertEquals(WmsExpirySupport.STATUS_WITHIN_7, WmsExpirySupport.warningBucket(7));
        assertEquals(WmsExpirySupport.STATUS_WARNING, WmsExpirySupport.warningBucket(8));
        assertNull(WmsExpirySupport.warningBucket(null));
    }
}
