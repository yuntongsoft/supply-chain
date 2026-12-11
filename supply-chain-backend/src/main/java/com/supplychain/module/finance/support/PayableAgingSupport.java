package com.supplychain.module.finance.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.module.finance.entity.LedgerEntry;
import com.supplychain.module.finance.mapper.LedgerEntryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 应付账龄：把付款按业务日期先进先出摊到最早的未清收货行上，剩下的余额按到期日分桶
 * 不落行级核销表，核销关系只在读取时成立，所以作废反向行天然参与摊派；
 * 摊不掉的冲减即超付，单独出列，保证「五个账龄桶之和 − 超付 = 未付」
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayableAgingSupport {

    /** 建立应付槽位：收货行，以及退供作废这类把应付加回来的反向行 */
    private static final Set<String> CHARGE_TYPES = Set.of(
            StatusEnum.LedgerEntryType.PURCHASE_RECEIVING.getValue(),
            StatusEnum.LedgerEntryType.PURCHASE_RETURN_REVERSE.getValue());

    /** 冲减应付：退供、折让、收货作废反向行、付款 */
    private static final Set<String> CREDIT_TYPES = Set.of(
            StatusEnum.LedgerEntryType.PURCHASE_RETURN.getValue(),
            StatusEnum.LedgerEntryType.ALLOWANCE.getValue(),
            StatusEnum.LedgerEntryType.PURCHASE_RECEIVING_REVERSE.getValue(),
            StatusEnum.LedgerEntryType.PAYMENT.getValue());

    /** 结算单作废反向行：原行是付款时它把已付额度退回来，等于一笔新的应付槽位 */
    private static final String BILL_REVERSE = StatusEnum.LedgerEntryType.BILL_REVERSE.getValue();

    private static final Set<String> ENTRY_TYPES;

    static {
        Set<String> types = new TreeSet<>(CHARGE_TYPES);
        types.addAll(CREDIT_TYPES);
        types.add(BILL_REVERSE);
        ENTRY_TYPES = Set.copyOf(types);
    }

    /** 账龄桶边界（逾期天数） */
    private static final int BUCKET_30 = 30;
    private static final int BUCKET_60 = 60;
    private static final int BUCKET_90 = 90;

    private final LedgerEntryMapper ledgerEntryMapper;

    /**
     * 单个供应商的未清余额分布
     *
     * @param unpaid          未付余额 = 五个桶之和 − 超付
     * @param notDue          未到期
     * @param overdue30       逾期 1-30 天
     * @param overdue60       逾期 31-60 天
     * @param overdue90       逾期 61-90 天
     * @param overdue90Plus   逾期 90 天以上
     * @param overpaid        冲减超出全部未清槽位的部分，即超付或预付
     * @param earliestDueDate 最早未清到期日
     * @param earliestBizDate 最早未清业务日期
     */
    public record Aging(BigDecimal unpaid, BigDecimal notDue, BigDecimal overdue30, BigDecimal overdue60,
                        BigDecimal overdue90, BigDecimal overdue90Plus, BigDecimal overpaid,
                        LocalDate earliestDueDate, LocalDate earliestBizDate) {

        /** 逾期合计：四个逾期桶之和，未到期不计 */
        public BigDecimal overdueTotal() {
            return overdue30.add(overdue60).add(overdue90).add(overdue90Plus);
        }
    }

    /**
     * 按供应商计算账龄
     *
     * @param supplierIds 供应商ID集合
     * @param asOf        账龄截止日，取今天
     * @return 供应商ID → 账龄；没有相关分录的供应商不在结果里
     */
    public Map<Long, Aging> allocate(Collection<Long> supplierIds, LocalDate asOf) {
        if (supplierIds == null || supplierIds.isEmpty()) {
            return Map.of();
        }
        // 与 LedgerEntryMapper.xml 三条投影同口径：供应商ID 与门店/物流方的主键共用一段数值空间，
        // 少了这个谓词就会把别人的分录摊进这家供应商的账龄，且卡片与列表必然对不上
        List<LedgerEntry> rows = ledgerEntryMapper.selectList(new LambdaQueryWrapper<LedgerEntry>()
                .eq(LedgerEntry::getPartyType, LedgerSupport.PARTY_SUPPLIER)
                .in(LedgerEntry::getPartyId, supplierIds)
                .in(LedgerEntry::getEntryType, ENTRY_TYPES)
                .orderByAsc(LedgerEntry::getBizDate)
                .orderByAsc(LedgerEntry::getId));
        Map<Long, String> originTypes = originTypes(rows);

        Map<Long, List<LedgerEntry>> byParty = new HashMap<>();
        for (LedgerEntry row : rows) {
            if (row.getPartyId() == null) {
                continue;
            }
            byParty.computeIfAbsent(row.getPartyId(), key -> new ArrayList<>()).add(row);
        }

        Map<Long, Aging> result = new HashMap<>(byParty.size());
        for (Map.Entry<Long, List<LedgerEntry>> entry : byParty.entrySet()) {
            result.put(entry.getKey(), allocateParty(entry.getValue(), asOf, originTypes));
        }
        return result;
    }

    private Aging allocateParty(List<LedgerEntry> rows, LocalDate asOf, Map<Long, String> originTypes) {
        List<Slot> slots = new ArrayList<>();
        List<LedgerEntry> credits = new ArrayList<>();
        for (LedgerEntry row : rows) {
            if (nvl(row.getAmount()).signum() == 0) {
                continue;
            }
            if (CHARGE_TYPES.contains(row.getEntryType()) || isPaymentReversal(row, originTypes)) {
                slots.add(new Slot(row.getBizDate(), row.getDueDate(), row.getAmount().abs()));
            } else if (CREDIT_TYPES.contains(row.getEntryType())) {
                credits.add(row);
            }
        }
        slots.sort(Comparator.comparing((Slot slot) -> slot.dueDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(slot -> slot.bizDate, Comparator.nullsLast(Comparator.naturalOrder())));
        credits.sort(Comparator.comparing(LedgerEntry::getBizDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(LedgerEntry::getId, Comparator.nullsLast(Comparator.naturalOrder())));
        return bucket(slots, consume(slots, credits), asOf);
    }

    /**
     * 冲减按先进先出吃掉槽位，吃不完的部分即超付
     */
    private BigDecimal consume(List<Slot> slots, List<LedgerEntry> credits) {
        int head = 0;
        BigDecimal unmatched = BigDecimal.ZERO;
        for (LedgerEntry credit : credits) {
            BigDecimal amount = nvl(credit.getAmount()).abs();
            while (amount.signum() > 0 && head < slots.size()) {
                Slot slot = slots.get(head);
                BigDecimal take = slot.amount.min(amount);
                slot.amount = slot.amount.subtract(take);
                amount = amount.subtract(take);
                if (slot.amount.signum() == 0) {
                    head++;
                }
            }
            unmatched = unmatched.add(amount);
        }
        return DecimalScale.amount(unmatched);
    }

    private Aging bucket(List<Slot> slots, BigDecimal overpaid, LocalDate asOf) {
        BigDecimal notDue = BigDecimal.ZERO;
        BigDecimal overdue30 = BigDecimal.ZERO;
        BigDecimal overdue60 = BigDecimal.ZERO;
        BigDecimal overdue90 = BigDecimal.ZERO;
        BigDecimal overdue90Plus = BigDecimal.ZERO;
        BigDecimal open = BigDecimal.ZERO;
        LocalDate earliestDue = null;
        LocalDate earliestBiz = null;
        for (Slot slot : slots) {
            if (slot.amount.signum() <= 0) {
                continue;
            }
            open = open.add(slot.amount);
            // 反向行不带到期日，按业务日期兜底，否则作废回滚会被当成未到期而少算逾期
            LocalDate due = slot.dueDate != null ? slot.dueDate : slot.bizDate;
            if (due == null || !due.isBefore(asOf)) {
                notDue = notDue.add(slot.amount);
            } else if (ChronoUnit.DAYS.between(due, asOf) <= BUCKET_30) {
                overdue30 = overdue30.add(slot.amount);
            } else if (ChronoUnit.DAYS.between(due, asOf) <= BUCKET_60) {
                overdue60 = overdue60.add(slot.amount);
            } else if (ChronoUnit.DAYS.between(due, asOf) <= BUCKET_90) {
                overdue90 = overdue90.add(slot.amount);
            } else {
                overdue90Plus = overdue90Plus.add(slot.amount);
            }
            earliestDue = earlier(earliestDue, due);
            earliestBiz = earlier(earliestBiz, slot.bizDate);
        }
        return new Aging(DecimalScale.amount(open.subtract(overpaid)), DecimalScale.amount(notDue),
                DecimalScale.amount(overdue30), DecimalScale.amount(overdue60), DecimalScale.amount(overdue90),
                DecimalScale.amount(overdue90Plus), overpaid, earliestDue, earliestBiz);
    }

    /**
     * 结算单作废只冲它挂的那张结算单：原行是付款才算回到未付，是发票的不动未付
     */
    private boolean isPaymentReversal(LedgerEntry row, Map<Long, String> originTypes) {
        return BILL_REVERSE.equals(row.getEntryType())
                && row.getReverseOf() != null
                && StatusEnum.LedgerEntryType.PAYMENT.getValue().equals(originTypes.get(row.getReverseOf()));
    }

    private Map<Long, String> originTypes(List<LedgerEntry> rows) {
        Set<Long> ids = new LinkedHashSet<>();
        for (LedgerEntry row : rows) {
            if (BILL_REVERSE.equals(row.getEntryType()) && row.getReverseOf() != null) {
                ids.add(row.getReverseOf());
            }
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> types = new HashMap<>(ids.size());
        for (LedgerEntry origin : ledgerEntryMapper.selectBatchIds(ids)) {
            types.put(origin.getId(), origin.getEntryType());
        }
        return types;
    }

    private LocalDate earlier(LocalDate left, LocalDate right) {
        if (right == null) {
            return left;
        }
        return left == null || right.isBefore(left) ? right : left;
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /** 可变槽位：摊派过程中只改 amount */
    private static final class Slot {
        private final LocalDate bizDate;
        private final LocalDate dueDate;
        private BigDecimal amount;

        private Slot(LocalDate bizDate, LocalDate dueDate, BigDecimal amount) {
            this.bizDate = bizDate;
            this.dueDate = dueDate;
            this.amount = amount;
        }
    }
}
