package com.supplychain.module.finance.service.impl;

import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.finance.dto.PayableStatementDTO;
import com.supplychain.module.finance.dto.StatementOrderLineDTO;
import com.supplychain.module.finance.dto.SupplierPayableDTO;
import com.supplychain.module.finance.mapper.LedgerEntryMapper;
import com.supplychain.module.finance.vo.PayableStatementQueryVO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 供应商对账单单元测试：表头与明细必须同源，各行四投影之和等于表头；
 * 开票超出与超付只在差额里暴露，期间缺省按当月，未挂采购单的结算行不能掉出对账单
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@ExtendWith(MockitoExtension.class)
class PayableStatementServiceImplTest {

    private static final Long SUPPLIER_ID = 30L;
    private static final LocalDate START = LocalDate.of(2026, 12, 1);
    private static final LocalDate END = LocalDate.of(2026, 12, 31);
    private static final LocalDate OPENING_END = START.minusDays(1);

    @Mock
    private LedgerEntryMapper ledgerEntryMapper;
    @Mock
    private SupplierMapper supplierMapper;
    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;
    @InjectMocks
    private PayableStatementServiceImpl service;

    @Test
    void statementShouldRequireSupplier() {
        PayableStatementQueryVO query = new PayableStatementQueryVO();
        query.setEndDate(END);

        BusinessException exception = assertThrows(BusinessException.class, () -> service.statement(query));

        assertEquals("PARAM_INVALID", exception.getErrorCode());
        verifyNoInteractions(ledgerEntryMapper);
    }

    @Test
    void statementShouldRejectUnknownSupplier() {
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(null);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.statement(query(START, END)));

        assertEquals("SUPPLIER_NOT_FOUND", exception.getErrorCode());
        verifyNoInteractions(ledgerEntryMapper);
    }

    @Test
    void statementShouldRejectReversedPeriod() {
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(supplier());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.statement(query(END, START)));

        assertEquals("PARAM_INVALID", exception.getErrorCode());
        verifyNoInteractions(ledgerEntryMapper);
    }

    /**
     * 期间留空按「截止日所在月」补齐，界面不填也能出一张整月对账单
     */
    @Test
    void statementShouldDefaultPeriodToCurrentMonth() {
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(supplier());
        LocalDate today = LocalDate.now();
        when(ledgerEntryMapper.selectSupplierTotals(any(), any(), any())).thenReturn(null);
        when(ledgerEntryMapper.selectStatementLines(SUPPLIER_ID, today.withDayOfMonth(1), today))
                .thenReturn(List.of());

        PayableStatementDTO dto = service.statement(query(null, null));

        assertEquals(today.withDayOfMonth(1), dto.getStartDate());
        assertEquals(today, dto.getEndDate());
        // 该供应商还没有任何分录：四个投影与期初期末都应为 0，而不是 null
        assertEquals(0, dto.getPayableAmount().signum());
        assertEquals(0, dto.getClosingUnpaidAmount().signum());
        assertTrue(dto.getLines().isEmpty());
    }

    @Test
    void lineTotalsShouldTieOutWithHeader() {
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(supplier());
        when(ledgerEntryMapper.selectSupplierTotals(eq(SUPPLIER_ID), isNull(), eq(OPENING_END)))
                .thenReturn(totals("5000.00", "5100.00", "4400.00", "3500.00"));
        when(ledgerEntryMapper.selectSupplierTotals(SUPPLIER_ID, START, END))
                .thenReturn(totals("800.00", "1200.00", "800.00", "500.00"));
        when(ledgerEntryMapper.selectSupplierTotals(eq(SUPPLIER_ID), isNull(), eq(END)))
                .thenReturn(totals("5800.00", "6300.00", "5200.00", "4000.00"));
        when(ledgerEntryMapper.selectStatementLines(SUPPLIER_ID, START, END)).thenReturn(List.of(
                line(900L, "5000.00", "5000.00", "4000.00", "3000.00", 3),
                line(null, "0.00", "1200.00", "800.00", "500.00", 2),
                line(902L, "800.00", "0.00", "300.00", "0.00", 1),
                line(903L, "0.00", "100.00", "100.00", "500.00", 0)));
        when(purchaseOrderMapper.selectBatchIds(anyCollection())).thenReturn(List.of(
                order(900L, "PO2026120001"), order(902L, "PO2026120002"), order(903L, "PO2026120003")));

        PayableStatementDTO dto = service.statement(query(START, END));

        assertEquals(0, new BigDecimal("1600.00").compareTo(dto.getOpeningUnpaidAmount()));
        assertEquals(0, new BigDecimal("1200.00").compareTo(dto.getPeriodPayableAmount()));
        assertEquals(0, new BigDecimal("800.00").compareTo(dto.getPeriodInvoicedAmount()));
        assertEquals(0, new BigDecimal("500.00").compareTo(dto.getPeriodPaidAmount()));
        assertEquals(0, new BigDecimal("2300.00").compareTo(dto.getClosingUnpaidAmount()));
        assertEquals(0, new BigDecimal("1100.00").compareTo(dto.getClosingUninvoicedAmount()));

        // 期初 + 本期发生 − 本期付款 = 期末，滚动关系不能断
        assertEquals(0, dto.getOpeningUnpaidAmount()
                .add(dto.getPeriodPayableAmount())
                .subtract(dto.getPeriodPaidAmount())
                .compareTo(dto.getClosingUnpaidAmount()));
        // 明细行合计必须回到表头，否则对账单发出去就是两套数
        assertEquals(0, sum(dto.getLines(), StatementOrderLineDTO::getPayableAmount)
                .compareTo(dto.getPayableAmount()));
        assertEquals(0, sum(dto.getLines(), StatementOrderLineDTO::getInvoicedAmount)
                .compareTo(dto.getInvoicedAmount()));
        assertEquals(0, sum(dto.getLines(), StatementOrderLineDTO::getPaidAmount)
                .compareTo(dto.getPaidAmount()));
        assertEquals(0, sum(dto.getLines(), StatementOrderLineDTO::getCommitAmount)
                .compareTo(dto.getCommitAmount()));
        assertEquals(0, sum(dto.getLines(), StatementOrderLineDTO::getUnpaidAmount)
                .compareTo(dto.getClosingUnpaidAmount()));

        assertEquals(1, dto.getInvoiceExceededCount().intValue());
        assertEquals(1, dto.getOverpaidCount().intValue());
        assertEquals("PO2026120001", dto.getLines().get(0).getOrderNo());
        // 整单核销没有采购单ID，仍要留在对账单里
        assertEquals("未挂采购单", dto.getLines().get(1).getOrderNo());
        assertNull(dto.getLines().get(1).getOrderId());
    }

    @Test
    void exportShouldWriteReadableWorkbook() {
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(supplier());
        when(ledgerEntryMapper.selectSupplierTotals(any(), any(), any()))
                .thenReturn(totals("5000.00", "5000.00", "4000.00", "3000.00"));
        when(ledgerEntryMapper.selectStatementLines(SUPPLIER_ID, START, END))
                .thenReturn(List.of(line(900L, "5000.00", "5000.00", "4000.00", "3000.00", 3)));
        when(purchaseOrderMapper.selectBatchIds(anyCollection()))
                .thenReturn(List.of(order(900L, "PO2026120001")));

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        service.export(query(START, END), buffer);

        assertTrue(buffer.size() > 0);
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(buffer.toByteArray()))) {
            Sheet sheet = workbook.getSheet("供应商对账单");
            assertEquals("供应商甲 对账单", sheet.getRow(0).getCell(0).getStringCellValue());
            Row header = sheet.getRow(6);
            assertEquals("采购单号", header.getCell(0).getStringCellValue());
            assertEquals("未付款", header.getCell(9).getStringCellValue());
            Row detail = sheet.getRow(7);
            assertEquals("PO2026120001", detail.getCell(0).getStringCellValue());
            assertEquals(2000D, detail.getCell(9).getNumericCellValue(), 0.001);
            assertEquals("合计", sheet.getRow(8).getCell(0).getStringCellValue());
        } catch (Exception e) {
            throw new AssertionError("导出的对账单无法解析", e);
        }
    }

    @Test
    void exportShouldNotWriteResponseWhenSupplierMissing() {
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(null);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        assertThrows(BusinessException.class, () -> service.export(query(START, END), buffer));

        assertEquals(0, buffer.size());
        verify(ledgerEntryMapper, never()).selectStatementLines(any(), any(), any());
    }

    private PayableStatementQueryVO query(LocalDate start, LocalDate end) {
        PayableStatementQueryVO query = new PayableStatementQueryVO();
        query.setSupplierId(SUPPLIER_ID);
        query.setStartDate(start);
        query.setEndDate(end);
        return query;
    }

    private Supplier supplier() {
        Supplier supplier = new Supplier();
        supplier.setId(SUPPLIER_ID);
        supplier.setSupplierName("供应商甲");
        supplier.setPaymentTermDays(30);
        return supplier;
    }

    private SupplierPayableDTO totals(String commit, String payable, String invoiced, String paid) {
        SupplierPayableDTO dto = new SupplierPayableDTO();
        dto.setSupplierId(SUPPLIER_ID);
        dto.setCommitAmount(new BigDecimal(commit));
        dto.setPayableAmount(new BigDecimal(payable));
        dto.setInvoicedAmount(new BigDecimal(invoiced));
        dto.setPaidAmount(new BigDecimal(paid));
        return dto;
    }

    private StatementOrderLineDTO line(Long orderId, String commit, String payable, String invoiced,
                                       String paid, int periodEntryCount) {
        StatementOrderLineDTO line = new StatementOrderLineDTO();
        line.setOrderId(orderId);
        line.setCommitAmount(new BigDecimal(commit));
        line.setPayableAmount(new BigDecimal(payable));
        line.setInvoicedAmount(new BigDecimal(invoiced));
        line.setPaidAmount(new BigDecimal(paid));
        line.setPeriodEntryCount(periodEntryCount);
        line.setFirstBizDate(START);
        line.setLastBizDate(END);
        return line;
    }

    private PurchaseOrder order(Long id, String orderNo) {
        PurchaseOrder order = new PurchaseOrder();
        order.setId(id);
        order.setOrderNo(orderNo);
        return order;
    }

    private BigDecimal sum(Collection<StatementOrderLineDTO> lines,
                           Function<StatementOrderLineDTO, BigDecimal> getter) {
        BigDecimal total = BigDecimal.ZERO;
        for (StatementOrderLineDTO line : lines) {
            BigDecimal value = getter.apply(line);
            total = total.add(value == null ? BigDecimal.ZERO : value);
        }
        return total;
    }
}
