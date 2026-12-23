package com.supplychain.module.wms.support;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 效期判定：库存列表与临期预警共用同一口径，预警窗口取仓库配置的提前天数
 *
 * @author LiuShengDong
 * @since 2026-12-13
 */
public final class WmsExpirySupport {

    public static final String STATUS_EXPIRED = "expired";
    public static final String STATUS_EXPIRING = "expiring";
    public static final String STATUS_NORMAL = "normal";
    public static final String STATUS_WITHIN_7 = "within7";
    public static final String STATUS_WARNING = "warning";

    private WmsExpirySupport() {
    }

    /**
     * @param expiryDate 有效期至，为空表示未登记效期
     * @param today      业务当天
     * @return 距有效期天数，当天到期为 0，已过期为负数；未登记效期返回 null
     */
    public static Integer daysToExpiry(LocalDate expiryDate, LocalDate today) {
        return expiryDate == null ? null : (int) ChronoUnit.DAYS.between(today, expiryDate);
    }

    /**
     * 到期当天仍可销售，算临期；窗口天数为 0 表示不预警
     */
    public static String status(Integer daysToExpiry, Integer warnDays) {
        if (daysToExpiry == null) {
            return null;
        }
        if (daysToExpiry < 0) {
            return STATUS_EXPIRED;
        }
        if (warnDays != null && warnDays > 0 && daysToExpiry <= warnDays) {
            return STATUS_EXPIRING;
        }
        return STATUS_NORMAL;
    }

    /**
     * 临期预警页的三档：已过期、7 天内到期（含第 7 天）、预警期内；调用方已按预警窗口过滤
     */
    public static String warningBucket(Integer daysToExpiry) {
        if (daysToExpiry == null) {
            return null;
        }
        if (daysToExpiry < 0) {
            return STATUS_EXPIRED;
        }
        return daysToExpiry <= 7 ? STATUS_WITHIN_7 : STATUS_WARNING;
    }
}
