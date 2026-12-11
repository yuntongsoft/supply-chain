package com.supplychain.module.finance.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.finance.entity.LedgerEntry;
import com.supplychain.module.finance.mapper.LedgerEntryMapper;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 应付账龄摊派单元测试：付款按业务日期先进先出吃掉最早的未清收货行，
 * 结算单作废反向行要按被冲销的原行类型归位，超付单独出列以保住「桶之和 − 超付 = 未付」
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@ExtendWith(MockitoExtension.class)
class PayableAgingSupportTest {

    private static final Long SUPPLIER_ID = 30L;
    private static final LocalDate AS_OF = LocalDate.of(2026, 12, 10);

    @Mock
    private LedgerEntryMapper ledgerEntryMapper;
    @InjectMocks
    private PayableAgingSupport payableAgingSupport;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, LedgerEntry.class));
    }

    @Test
    void allocateShouldBeEmptyWithoutSuppliers() {
        Map<Long, PayableAgingSupport.Aging> result = payableAgingSupport.allocate(List.of(), AS_OF);

        assertTrue(result.isEmpty());
        verifyNoInteractions(ledgerEntryMapper);
    }

    @Test
    void paymentShouldConsumeEarliestDueSlotFirst() {
        when(ledgerEntryMapper.selectList(any())).thenReturn(List.of(
                receiving(1L, "1000.00", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)),
                receiving(2L, "500.00", LocalDate.of(2026, 11, 10), LocalDate.of(2026, 12, 20)),
                entry(3L, StatusEnum.LedgerEntryType.PAYMENT, "600.00", LocalDate.of(2026, 11, 5))));

        PayableAgingSupport.Aging aging = payableAgingSupport.allocate(List.of(SUPPLIER_ID), AS_OF).get(SUPPLIER_ID);

        assertEquals(0, new BigDecimal("400.00").compareTo(aging.overdue30()));
        assertEquals(0, new BigDecimal("500.00").compareTo(aging.notDue()));
        assertEquals(0, aging.overdue60().signum());
        assertEquals(0, aging.overpaid().signum());
        assertEquals(0, new BigDecimal("900.00").compareTo(aging.unpaid()));
        assertEquals(LocalDate.of(2026, 11, 30), aging.earliestDueDate());
        assertEquals(LocalDate.of(2026, 11, 1), aging.earliestBizDate());
        assertEquals(0, aging.notDue().add(aging.overdueTotal()).subtract(aging.overpaid())
                .compareTo(aging.unpaid()));
    }

    /**
     * 五个桶都要真的被喂到样本，否则「桶之和 − 超付 = 未付」只在两个桶上成立，
     * 卡片与列表对不上时无法从单元测试排除分桶错位
     */
    @Test
    void openSlotsShouldSpreadAcrossEveryBucket() {
        when(ledgerEntryMapper.selectList(any())).thenReturn(List.of(
                receiving(1L, "1000.00", LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 30)),
                receiving(2L, "800.00", LocalDate.of(2026, 10, 20), LocalDate.of(2026, 11, 1)),
                receiving(3L, "600.00", LocalDate.of(2026, 9, 20), LocalDate.of(2026, 10, 5)),
                receiving(4L, "400.00", LocalDate.of(2026, 8, 1), LocalDate.of(2026, 9, 1)),
                receiving(5L, "500.00", LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 15)),
                entry(6L, StatusEnum.LedgerEntryType.PAYMENT, "200.00", LocalDate.of(2026, 12, 5))));

        PayableAgingSupport.Aging aging = payableAgingSupport.allocate(List.of(SUPPLIER_ID), AS_OF).get(SUPPLIER_ID);

        assertEquals(0, new BigDecimal("500.00").compareTo(aging.notDue()));
        assertEquals(0, new BigDecimal("1000.00").compareTo(aging.overdue30()));
        assertEquals(0, new BigDecimal("800.00").compareTo(aging.overdue60()));
        assertEquals(0, new BigDecimal("600.00").compareTo(aging.overdue90()));
        // 200 的付款按到期日先进先出，只吃掉最早那笔的零头
        assertEquals(0, new BigDecimal("200.00").compareTo(aging.overdue90Plus()));
        assertEquals(0, new BigDecimal("2600.00").compareTo(aging.overdueTotal()));
        assertEquals(0, aging.notDue().add(aging.overdueTotal()).subtract(aging.overpaid())
                .compareTo(aging.unpaid()));
        assertEquals(0, new BigDecimal("3100.00").compareTo(aging.unpaid()));
        assertEquals(LocalDate.of(2026, 9, 1), aging.earliestDueDate());
        assertEquals(LocalDate.of(2026, 8, 1), aging.earliestBizDate());
    }

    /**
     * 桶边界含右侧：逾期 30/60/90 天留在较低桶，第 31/61/91 天才跳档，
     * 页面按「61-90 / 91 以上」并列展示，改了比较符就会让相邻两列同时错位
     */
    @Test
    void bucketBoundaryKeepsTheRightEdgeInLowerBucket() {
        when(ledgerEntryMapper.selectList(any())).thenReturn(List.of(
                receiving(1L, "10.00", LocalDate.of(2026, 10, 11), LocalDate.of(2026, 11, 10)),
                receiving(2L, "20.00", LocalDate.of(2026, 10, 10), LocalDate.of(2026, 11, 9)),
                receiving(3L, "30.00", LocalDate.of(2026, 9, 12), LocalDate.of(2026, 10, 11)),
                receiving(4L, "40.00", LocalDate.of(2026, 9, 11), LocalDate.of(2026, 10, 10)),
                receiving(5L, "50.00", LocalDate.of(2026, 8, 12), LocalDate.of(2026, 9, 11)),
                receiving(6L, "60.00", LocalDate.of(2026, 8, 11), LocalDate.of(2026, 9, 10))));

        PayableAgingSupport.Aging aging = payableAgingSupport.allocate(List.of(SUPPLIER_ID), AS_OF).get(SUPPLIER_ID);

        assertEquals(0, new BigDecimal("10.00").compareTo(aging.overdue30()));
        assertEquals(0, new BigDecimal("50.00").compareTo(aging.overdue60()));
        assertEquals(0, new BigDecimal("90.00").compareTo(aging.overdue90()));
        assertEquals(0, new BigDecimal("60.00").compareTo(aging.overdue90Plus()));
        assertEquals(0, aging.notDue().signum());
        assertEquals(0, new BigDecimal("210.00").compareTo(aging.unpaid()));
    }

    @Test
    void creditsBeyondOpenSlotsShouldSurfaceAsOverpaid() {
        when(ledgerEntryMapper.selectList(any())).thenReturn(List.of(
                receiving(1L, "500.00", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 5)),
                entry(2L, StatusEnum.LedgerEntryType.PAYMENT, "800.00", LocalDate.of(2026, 11, 20))));

        PayableAgingSupport.Aging aging = payableAgingSupport.allocate(List.of(SUPPLIER_ID), AS_OF).get(SUPPLIER_ID);

        assertEquals(0, new BigDecimal("300.00").compareTo(aging.overpaid()));
        assertEquals(0, aging.overdue30().signum());
        assertNull(aging.earliestDueDate());
        // 超付时未付为负，等式仍要成立，否则账龄卡与列表的未付合计会各说一套
        assertEquals(0, new BigDecimal("-300.00").compareTo(aging.unpaid()));
    }

    @Test
    void returnAndAllowanceAndReceivingReverseShouldReduceOpenSlot() {
        when(ledgerEntryMapper.selectList(any())).thenReturn(List.of(
                receiving(1L, "1000.00", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 20)),
                entry(2L, StatusEnum.LedgerEntryType.PURCHASE_RETURN, "-300.00", LocalDate.of(2026, 11, 12)),
                entry(3L, StatusEnum.LedgerEntryType.ALLOWANCE, "-100.00", LocalDate.of(2026, 11, 15)),
                entry(4L, StatusEnum.LedgerEntryType.PURCHASE_RECEIVING_REVERSE, "-200.00",
                        LocalDate.of(2026, 11, 18))));

        PayableAgingSupport.Aging aging = payableAgingSupport.allocate(List.of(SUPPLIER_ID), AS_OF).get(SUPPLIER_ID);

        assertEquals(0, new BigDecimal("400.00").compareTo(aging.notDue()));
        assertEquals(0, new BigDecimal("400.00").compareTo(aging.unpaid()));
        assertEquals(0, aging.overpaid().signum());
    }

    /**
     * 分录 10 同时是发票与付款的反向行，只有冲付款的那条才把额度退回未付
     */
    @Test
    void billReverseOfPaymentShouldReopenSlot() {
        LedgerEntry invoiceOrPayment = entry(20L, StatusEnum.LedgerEntryType.PAYMENT, "1000.00",
                LocalDate.of(2026, 10, 5));
        when(ledgerEntryMapper.selectList(any())).thenReturn(List.of(
                receiving(1L, "1000.00", LocalDate.of(2026, 9, 25), LocalDate.of(2026, 10, 1)),
                entry(2L, StatusEnum.LedgerEntryType.PAYMENT, "1000.00", LocalDate.of(2026, 10, 5)),
                entry(3L, StatusEnum.LedgerEntryType.BILL_REVERSE, "-1000.00", LocalDate.of(2026, 12, 1), 20L)));
        when(ledgerEntryMapper.selectBatchIds(anyCollection())).thenReturn(List.of(invoiceOrPayment));

        PayableAgingSupport.Aging aging = payableAgingSupport.allocate(List.of(SUPPLIER_ID), AS_OF).get(SUPPLIER_ID);

        assertEquals(0, new BigDecimal("1000.00").compareTo(aging.overdue30()));
        assertEquals(0, new BigDecimal("1000.00").compareTo(aging.unpaid()));
        assertEquals(0, aging.overpaid().signum());
        // 原收货行已被付款吃满，回到未付的是作废行本身，它没有到期日，按业务日期归桶
        assertEquals(LocalDate.of(2026, 12, 1), aging.earliestDueDate());
    }

    @Test
    void billReverseOfInvoiceShouldNotTouchUnpaid() {
        when(ledgerEntryMapper.selectList(any())).thenReturn(List.of(
                receiving(1L, "1000.00", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)),
                entry(3L, StatusEnum.LedgerEntryType.BILL_REVERSE, "-1000.00", LocalDate.of(2026, 12, 1), 20L)));
        when(ledgerEntryMapper.selectBatchIds(anyCollection())).thenReturn(List.of(
                entry(20L, StatusEnum.LedgerEntryType.INVOICE, "1000.00", LocalDate.of(2026, 11, 20))));

        PayableAgingSupport.Aging aging = payableAgingSupport.allocate(List.of(SUPPLIER_ID), AS_OF).get(SUPPLIER_ID);

        assertEquals(0, new BigDecimal("1000.00").compareTo(aging.overdue30()));
        assertEquals(0, new BigDecimal("1000.00").compareTo(aging.unpaid()));
        assertEquals(0, aging.overpaid().signum());
    }

    @Test
    void allocateShouldGroupBySupplier() {
        LedgerEntry other = receiving(9L, "2000.00", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 20));
        other.setPartyId(31L);
        when(ledgerEntryMapper.selectList(any())).thenReturn(List.of(
                receiving(1L, "1000.00", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)), other));

        Map<Long, PayableAgingSupport.Aging> result =
                payableAgingSupport.allocate(List.of(SUPPLIER_ID, 31L), AS_OF);

        assertEquals(2, result.size());
        assertEquals(0, new BigDecimal("1000.00").compareTo(result.get(SUPPLIER_ID).unpaid()));
        assertEquals(0, new BigDecimal("2000.00").compareTo(result.get(31L).overdue30()));
    }

    /**
     * party_id 与门店/物流方的主键共用一段数值空间：取数必须带 party_type 谓词，
     * 少了它别人的分录会被摊进这家供应商的账龄，账龄卡与台账列表必然对不上
     */
    @Test
    void allocateMustScopeQueryToSupplierPartyType() {
        when(ledgerEntryMapper.selectList(any())).thenReturn(List.of());

        payableAgingSupport.allocate(List.of(SUPPLIER_ID), AS_OF);

        ArgumentCaptor<LambdaQueryWrapper<LedgerEntry>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(ledgerEntryMapper).selectList(captor.capture());
        LambdaQueryWrapper<LedgerEntry> wrapper = captor.getValue();
        assertTrue(wrapper.getSqlSegment().contains("party_type"), "账龄取数未按往来方类型收敛");
        assertTrue(wrapper.getParamNameValuePairs().containsValue(LedgerSupport.PARTY_SUPPLIER),
                "party_type 的条件值不是 supplier: " + wrapper.getParamNameValuePairs());
    }

    private LedgerEntry receiving(Long id, String amount, LocalDate bizDate, LocalDate dueDate) {
        LedgerEntry entry = entry(id, StatusEnum.LedgerEntryType.PURCHASE_RECEIVING, amount, bizDate);
        entry.setDueDate(dueDate);
        return entry;
    }

    private LedgerEntry entry(Long id, StatusEnum.LedgerEntryType type, String amount, LocalDate bizDate) {
        return entry(id, type, amount, bizDate, null);
    }

    private LedgerEntry entry(Long id, StatusEnum.LedgerEntryType type, String amount, LocalDate bizDate,
                              Long reverseOf) {
        LedgerEntry entry = new LedgerEntry();
        entry.setId(id);
        entry.setPartyId(SUPPLIER_ID);
        entry.setPartyType("supplier");
        entry.setEntryType(type.getValue());
        entry.setAmount(new BigDecimal(amount));
        entry.setBizDate(bizDate);
        entry.setReverseOf(reverseOf);
        return entry;
    }
}
