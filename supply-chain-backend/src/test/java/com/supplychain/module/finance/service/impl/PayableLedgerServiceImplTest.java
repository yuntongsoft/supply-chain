package com.supplychain.module.finance.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.finance.dto.LedgerEntryDTO;
import com.supplychain.module.finance.dto.PayableAgingDTO;
import com.supplychain.module.finance.dto.SupplierPayableDTO;
import com.supplychain.module.finance.entity.LedgerEntry;
import com.supplychain.module.finance.mapper.LedgerEntryMapper;
import com.supplychain.module.finance.support.PayableAgingSupport;
import com.supplychain.module.finance.vo.LedgerEntryQueryVO;
import com.supplychain.module.finance.vo.PayableQueryVO;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 应付台账读取单元测试：账龄桶与投影合计按同一批供应商一次算完，顶部卡片与列表必须同源；
 * 流水列表按业务日期倒序，关键字同时命中来源单号与供应商名
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@ExtendWith(MockitoExtension.class)
class PayableLedgerServiceImplTest {

    private static final Long NEAR = 30L;
    private static final Long FAR = 31L;
    private static final Long OVERPAID = 32L;

    @Mock
    private LedgerEntryMapper ledgerEntryMapper;
    @Mock
    private SupplierMapper supplierMapper;
    @Mock
    private PayableAgingSupport payableAgingSupport;
    @InjectMocks
    private PayableLedgerServiceImpl service;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, LedgerEntry.class));
    }

    @Test
    void pagePayableShouldMergeAgingIntoSqlProjections() {
        givenPayableRows();
        when(supplierMapper.selectBatchIds(any(Set.class))).thenReturn(List.of(supplier(NEAR, 30), supplier(FAR, null)));

        PageResult<SupplierPayableDTO> result = service.pagePayable(param(1, 2), new PayableQueryVO());

        assertEquals(3L, result.getTotal());
        assertEquals(2, result.getRecords().size());
        SupplierPayableDTO near = result.getRecords().get(0);
        assertEquals(NEAR, near.getSupplierId());
        assertEquals(0, new BigDecimal("2000.00").compareTo(near.getUnpaidAmount()));
        assertEquals(0, new BigDecimal("500.00").compareTo(near.getNotDueAmount()));
        assertEquals(0, new BigDecimal("1500.00").compareTo(near.getOverdue30Amount()));
        assertEquals(0, new BigDecimal("1500.00").compareTo(near.getOverdueAmount()));
        assertEquals(0, near.getOverpaidAmount().signum());
        assertEquals(LocalDate.of(2026, 11, 30), near.getEarliestDueDate());
        assertEquals(30, near.getPaymentTermDays().intValue());

        SupplierPayableDTO far = result.getRecords().get(1);
        assertEquals(0, new BigDecimal("500.00").compareTo(far.getNotDueAmount()));
        assertNull(far.getPaymentTermDays());
    }

    /**
     * 供应商改过名以后，列表说的是现在的名字，搜索框按新名也能找到它；
     * 台账行上的快照名只留给流水列表，那里每行本来就该写成入账当天叫什么
     */
    @Test
    void pagePayableAnswersWithTheCurrentSupplierNameNotTheLedgerSnapshot() {
        SupplierPayableDTO renamed = row(NEAR, "1000.00", "0.00", "0.00");
        renamed.setSupplierName("旧名甲");
        when(ledgerEntryMapper.selectSupplierPayable(eq(null), anyBoolean())).thenReturn(List.of(renamed));
        when(payableAgingSupport.allocate(any(), any())).thenReturn(Map.of());
        Supplier current = supplier(NEAR, 30);
        current.setSupplierName("新名甲");
        when(supplierMapper.selectBatchIds(any(Set.class))).thenReturn(List.of(current));

        PayableQueryVO byNewName = new PayableQueryVO();
        byNewName.setKeyword("新名");
        PageResult<SupplierPayableDTO> found = service.pagePayable(param(1, 10), byNewName);

        assertEquals(1L, found.getTotal());
        assertEquals("新名甲", found.getRecords().get(0).getSupplierName());

        PayableQueryVO byOldName = new PayableQueryVO();
        byOldName.setKeyword("旧名");

        assertEquals(0L, service.pagePayable(param(1, 10), byOldName).getTotal());
    }

    /**
     * 没有账龄结果也要给出零值桶，否则前端合计会算出 NaN
     */    @Test
    void pagePayableShouldKeepZeroBucketsWhenAgingMissing() {
        when(ledgerEntryMapper.selectSupplierPayable(eq(NEAR), anyBoolean()))
                .thenReturn(List.of(row(NEAR, "1000.00", "1000.00", "0.00")));
        when(payableAgingSupport.allocate(any(), any())).thenReturn(Map.of());

        PageResult<SupplierPayableDTO> result = service.pagePayable(param(1, 10), query(NEAR));

        SupplierPayableDTO row = result.getRecords().get(0);
        assertEquals(0, row.getNotDueAmount().signum());
        assertEquals(0, row.getOverdueAmount().signum());
        assertEquals(0, new BigDecimal("1000.00").compareTo(row.getUnpaidAmount()));
    }

    @Test
    void pagePayableShouldSkipAgingWhenNoSupplierMatches() {
        when(ledgerEntryMapper.selectSupplierPayable(any(), anyBoolean())).thenReturn(List.of());

        PageResult<SupplierPayableDTO> result = service.pagePayable(param(1, 10), new PayableQueryVO());

        assertEquals(0L, result.getTotal());
        assertTrue(result.getRecords().isEmpty());
        verifyNoInteractions(payableAgingSupport, supplierMapper);
    }

    @Test
    void summarizeAgingShouldFoldTheSameRowsAsList() {
        givenPayableRows();
        when(supplierMapper.selectBatchIds(any(Set.class))).thenReturn(List.of(supplier(NEAR, 30), supplier(FAR, null)));

        PayableAgingDTO aging = service.summarizeAging(new PayableQueryVO());

        assertEquals(2, aging.getSupplierCount().intValue());
        assertEquals(0, new BigDecimal("2200.00").compareTo(aging.getUnpaidAmount()));
        assertEquals(0, new BigDecimal("1000.00").compareTo(aging.getNotDueAmount()));
        assertEquals(0, new BigDecimal("1500.00").compareTo(aging.getOverdue30Amount()));
        assertEquals(0, new BigDecimal("1500.00").compareTo(aging.getOverdueAmount()));
        assertEquals(0, new BigDecimal("300.00").compareTo(aging.getOverpaidAmount()));
        assertEquals(LocalDate.of(2026, 11, 30), aging.getEarliestDueDate());
        // 恒等式：五个桶之和 − 超付 = 未付，与列表的未付列同源
        assertEquals(0, aging.getNotDueAmount().add(aging.getOverdueAmount())
                .subtract(aging.getOverpaidAmount())
                .compareTo(aging.getUnpaidAmount()));
    }

    /**
     * 逾期卡说的是「最早逾期未清到期日」：只有真的有逾期余额的供应商才把到期日折进来，
     * 否则一家全是未到期货的供应商会让逾期卡片显示一个还没到的日期
     */
    @Test
    void summarizeAgingShouldNotFoldNotDueSupplierIntoEarliestOverdueDate() {
        when(ledgerEntryMapper.selectSupplierPayable(eq(null), anyBoolean()))
                .thenReturn(List.of(row(NEAR, "500.00", "0.00", "0.00")));
        when(payableAgingSupport.allocate(any(), any())).thenReturn(Map.of(
                NEAR, aging("500.00", "500.00", "0.00", "0.00", "0.00", "0.00", "0.00",
                        LocalDate.of(2027, 1, 10))));

        PayableAgingDTO aging = service.summarizeAging(new PayableQueryVO());

        assertEquals(0, aging.getOverdueAmount().signum());
        assertEquals(1, aging.getSupplierCount().intValue());
        assertNull(aging.getEarliestDueDate());
    }

    @Test
    void pageEntryShouldFilterByPartyAndPeriodAndOrderByBizDate() {
        LedgerEntry entry = ledgerEntry(1L, StatusEnum.LedgerEntryType.PURCHASE_RECEIVING, "1000.00");
        Page<LedgerEntry> page = new Page<>(1, 10);
        page.setRecords(List.of(entry));
        page.setTotal(37L);
        when(ledgerEntryMapper.selectPage(any(), any())).thenReturn(page);

        LedgerEntryQueryVO query = new LedgerEntryQueryVO();
        query.setSupplierId(NEAR);
        query.setEntryType(StatusEnum.LedgerEntryType.PURCHASE_RECEIVING.getValue());
        query.setOrderId(900L);
        query.setStartDate(LocalDate.of(2026, 12, 1));
        query.setEndDate(LocalDate.of(2026, 12, 31));
        query.setKeyword("PO2026");
        PageResult<LedgerEntryDTO> result = service.pageEntry(param(1, 10), query);

        assertEquals(37L, result.getTotal());
        LedgerEntryDTO dto = result.getRecords().get(0);
        assertEquals(1L, dto.getId().longValue());
        assertEquals(NEAR, dto.getSupplierId());
        assertEquals("供应商甲", dto.getSupplierName());
        assertEquals(StatusEnum.LedgerEntryType.PURCHASE_RECEIVING.getValue(), dto.getEntryType());
        assertEquals("PO2026120001", dto.getSourceNo());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<LedgerEntry>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(ledgerEntryMapper).selectPage(any(), captor.capture());
        LambdaQueryWrapper<LedgerEntry> wrapper = captor.getValue();
        String sql = wrapper.getSqlSegment();
        for (String column : List.of("party_id", "party_type", "entry_type", "order_id", "biz_date",
                "source_no", "party_name", "remark")) {
            assertTrue(sql.contains(column), "流水筛选缺少 " + column + ": " + sql);
        }
        assertTrue(sql.contains("DESC"), "流水没按业务日期倒序: " + sql);
        assertTrue(wrapper.getParamNameValuePairs().containsValue("%PO2026%"),
                "关键字没进模糊条件: " + wrapper.getParamNameValuePairs());
    }

    private void givenPayableRows() {
        when(ledgerEntryMapper.selectSupplierPayable(eq(null), anyBoolean())).thenReturn(List.of(
                row(NEAR, "6000.00", "5000.00", "4000.00"),
                row(FAR, "500.00", "0.00", "0.00"),
                row(OVERPAID, "100.00", "100.00", "400.00")));
        when(payableAgingSupport.allocate(any(), any())).thenReturn(Map.of(
                NEAR, aging("2000.00", "500.00", "1500.00", "0.00", "0.00", "0.00", "0.00",
                        LocalDate.of(2026, 11, 30)),
                FAR, aging("500.00", "500.00", "0.00", "0.00", "0.00", "0.00", "0.00", null),
                OVERPAID, aging("-300.00", "0.00", "0.00", "0.00", "0.00", "0.00", "300.00", null)));
    }

    private PayableQueryVO query(Long supplierId) {
        PayableQueryVO query = new PayableQueryVO();
        query.setSupplierId(supplierId);
        return query;
    }

    private PageParam param(int pageNum, int pageSize) {
        PageParam param = new PageParam();
        param.setPageNum(pageNum);
        param.setPageSize(pageSize);
        return param;
    }

    private Supplier supplier(Long id, Integer paymentTermDays) {
        Supplier supplier = new Supplier();
        supplier.setId(id);
        supplier.setSupplierName("供应商" + id);
        supplier.setPaymentTermDays(paymentTermDays);
        return supplier;
    }

    private SupplierPayableDTO row(Long supplierId, String payable, String invoiced, String paid) {
        SupplierPayableDTO dto = new SupplierPayableDTO();
        dto.setSupplierId(supplierId);
        dto.setSupplierName("供应商" + supplierId);
        dto.setCommitAmount(new BigDecimal("8000.00"));
        dto.setPayableAmount(new BigDecimal(payable));
        dto.setInvoicedAmount(new BigDecimal(invoiced));
        dto.setPaidAmount(new BigDecimal(paid));
        dto.setUninvoicedAmount(new BigDecimal(payable).subtract(new BigDecimal(invoiced)));
        dto.setUnpaidAmount(new BigDecimal(payable).subtract(new BigDecimal(paid)));
        return dto;
    }

    private PayableAgingSupport.Aging aging(String unpaid, String notDue, String overdue30, String overdue60,
                                           String overdue90, String overdue90Plus, String overpaid,
                                           LocalDate earliestDueDate) {
        return new PayableAgingSupport.Aging(new BigDecimal(unpaid), new BigDecimal(notDue),
                new BigDecimal(overdue30), new BigDecimal(overdue60), new BigDecimal(overdue90),
                new BigDecimal(overdue90Plus), new BigDecimal(overpaid), earliestDueDate,
                earliestDueDate == null ? null : earliestDueDate.minusDays(5));
    }

    private LedgerEntry ledgerEntry(Long id, StatusEnum.LedgerEntryType type, String amount) {
        LedgerEntry entry = new LedgerEntry();
        entry.setId(id);
        entry.setPartyId(NEAR);
        entry.setPartyName("供应商甲");
        entry.setEntryType(type.getValue());
        entry.setAmount(new BigDecimal(amount));
        entry.setBizDate(LocalDate.of(2026, 12, 8));
        entry.setDueDate(LocalDate.of(2027, 1, 7));
        entry.setOrderId(900L);
        entry.setOrderItemId(9001L);
        entry.setProductId(21L);
        entry.setSourceType("receiving_item");
        entry.setSourceId(7101L);
        entry.setSourceNo("PO2026120001");
        entry.setOperatorName("总部管理员");
        entry.setRemark("收货入账");
        return entry;
    }
}
