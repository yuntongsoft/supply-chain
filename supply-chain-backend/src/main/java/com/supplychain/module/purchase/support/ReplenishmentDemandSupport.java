package com.supplychain.module.purchase.support;

import com.supplychain.common.enums.SupplierTypeEnum;
import com.supplychain.common.util.QuantileUtil;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.purchase.dto.ReplenishmentDailyRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentFirstSaleRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentLeadRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentPendingRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentQtyRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentReceivedRowDTO;
import lombok.Builder;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 补货建议的统计口径：所有跨行累计与取整都在这里完成，SQL 只提供原始行。
 * <p>
 * 已收合格量只是展示位，它等于入库量、已经体现在可用库存里，不能再与待到货相加；
 * 供货周期先取绑定值（主供优先，无主供取最慢），绑定给不出才回查历史发货-收货间隔的 P90。
 * 本类不调模型也不访问数据库，AI 关闭时同一份建议照常产出。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Component
public class ReplenishmentDemandSupport {

    /** 首次销售距截止日不足 14 天时，日均与标准差都不可信，只落「数据不足」 */
    public static final int MIN_HISTORY_DAYS = 14;

    public static final int STATUS_INSUFFICIENT = 0;

    public static final int STATUS_PENDING = 1;

    /** 服务水平只有这两档 Z 系数，中间的百分比算不出区别，策略表单与保存校验都按这两个值收 */
    public static final BigDecimal SERVICE_LEVEL_90 = new BigDecimal("90");

    public static final BigDecimal SERVICE_LEVEL_95 = new BigDecimal("95");

    private static final BigDecimal Z_90 = new BigDecimal("1.28");

    private static final BigDecimal Z_95 = new BigDecimal("1.65");

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private static final int CALC_SCALE = 4;

    private static final int QTY_SCALE = 2;

    /**
     * 期间日净需求：同一 (门店, 商品, 日) 的重复行在此合并，退货为负数
     */
    public Map<StoreProductKey, Map<LocalDate, BigDecimal>> dailyNet(List<ReplenishmentDailyRowDTO> rows) {
        Map<StoreProductKey, Map<LocalDate, BigDecimal>> result = new LinkedHashMap<>();
        if (rows == null) {
            return result;
        }
        for (ReplenishmentDailyRowDTO row : rows) {
            if (row.getStoreId() == null || row.getProductId() == null || row.getDay() == null) {
                continue;
            }
            StoreProductKey key = new StoreProductKey(row.getStoreId(), row.getProductId());
            result.computeIfAbsent(key, k -> new LinkedHashMap<>())
                    .merge(row.getDay(), nvl(row.getQty()), BigDecimal::add);
        }
        return result;
    }

    /**
     * 待到货：同一采购明细的多条收货先累计再减，缺收货行的明细按全量在途计；单行结果不低于 0
     */
    public Map<StoreProductKey, BigDecimal> pendingReceipts(List<ReplenishmentPendingRowDTO> rows) {
        Map<StoreProductKey, BigDecimal> result = new LinkedHashMap<>();
        if (rows == null) {
            return result;
        }
        Map<Long, PendingItem> byItem = new LinkedHashMap<>();
        for (ReplenishmentPendingRowDTO row : rows) {
            if (row.getOrderItemId() == null || row.getStoreId() == null || row.getProductId() == null) {
                continue;
            }
            PendingItem item = byItem.computeIfAbsent(row.getOrderItemId(),
                    id -> new PendingItem(row.getStoreId(), row.getProductId(), nvl(row.getOrderedQty())));
            item.received = item.received.add(nvl(row.getActualQty()));
        }
        for (PendingItem item : byItem.values()) {
            BigDecimal pending = item.ordered.subtract(item.received).max(ZERO);
            result.merge(new StoreProductKey(item.storeId, item.productId), pending, BigDecimal::add);
        }
        return result;
    }

    /**
     * 期间收货：已收合格 = Σ(实收 − 破损)，破损单独留展示位，两者都不回加到可用库存
     */
    public Map<StoreProductKey, Received> received(List<ReplenishmentReceivedRowDTO> rows) {
        Map<StoreProductKey, Received> result = new LinkedHashMap<>();
        if (rows == null) {
            return result;
        }
        for (ReplenishmentReceivedRowDTO row : rows) {
            if (row.getStoreId() == null || row.getProductId() == null) {
                continue;
            }
            StoreProductKey key = new StoreProductKey(row.getStoreId(), row.getProductId());
            BigDecimal qualified = nvl(row.getActualQty()).subtract(nvl(row.getDamagedQty()));
            result.merge(key, new Received(qualified, nvl(row.getDamagedQty())),
                    (left, right) -> new Received(left.qualified().add(right.qualified()),
                            left.damaged().add(right.damaged())));
        }
        return result;
    }

    public Map<StoreProductKey, BigDecimal> availableQty(List<ReplenishmentQtyRowDTO> rows) {
        Map<StoreProductKey, BigDecimal> result = new LinkedHashMap<>();
        if (rows == null) {
            return result;
        }
        for (ReplenishmentQtyRowDTO row : rows) {
            if (row.getStoreId() == null || row.getProductId() == null) {
                continue;
            }
            result.merge(new StoreProductKey(row.getStoreId(), row.getProductId()), nvl(row.getQty()),
                    BigDecimal::add);
        }
        return result;
    }

    public Map<StoreProductKey, LocalDate> firstSaleDates(List<ReplenishmentFirstSaleRowDTO> rows) {
        Map<StoreProductKey, LocalDate> result = new LinkedHashMap<>();
        if (rows == null) {
            return result;
        }
        for (ReplenishmentFirstSaleRowDTO row : rows) {
            if (row.getStoreId() == null || row.getProductId() == null || row.getFirstDate() == null) {
                continue;
            }
            StoreProductKey key = new StoreProductKey(row.getStoreId(), row.getProductId());
            result.merge(key, row.getFirstDate(), (left, right) -> left.isBefore(right) ? left : right);
        }
        return result;
    }

    public Map<StoreProductKey, List<Long>> leadSamples(List<ReplenishmentLeadRowDTO> rows) {
        Map<StoreProductKey, List<Long>> result = new LinkedHashMap<>();
        if (rows == null) {
            return result;
        }
        for (ReplenishmentLeadRowDTO row : rows) {
            if (row.getStoreId() == null || row.getProductId() == null || row.getDays() == null) {
                continue;
            }
            result.computeIfAbsent(new StoreProductKey(row.getStoreId(), row.getProductId()),
                    k -> new ArrayList<>()).add(row.getDays().longValue());
        }
        return result;
    }

    /**
     * 供货周期来源顺序固定：主供绑定优先；无主供取全部启用绑定的最大值（保守，不做均值）；
     * 绑定给不出有效天数时才用历史样本取 P90，样本不足返回 null 由调用方标数据不足
     */
    public Integer resolveLeadDays(List<ProductSupplierBinding> bindings, List<Long> samples) {
        ProductSupplierBinding primary = null;
        int maxCycle = -1;
        if (bindings != null) {
            for (ProductSupplierBinding binding : bindings) {
                if (SupplierTypeEnum.MAIN_SUPPLIER.getCode().equals(binding.getSupplierType())) {
                    primary = binding;
                    break;
                }
            }
            if (primary == null) {
                for (ProductSupplierBinding binding : bindings) {
                    Integer cycle = positive(binding.getSupplyCycle());
                    if (cycle != null && cycle > maxCycle) {
                        maxCycle = cycle;
                    }
                }
                if (maxCycle > 0) {
                    return maxCycle;
                }
            }
        }
        if (primary != null) {
            Integer cycle = positive(primary.getSupplyCycle());
            if (cycle != null) {
                return cycle;
            }
        }
        Long p90 = QuantileUtil.p90(samples);
        return p90 == null ? null : p90.intValue();
    }

    /**
     * 建议量 = max(0, 日均 × (供货周期 + 复核周期) + 安全库存 − 可用 − 待到货)，再按最小起订量取整。
     * 日均按 lookback_days 个日历天摊（含零销售日），否则低频商品的日均会被虚高
     */
    public Result calculate(Input input) {
        int lookback = Math.max(1, input.getLookbackDays());
        int review = Math.max(0, input.getReviewDays());
        Map<LocalDate, BigDecimal> daily = input.getDailyNetQty() == null ? Map.of() : input.getDailyNetQty();
        LocalDate asOf = input.getAsOfDate();
        LocalDate start = asOf.minusDays(lookback - 1);

        BigDecimal netDemand = ZERO;
        for (int index = 0; index < lookback; index++) {
            netDemand = netDemand.add(daily.getOrDefault(start.plusDays(index), ZERO));
        }
        netDemand = netDemand.setScale(QTY_SCALE, RoundingMode.HALF_UP);

        BigDecimal available = nvl(input.getAvailableQty()).setScale(QTY_SCALE, RoundingMode.HALF_UP);
        BigDecimal pending = nvl(input.getPendingRecvQty()).setScale(QTY_SCALE, RoundingMode.HALF_UP);
        BigDecimal received = nvl(input.getReceivedQty()).setScale(QTY_SCALE, RoundingMode.HALF_UP);
        BigDecimal damaged = nvl(input.getDamagedQty()).setScale(QTY_SCALE, RoundingMode.HALF_UP);
        Integer leadDays = positive(input.getLeadDays());

        Result.ResultBuilder builder = Result.builder()
                .netDemandQty(netDemand)
                .leadDays(leadDays)
                .availableQty(available)
                .pendingRecvQty(pending)
                .receivedQty(received)
                .damagedQty(damaged);

        boolean historyEnough = input.getFirstSaleDate() != null
                && ChronoUnit.DAYS.between(input.getFirstSaleDate(), asOf) >= MIN_HISTORY_DAYS;
        if (!historyEnough || leadDays == null) {
            return builder.status(STATUS_INSUFFICIENT).build();
        }

        BigDecimal avgDaily = netDemand.divide(BigDecimal.valueOf(lookback), CALC_SCALE, RoundingMode.HALF_UP);
        double mean = netDemand.doubleValue() / lookback;
        double sumSquares = 0;
        for (int index = 0; index < lookback; index++) {
            double deviation = daily.getOrDefault(start.plusDays(index), ZERO).doubleValue() - mean;
            sumSquares += deviation * deviation;
        }
        BigDecimal stddev = BigDecimal.valueOf(Math.sqrt(sumSquares / lookback))
                .setScale(CALC_SCALE, RoundingMode.HALF_UP);

        BigDecimal z = input.getServiceLevel() != null
                && input.getServiceLevel().compareTo(SERVICE_LEVEL_95) >= 0 ? Z_95 : Z_90;
        BigDecimal safety = z.multiply(stddev)
                .multiply(BigDecimal.valueOf(Math.sqrt(leadDays + review)))
                .setScale(CALC_SCALE, RoundingMode.HALF_UP);

        BigDecimal raw = avgDaily.multiply(BigDecimal.valueOf(leadDays + review))
                .add(safety)
                .subtract(available)
                .subtract(pending)
                .max(ZERO);

        return builder.status(STATUS_PENDING)
                .avgDailyQty(avgDaily)
                .dailyStddev(stddev)
                .safetyQty(safety)
                .suggestedQty(roundUp(raw, input.getMinOrderQty()))
                .build();
    }

    /** 有最小起订量时取它的整数倍，未配置时向上取整到整件 */
    private BigDecimal roundUp(BigDecimal qty, BigDecimal minOrderQty) {
        if (minOrderQty != null && minOrderQty.signum() > 0) {
            return qty.divide(minOrderQty, 0, RoundingMode.CEILING)
                    .multiply(minOrderQty)
                    .setScale(QTY_SCALE, RoundingMode.HALF_UP);
        }
        return qty.setScale(0, RoundingMode.CEILING).setScale(QTY_SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private static Integer positive(Integer value) {
        return value == null || value <= 0 ? null : value;
    }

    /** 门店与商品是建议行的唯一定位键，跨行累计都按它归并 */
    public record StoreProductKey(Long storeId, Long productId) {
    }

    /** 期间收货的两个展示量 */
    public record Received(BigDecimal qualified, BigDecimal damaged) {
    }

    private static final class PendingItem {
        private final Long storeId;
        private final Long productId;
        private final BigDecimal ordered;
        private BigDecimal received = ZERO;

        private PendingItem(Long storeId, Long productId, BigDecimal ordered) {
            this.storeId = storeId;
            this.productId = productId;
            this.ordered = ordered;
        }
    }

    @Data
    @Builder
    public static class Input {
        private LocalDate asOfDate;
        private int lookbackDays;
        private int reviewDays;
        private BigDecimal serviceLevel;
        private BigDecimal minOrderQty;
        private Map<LocalDate, BigDecimal> dailyNetQty;
        private LocalDate firstSaleDate;
        private BigDecimal availableQty;
        private BigDecimal pendingRecvQty;
        private BigDecimal receivedQty;
        private BigDecimal damagedQty;
        private Integer leadDays;
    }

    @Data
    @Builder
    public static class Result {
        private int status;
        private BigDecimal netDemandQty;
        private BigDecimal avgDailyQty;
        private BigDecimal dailyStddev;
        private Integer leadDays;
        private BigDecimal availableQty;
        private BigDecimal pendingRecvQty;
        private BigDecimal receivedQty;
        private BigDecimal damagedQty;
        private BigDecimal safetyQty;
        private BigDecimal suggestedQty;
    }
}
