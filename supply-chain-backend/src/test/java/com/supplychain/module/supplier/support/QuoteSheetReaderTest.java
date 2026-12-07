package com.supplychain.module.supplier.support;

import com.supplychain.common.exception.BusinessException;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 表格通道的读取口径：标题行不能当表头（供应商报价单第一行往往是「XX食品报价单」），
 * 列要按绝对位置对齐（整列留空会把「单价」读进「备注」），编码与分隔符要自己探，
 * 数值格不能读成「45000」这种序列号，损坏文件要给一句照做得了的提示。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
class QuoteSheetReaderTest {

    private static final Charset GBK = Charset.forName("GBK");

    @Test
    void onlySheetExtensionsRouteHere() {
        assertTrue(QuoteSheetReader.isSheet("报价单.xlsx"));
        assertTrue(QuoteSheetReader.isSheet("QUOTE.CSV"));
        assertTrue(QuoteSheetReader.isSheet("a.xls"));
        assertFalse(QuoteSheetReader.isSheet("价目表.jpg"));
        assertFalse(QuoteSheetReader.isSheet("报价单"));
        assertFalse(QuoteSheetReader.isSheet(null));
    }

    @Test
    void unknownExtensionIsRejectedBeforeParsing() {
        BusinessException error = assertThrows(BusinessException.class,
                () -> QuoteSheetReader.read("名称,单价\n".getBytes(StandardCharsets.UTF_8), "报价.txt"));
        assertEquals("AI_QUOTE_FILE_UNSUPPORTED", error.getErrorCode());
    }

    @Test
    void corruptWorkbookAsksForAReSave() {
        BusinessException error = assertThrows(BusinessException.class,
                () -> QuoteSheetReader.read("这不是 xlsx".getBytes(StandardCharsets.UTF_8), "报价.xlsx"));
        assertEquals("AI_QUOTE_FILE_UNREADABLE", error.getErrorCode());
    }

    @Test
    void csvReadsGbkWithoutBomAndUtf8WithBom() {
        QuoteSheetReader.Table gbk = QuoteSheetReader.read(
                "商品名称,单价\r\n蒙牛纯牛奶,3.50\r\n".getBytes(GBK), "报价.csv");
        assertEquals(List.of("商品名称", "单价"), gbk.header());
        assertEquals("蒙牛纯牛奶", gbk.rows().get(0).get(0));

        byte[] prefix = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] utf8 = "商品名称,单价\n红富士苹果,6.00\n".getBytes(StandardCharsets.UTF_8);
        byte[] withBom = new byte[prefix.length + utf8.length];
        System.arraycopy(prefix, 0, withBom, 0, prefix.length);
        System.arraycopy(utf8, 0, withBom, prefix.length, utf8.length);
        QuoteSheetReader.Table bom = QuoteSheetReader.read(withBom, "报价.csv");
        assertEquals("红富士苹果", bom.rows().get(0).get(0));
    }

    @Test
    void csvDetectsSemicolonAndTabDelimiters() {
        assertEquals(2, QuoteSheetReader.read("名称;单价\n苹果;6.00\n".getBytes(StandardCharsets.UTF_8),
                "a.csv").header().size());
        assertEquals(3, QuoteSheetReader.read("名称\t单价\t备注\n苹果\t6.00\t现货\n".getBytes(StandardCharsets.UTF_8),
                "a.csv").rows().get(0).size());
    }

    @Test
    void quotedFieldKeepsItsCommaAndLineBreak() {
        QuoteSheetReader.Table table = QuoteSheetReader.read((
                "商品名称,备注\n"
                        + "\"奥利奥,乐事\",\"整箱\n到货\"\n"
                        + "蒙牛纯牛奶,现货\n").getBytes(StandardCharsets.UTF_8), "a.csv");

        assertEquals(2, table.rows().size());
        assertEquals("奥利奥,乐事", table.rows().get(0).get(0));
        assertEquals("整箱\n到货", table.rows().get(0).get(1));
    }

    @Test
    void titleRowIsSkippedAndColumnsStayAligned() throws IOException {
        QuoteSheetReader.Table table = QuoteSheetReader.read(xlsx(sheet -> {
            sheet.createRow(0).createCell(0).setCellValue("鑫源食品报价单");
            sheet.createRow(1);
            Row header = sheet.createRow(2);
            header.createCell(0).setCellValue("商品名称");
            header.createCell(1).setCellValue("单价");
            Row first = sheet.createRow(3);
            first.createCell(0).setCellValue("蒙牛纯牛奶");
            first.createCell(1).setCellValue(3.5D);
            sheet.createRow(4);
            // 只填了单价、名称整列留空：按绝对列号取格才不会被挪到第 0 列
            sheet.createRow(5).createCell(1).setCellValue(6D);
        }), "报价.xlsx");

        assertEquals(List.of("商品名称", "单价"), table.header());
        assertEquals(2, table.rows().size());
        assertEquals("3.5", table.rows().get(0).get(1));
        assertEquals("", table.rows().get(1).get(0));
        assertEquals("6", table.rows().get(1).get(1));
    }

    @Test
    void dateAndFormulaCellsBecomeReadableText() throws IOException {
        QuoteSheetReader.Table table = QuoteSheetReader.read(xlsx(sheet -> {
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("商品名称");
            header.createCell(1).setCellValue("生产日期");
            header.createCell(2).setCellValue("含税单价");
            Row data = sheet.createRow(1);
            data.createCell(0).setCellValue("蒙牛纯牛奶");
            Cell date = data.createCell(1);
            date.setCellValue(LocalDateTime.of(2026, 3, 15, 0, 0));
            CellStyle style = sheet.getWorkbook().createCellStyle();
            style.setDataFormat((short) 14);
            date.setCellStyle(style);
            Cell formula = data.createCell(2);
            formula.setCellFormula("3.5*2");
            FormulaEvaluator evaluator = sheet.getWorkbook().getCreationHelper().createFormulaEvaluator();
            evaluator.evaluateFormulaCell(formula);
        }), "报价.xlsx");

        assertEquals("2026-03-15", table.rows().get(0).get(1));
        assertEquals("7", table.rows().get(0).get(2));
    }

    @Test
    void rowsBeyondTheCapAreDroppedAndWideRowsTruncated() throws IOException {
        QuoteSheetReader.Table table = QuoteSheetReader.read(xlsx(sheet -> {
            Row header = sheet.createRow(0);
            for (int index = 0; index < 50; index++) {
                header.createCell(index).setCellValue(index == 0 ? "商品名称" : "列" + index);
            }
            for (int index = 1; index <= 210; index++) {
                Row data = sheet.createRow(index);
                data.createCell(0).setCellValue("商品" + index);
                data.createCell(49).setCellValue("尾");
            }
        }), "报价.xlsx");

        assertEquals(200, table.rows().size());
        assertEquals(40, table.rows().get(0).size());
    }

    @Test
    void legacyXlsReadsTheFirstSheetOnly() throws IOException {
        try (Workbook workbook = new HSSFWorkbook();
             ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("价目表");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("商品名称");
            header.createCell(1).setCellValue("单价");
            Row data = sheet.createRow(1);
            data.createCell(0).setCellValue("红富士苹果");
            data.createCell(1).setCellValue(6.2D);
            workbook.write(buffer);

            QuoteSheetReader.Table table = QuoteSheetReader.read(buffer.toByteArray(), "报价.xls");
            assertEquals("红富士苹果", table.rows().get(0).get(0));
            assertEquals("6.2", table.rows().get(0).get(1));
        }
    }

    @Test
    void sheetWithoutDataRowsReadsAsEmpty() throws IOException {
        QuoteSheetReader.Table table = QuoteSheetReader.read(xlsx(sheet -> {
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("商品名称");
            header.createCell(1).setCellValue("单价");
        }), "报价.xlsx");

        assertEquals(List.of("商品名称", "单价"), table.header());
        assertTrue(table.isEmpty());
        assertTrue(QuoteSheetReader.read("单价,备注\n".getBytes(StandardCharsets.UTF_8), "a.csv").isEmpty());
    }

    /** 单列表格没有表头可言，整张按空处理而不是把唯一一列当成表头 */
    @Test
    void singleColumnSheetReadsAsEmpty() {
        assertTrue(QuoteSheetReader.read("蒙牛纯牛奶\n红富士苹果\n".getBytes(StandardCharsets.UTF_8),
                "a.csv").isEmpty());
    }

    private static byte[] xlsx(SheetConfigurer configurer) throws IOException {
        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            configurer.configure(workbook.createSheet("价目表"));
            workbook.write(buffer);
            return buffer.toByteArray();
        }
    }

    @FunctionalInterface
    private interface SheetConfigurer {
        void configure(Sheet sheet) throws IOException;
    }
}
