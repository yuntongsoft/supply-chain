package com.supplychain.module.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.module.finance.dto.LedgerEntryDTO;
import com.supplychain.module.finance.dto.PayableAgingDTO;
import com.supplychain.module.finance.dto.SupplierPayableDTO;
import com.supplychain.module.finance.entity.LedgerEntry;
import com.supplychain.module.finance.mapper.LedgerEntryMapper;
import com.supplychain.module.finance.service.PayableLedgerService;
import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.finance.support.PayableAgingSupport;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.finance.vo.LedgerEntryQueryVO;
import com.supplychain.module.finance.vo.PayableQueryVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 应付台账 Service 实现
 * 投影合计交给 SQL 分桶，账龄交给付款先进先出摊派，两者都只读 ledger_entry，
 * 不回查采购单的快照金额，避免「台账说欠 1 万、采购单说欠 9 千8」
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayableLedgerServiceImpl implements PayableLedgerService {

    private final LedgerEntryMapper ledgerEntryMapper;
    private final SupplierMapper supplierMapper;
    private final PayableAgingSupport payableAgingSupport;

    @Override
    public PageResult<SupplierPayableDTO> pagePayable(PageParam param, PayableQueryVO query) {
        List<SupplierPayableDTO> all = listPayable(query);
        int from = Math.max(param.getPageNum() - 1, 0) * param.getPageSize();
        if (from >= all.size()) {
            return PageResult.of(Collections.emptyList(), all.size(), param.getPageNum(), param.getPageSize());
        }
        int to = Math.min(from + param.getPageSize(), all.size());
        return PageResult.of(new ArrayList<>(all.subList(from, to)), all.size(),
                param.getPageNum(), param.getPageSize());
    }

    @Override
    public PayableAgingDTO summarizeAging(PayableQueryVO query) {
        List<SupplierPayableDTO> rows = listPayable(query);
        BigDecimal notDue = BigDecimal.ZERO;
        BigDecimal overdue30 = BigDecimal.ZERO;
        BigDecimal overdue60 = BigDecimal.ZERO;
        BigDecimal overdue90 = BigDecimal.ZERO;
        BigDecimal overdue90Plus = BigDecimal.ZERO;
        BigDecimal overpaid = BigDecimal.ZERO;
        BigDecimal unpaid = BigDecimal.ZERO;
        LocalDate earliestDue = null;
        int openSuppliers = 0;
        for (SupplierPayableDTO row : rows) {
            notDue = notDue.add(nvl(row.getNotDueAmount()));
            overdue30 = overdue30.add(nvl(row.getOverdue30Amount()));
            overdue60 = overdue60.add(nvl(row.getOverdue60Amount()));
            overdue90 = overdue90.add(nvl(row.getOverdue90Amount()));
            overdue90Plus = overdue90Plus.add(nvl(row.getOverdue90PlusAmount()));
            overpaid = overpaid.add(nvl(row.getOverpaidAmount()));
            unpaid = unpaid.add(nvl(row.getUnpaidAmount()));
            if (nvl(row.getUnpaidAmount()).compareTo(LedgerSupport.OPEN_UNIT) > 0) {
                openSuppliers++;
            }
            // 卡片说的是「逾期」，只把真有逾期余额的供应商的到期日折进来；
            // 否则一家全是未到期货的供应商会让逾期卡显示一个还没到的日期
            if (nvl(row.getOverdueAmount()).compareTo(BigDecimal.ZERO) > 0) {
                earliestDue = earlier(earliestDue, row.getEarliestDueDate());
            }
        }

        PayableAgingDTO dto = new PayableAgingDTO();
        dto.setSupplierCount(openSuppliers);
        dto.setUnpaidAmount(DecimalScale.amount(unpaid));
        dto.setNotDueAmount(DecimalScale.amount(notDue));
        dto.setOverdue30Amount(DecimalScale.amount(overdue30));
        dto.setOverdue60Amount(DecimalScale.amount(overdue60));
        dto.setOverdue90Amount(DecimalScale.amount(overdue90));
        dto.setOverdue90PlusAmount(DecimalScale.amount(overdue90Plus));
        dto.setOverdueAmount(DecimalScale.amount(overdue30.add(overdue60).add(overdue90).add(overdue90Plus)));
        dto.setOverpaidAmount(DecimalScale.amount(overpaid));
        dto.setEarliestDueDate(earliestDue);
        return dto;
    }

    @Override
    public PageResult<LedgerEntryDTO> pageEntry(PageParam param, LedgerEntryQueryVO query) {
        LedgerEntryQueryVO safe = query == null ? new LedgerEntryQueryVO() : query;
        Page<LedgerEntry> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<LedgerEntry> wrapper = new LambdaQueryWrapper<LedgerEntry>()
                .eq(LedgerEntry::getPartyType, LedgerSupport.PARTY_SUPPLIER)
                .eq(safe.getSupplierId() != null, LedgerEntry::getPartyId, safe.getSupplierId())
                .eq(hasText(safe.getEntryType()), LedgerEntry::getEntryType, safe.getEntryType())
                .eq(safe.getOrderId() != null, LedgerEntry::getOrderId, safe.getOrderId())
                .ge(safe.getStartDate() != null, LedgerEntry::getBizDate, safe.getStartDate())
                .le(safe.getEndDate() != null, LedgerEntry::getBizDate, safe.getEndDate())
                .orderByDesc(LedgerEntry::getBizDate)
                .orderByDesc(LedgerEntry::getId);
        if (hasText(safe.getKeyword())) {
            String keyword = safe.getKeyword().trim();
            // 备注里写着「作废冲销」这类来单号看不出的信息，搜索框说明了要搜备注就得真的带上它
            wrapper.and(q -> q.like(LedgerEntry::getSourceNo, keyword)
                    .or().like(LedgerEntry::getPartyName, keyword)
                    .or().like(LedgerEntry::getRemark, keyword));
        }

        Page<LedgerEntry> result = ledgerEntryMapper.selectPage(page, wrapper);
        List<LedgerEntryDTO> records = result.getRecords().stream()
                .map(PayableLedgerServiceImpl::toDTO)
                .collect(Collectors.toList());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 供应商维度的投影合计 + 账龄：合计一次 SQL 分桶，账龄按同一批供应商一次摊派，
     * 保证列表与顶部卡片不会出现两套数
     */
    private List<SupplierPayableDTO> listPayable(PayableQueryVO query) {
        PayableQueryVO safe = query == null ? new PayableQueryVO() : query;
        String keyword = hasText(safe.getKeyword()) ? safe.getKeyword().trim().toLowerCase() : null;
        List<SupplierPayableDTO> rows = new ArrayList<>(ledgerEntryMapper.selectSupplierPayable(
                safe.getSupplierId(), Boolean.TRUE.equals(safe.getOnlyUnpaid())));
        if (rows.isEmpty()) {
            return rows;
        }

        Set<Long> supplierIds = new LinkedHashSet<>();
        for (SupplierPayableDTO row : rows) {
            if (row.getSupplierId() != null) {
                supplierIds.add(row.getSupplierId());
            }
        }
        Map<Long, PayableAgingSupport.Aging> agingMap =
                payableAgingSupport.allocate(supplierIds, LocalDate.now());
        Map<Long, Supplier> suppliers = loadSuppliers(supplierIds);
        for (SupplierPayableDTO row : rows) {
            normalize(row);
            PayableAgingSupport.Aging aging = agingMap.get(row.getSupplierId());
            if (aging != null) {
                row.setNotDueAmount(aging.notDue());
                row.setOverdue30Amount(aging.overdue30());
                row.setOverdue60Amount(aging.overdue60());
                row.setOverdue90Amount(aging.overdue90());
                row.setOverdue90PlusAmount(aging.overdue90Plus());
                row.setOverdueAmount(aging.overdueTotal());
                row.setOverpaidAmount(aging.overpaid());
                row.setEarliestDueDate(aging.earliestDueDate());
                row.setEarliestBizDate(aging.earliestBizDate());
            }
            Supplier supplier = suppliers.get(row.getSupplierId());
            if (supplier != null) {
                row.setPaymentTermDays(supplier.getPaymentTermDays());
                // 台账行上的名字是入账那一刻的快照，供应商改名后列表要说现在的名字，
                // 否则搜索框按新名搜不到，点进下钻页又换成另一个称呼；已删除的供应商没有现值可取，保留快照
                if (hasText(supplier.getSupplierName())) {
                    row.setSupplierName(supplier.getSupplierName());
                }
            }
        }
        if (keyword != null) {
            rows.removeIf(row -> row.getSupplierName() == null
                    || !row.getSupplierName().toLowerCase().contains(keyword));
        }
        return rows;
    }

    private void normalize(SupplierPayableDTO row) {
        row.setCommitAmount(nvl(row.getCommitAmount()));
        row.setPayableAmount(nvl(row.getPayableAmount()));
        row.setInvoicedAmount(nvl(row.getInvoicedAmount()));
        row.setPaidAmount(nvl(row.getPaidAmount()));
        row.setUnpaidAmount(nvl(row.getUnpaidAmount()));
        row.setUninvoicedAmount(nvl(row.getUninvoicedAmount()));
        row.setNotDueAmount(BigDecimal.ZERO);
        row.setOverdue30Amount(BigDecimal.ZERO);
        row.setOverdue60Amount(BigDecimal.ZERO);
        row.setOverdue90Amount(BigDecimal.ZERO);
        row.setOverdue90PlusAmount(BigDecimal.ZERO);
        row.setOverdueAmount(BigDecimal.ZERO);
        row.setOverpaidAmount(BigDecimal.ZERO);
    }

    private Map<Long, Supplier> loadSuppliers(Set<Long> supplierIds) {
        if (supplierIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, Supplier> suppliers = new HashMap<>(supplierIds.size());
        for (Supplier supplier : supplierMapper.selectBatchIds(supplierIds)) {
            suppliers.put(supplier.getId(), supplier);
        }
        return suppliers;
    }

    private static LedgerEntryDTO toDTO(LedgerEntry source) {
        LedgerEntryDTO dto = new LedgerEntryDTO();
        dto.setId(source.getId());
        dto.setSupplierId(source.getPartyId());
        dto.setSupplierName(source.getPartyName());
        dto.setEntryType(source.getEntryType());
        dto.setAmount(source.getAmount());
        dto.setBizDate(source.getBizDate());
        dto.setPeriodKey(source.getPeriodKey());
        dto.setDueDate(source.getDueDate());
        dto.setOrderId(source.getOrderId());
        dto.setOrderItemId(source.getOrderItemId());
        dto.setProductId(source.getProductId());
        dto.setSourceType(source.getSourceType());
        dto.setSourceId(source.getSourceId());
        dto.setSourceNo(source.getSourceNo());
        dto.setReverseOf(source.getReverseOf());
        dto.setEventTime(source.getEventTime());
        dto.setOperatorName(source.getOperatorName());
        dto.setRemark(source.getRemark());
        return dto;
    }

    private LocalDate earlier(LocalDate left, LocalDate right) {
        if (right == null) {
            return left;
        }
        return left == null || right.isBefore(left) ? right : left;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
