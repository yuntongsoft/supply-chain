package com.supplychain.module.finance.service.impl;

import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.module.finance.dto.PayableStatementDTO;
import com.supplychain.module.finance.dto.StatementOrderLineDTO;
import com.supplychain.module.finance.dto.SupplierPayableDTO;
import com.supplychain.module.finance.mapper.LedgerEntryMapper;
import com.supplychain.module.finance.service.PayableStatementService;
import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.finance.vo.PayableStatementQueryVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 供应商对账单 Service 实现
 * 表头与明细共用同一段投影定义、同一截止日，所以各行合计必然等于表头；
 * 超付与开票超出只在此处按差额暴露，不在登记侧拦截，避免把「先开票后补货」这类正常节奏挡死
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayableStatementServiceImpl implements PayableStatementService {

    /** 导出件的生成时间按后台通用口径写，ISO 的 T 分隔在 Excel 里像填错的数 */
    private static final DateTimeFormatter GENERATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final LedgerEntryMapper ledgerEntryMapper;
    private final SupplierMapper supplierMapper;
    private final PurchaseOrderMapper purchaseOrderMapper;

    @Override
    public PayableStatementDTO statement(PayableStatementQueryVO query) {
        PayableStatementQueryVO safe = query == null ? new PayableStatementQueryVO() : query;
        if (safe.getSupplierId() == null) {
            throw new BusinessException("PARAM_INVALID", "请选择供应商");
        }
        Supplier supplier = supplierMapper.selectById(safe.getSupplierId());
        if (supplier == null) {
            throw new BusinessException("SUPPLIER_NOT_FOUND", "供应商不存在");
        }
        LocalDate end = safe.getEndDate() != null ? safe.getEndDate() : LocalDate.now();
        LocalDate start = safe.getStartDate() != null ? safe.getStartDate() : end.withDayOfMonth(1);
        if (start.isAfter(end)) {
            throw new BusinessException("PARAM_INVALID", "对账期间起不能晚于止");
        }

        SupplierPayableDTO opening = totals(supplier.getId(), null, start.minusDays(1));
        SupplierPayableDTO period = totals(supplier.getId(), start, end);
        SupplierPayableDTO closing = totals(supplier.getId(), null, end);
        List<StatementOrderLineDTO> lines = ledgerEntryMapper.selectStatementLines(supplier.getId(), start, end);
        fillOrderNo(lines);

        PayableStatementDTO dto = new PayableStatementDTO();
        dto.setSupplierId(supplier.getId());
        dto.setSupplierName(supplier.getSupplierName());
        dto.setStartDate(start);
        dto.setEndDate(end);
        dto.setOpeningUnpaidAmount(diff(opening.getPayableAmount(), opening.getPaidAmount()));
        dto.setPeriodPayableAmount(sums(period.getPayableAmount()));
        dto.setPeriodInvoicedAmount(sums(period.getInvoicedAmount()));
        dto.setPeriodPaidAmount(sums(period.getPaidAmount()));
        dto.setClosingUnpaidAmount(diff(closing.getPayableAmount(), closing.getPaidAmount()));
        dto.setClosingUninvoicedAmount(diff(closing.getPayableAmount(), closing.getInvoicedAmount()));
        dto.setCommitAmount(sums(closing.getCommitAmount()));
        dto.setPayableAmount(sums(closing.getPayableAmount()));
        dto.setInvoicedAmount(sums(closing.getInvoicedAmount()));
        dto.setPaidAmount(sums(closing.getPaidAmount()));
        dto.setLines(lines);
        int invoiceExceeded = 0;
        int overpaid = 0;
        for (StatementOrderLineDTO line : lines) {
            if (line.getUninvoicedAmount().compareTo(LedgerSupport.OPEN_UNIT.negate()) < 0) {
                invoiceExceeded++;
            }
            if (line.getUnpaidAmount().compareTo(LedgerSupport.OPEN_UNIT.negate()) < 0) {
                overpaid++;
            }
        }
        dto.setInvoiceExceededCount(invoiceExceeded);
        dto.setOverpaidCount(overpaid);
        return dto;
    }

    @Override
    public void export(PayableStatementQueryVO query, OutputStream outputStream) {
        PayableStatementDTO data = statement(query);
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(100)) {
            buildSheet(workbook, data);
            workbook.write(outputStream);
            workbook.dispose();
        } catch (Exception e) {
            log.error("导出对账单失败, supplierId: {}", data.getSupplierId(), e);
            throw new BusinessException("EXPORT_STATEMENT_FAILED", "导出对账单失败，请稍后重试", e);
        }
    }

    private void buildSheet(SXSSFWorkbook workbook, PayableStatementDTO data) {
        SXSSFSheet sheet = workbook.createSheet("供应商对账单");
        sheet.trackAllColumnsForAutoSizing();
        CellStyle titleStyle = titleStyle(workbook);
        CellStyle headerStyle = headerStyle(workbook);
        CellStyle dataStyle = dataStyle(workbook);

        Row title = sheet.createRow(0);
        Cell titleCell = title.createCell(0);
        titleCell.setCellValue(data.getSupplierName() + " 对账单");
        titleCell.setCellStyle(titleStyle);

        Row meta = sheet.createRow(1);
        meta.createCell(0).setCellValue("对账期间");
        meta.createCell(1).setCellValue(data.getStartDate() + " 至 " + data.getEndDate());
        meta.createCell(2).setCellValue("生成时间");
        meta.createCell(3).setCellValue(LocalDateTime.now().format(GENERATE_FORMATTER));

        Row summary = sheet.createRow(3);
        String[] summaryLabels = {"期初未付", "本期发生", "本期开票", "本期付款", "期末未付", "期末未开票", "下单承诺"};
        BigDecimal[] summaryValues = {data.getOpeningUnpaidAmount(), data.getPeriodPayableAmount(),
                data.getPeriodInvoicedAmount(), data.getPeriodPaidAmount(), data.getClosingUnpaidAmount(),
                data.getClosingUninvoicedAmount(), data.getCommitAmount()};
        for (int i = 0; i < summaryLabels.length; i++) {
            Cell label = summary.createCell(i);
            label.setCellValue(summaryLabels[i]);
            label.setCellStyle(headerStyle);
        }
        Row summaryValue = sheet.createRow(4);
        for (int i = 0; i < summaryValues.length; i++) {
            summaryValue.createCell(i).setCellValue(nvl(summaryValues[i]).doubleValue());
        }

        Row header = sheet.createRow(6);
        String[] headers = {"采购单号", "首次业务日", "最后业务日", "本期分录", "下单承诺", "应付发生",
                "已开票", "已付款", "未开票", "未付款", "首笔收货到期日"};
        for (int i = 0; i < headers.length; i++) {
            Cell cell = header.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
        }

        int rowNum = 7;
        int entryCount = 0;
        for (StatementOrderLineDTO line : data.getLines()) {
            Row row = sheet.createRow(rowNum++);
            text(row, 0, line.getOrderNo(), dataStyle);
            text(row, 1, str(line.getFirstBizDate()), dataStyle);
            text(row, 2, str(line.getLastBizDate()), dataStyle);
            number(row, 3, line.getPeriodEntryCount(), dataStyle);
            entryCount += line.getPeriodEntryCount() == null ? 0 : line.getPeriodEntryCount();
            number(row, 4, line.getCommitAmount(), dataStyle);
            number(row, 5, line.getPayableAmount(), dataStyle);
            number(row, 6, line.getInvoicedAmount(), dataStyle);
            number(row, 7, line.getPaidAmount(), dataStyle);
            number(row, 8, line.getUninvoicedAmount(), dataStyle);
            number(row, 9, line.getUnpaidAmount(), dataStyle);
            text(row, 10, str(line.getEarliestDueDate()), dataStyle);
        }

        Row total = sheet.createRow(rowNum);
        text(total, 0, "合计", headerStyle);
        // 本期分录也给合计，与页面合计行同列同值，否则导出件少一列会被当成两处数对不上
        number(total, 3, entryCount, headerStyle);
        number(total, 4, data.getCommitAmount(), headerStyle);
        number(total, 5, data.getPayableAmount(), headerStyle);
        number(total, 6, data.getInvoicedAmount(), headerStyle);
        number(total, 7, data.getPaidAmount(), headerStyle);
        number(total, 8, data.getClosingUninvoicedAmount(), headerStyle);
        number(total, 9, data.getClosingUnpaidAmount(), headerStyle);

        for (int i = 0; i < headers.length; i++) {
            sheet.autoSizeColumn(i);
        }
    }

    /**
     * 明细行只带采购单ID，单号回查一次；未挂单的整单核销行没有单号，
     * 但必须留在对账单里，否则各行合计与表头对不上
     */
    private void fillOrderNo(List<StatementOrderLineDTO> lines) {
        Set<Long> orderIds = new LinkedHashSet<>();
        for (StatementOrderLineDTO line : lines) {
            line.setCommitAmount(sums(line.getCommitAmount()));
            line.setPayableAmount(sums(line.getPayableAmount()));
            line.setInvoicedAmount(sums(line.getInvoicedAmount()));
            line.setPaidAmount(sums(line.getPaidAmount()));
            line.setUninvoicedAmount(diff(line.getPayableAmount(), line.getInvoicedAmount()));
            line.setUnpaidAmount(diff(line.getPayableAmount(), line.getPaidAmount()));
            if (line.getOrderId() != null) {
                orderIds.add(line.getOrderId());
            }
        }
        Map<Long, String> orderNos = orderNos(orderIds);
        for (StatementOrderLineDTO line : lines) {
            line.setOrderNo(orderNos.getOrDefault(line.getOrderId(), "未挂采购单"));
        }
    }

    private Map<Long, String> orderNos(Set<Long> orderIds) {
        if (orderIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> orderNos = new HashMap<>(orderIds.size());
        for (PurchaseOrder order : purchaseOrderMapper.selectBatchIds(orderIds)) {
            orderNos.put(order.getId(), order.getOrderNo());
        }
        return orderNos;
    }

    private SupplierPayableDTO totals(Long supplierId, LocalDate startDate, LocalDate endDate) {
        SupplierPayableDTO row = ledgerEntryMapper.selectSupplierTotals(supplierId, startDate, endDate);
        if (row == null) {
            row = new SupplierPayableDTO();
        }
        row.setCommitAmount(sums(row.getCommitAmount()));
        row.setPayableAmount(sums(row.getPayableAmount()));
        row.setInvoicedAmount(sums(row.getInvoicedAmount()));
        row.setPaidAmount(sums(row.getPaidAmount()));
        return row;
    }

    private BigDecimal diff(BigDecimal left, BigDecimal right) {
        return DecimalScale.amount(nvl(left).subtract(nvl(right)));
    }

    private BigDecimal sums(BigDecimal value) {
        return DecimalScale.amount(nvl(value));
    }

    private void text(Row row, int column, String value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value == null ? "" : value);
        cell.setCellStyle(style);
    }

    private void number(Row row, int column, Number value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value == null ? 0D : value.doubleValue());
        cell.setCellStyle(style);
    }

    private String str(LocalDate date) {
        return date == null ? "" : date.toString();
    }

    private CellStyle titleStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 14);
        style.setFont(font);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    private CellStyle headerStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 11);
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    private CellStyle dataStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
