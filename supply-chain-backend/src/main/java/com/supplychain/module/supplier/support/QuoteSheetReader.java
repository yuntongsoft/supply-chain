package com.supplychain.module.supplier.support;

import com.supplychain.common.exception.BusinessException;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 报价单表格读取：xls/xlsx 用已在依赖里的 POI 读首个 sheet，csv 自己按行切分。
 * 只负责把格子变成文本网格，认列与对明细在 {@link AiQuoteRecognitionSupport}，
 * 这样表头别名改动不会牵到文件解析。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
public final class QuoteSheetReader {

    /** 一次识别最多读这么多行，价目表超过这个量就该另开询价而不是靠附件 */
    private static final int MAX_ROWS = 200;

    /** 一行最多认这么多列，防御把整张宽表读进内存 */
    private static final int MAX_COLUMNS = 40;

    private static final char[] DELIMITERS = {',', ';', '\t'};

    /** 国内财务软件导出的 csv 常见 GBK 且不带 BOM */
    private static final Charset GBK = Charset.forName("GBK");

    private QuoteSheetReader() {
    }

    /**
     * 表格附件的归一形态：第一处至少两格有内容的行是表头，其后是数据行
     */
    public record Table(List<String> header, List<List<String>> rows) {

        public boolean isEmpty() {
            return header.isEmpty() || rows.isEmpty();
        }
    }

    /** 该附件走表格通道还是视觉通道，由调用侧据此分派 */
    public static boolean isSheet(String filename) {
        String ext = extension(filename);
        return "csv".equals(ext) || "xlsx".equals(ext) || "xls".equals(ext);
    }

    public static Table read(byte[] bytes, String filename) {
        String ext = extension(filename);
        if ("csv".equals(ext)) {
            return readCsv(bytes);
        }
        if ("xlsx".equals(ext) || "xls".equals(ext)) {
            return readWorkbook(bytes, "xlsx".equals(ext));
        }
        throw new BusinessException("AI_QUOTE_FILE_UNSUPPORTED", "报价单表格只支持 xls、xlsx 与 csv 附件");
    }

    private static Table readWorkbook(byte[] bytes, boolean xlsx) {
        try (Workbook workbook = xlsx
                ? new XSSFWorkbook(new ByteArrayInputStream(bytes))
                : new HSSFWorkbook(new ByteArrayInputStream(bytes))) {
            if (workbook.getNumberOfSheets() == 0) {
                return new Table(List.of(), List.of());
            }
            Sheet sheet = workbook.getSheetAt(0);
            List<String> header = List.of();
            List<List<String>> rows = new ArrayList<>();
            for (int index = sheet.getFirstRowNum();
                 index <= sheet.getLastRowNum() && rows.size() < MAX_ROWS; index++) {
                List<String> cells = rowCells(sheet.getRow(index));
                if (cells.isEmpty()) {
                    continue;
                }
                if (header.isEmpty()) {
                    if (filledCells(cells) >= 2) {
                        header = cells;
                    }
                    continue;
                }
                rows.add(cells);
            }
            return new Table(header, rows);
        } catch (Exception e) {
            // 损坏文件与不认的格式在这里是同一类处置：让供应商另存一份，别把堆栈抛到手机上
            throw new BusinessException("AI_QUOTE_FILE_UNREADABLE", "报价单文件读不出来，请另存为 xlsx 后重传");
        }
    }

    /**
     * 从第 0 列开始取：供应商手工填的表格里整列留空很常见，
     * 按 firstCellNum 起读会让后面每一格都往左挪一位，把「单价」读进「备注」
     */
    private static List<String> rowCells(Row row) {
        if (row == null) {
            return List.of();
        }
        List<String> cells = new ArrayList<>();
        int last = Math.min(row.getLastCellNum(), MAX_COLUMNS);
        for (int index = 0; index < last; index++) {
            cells.add(cellText(row.getCell(index)));
        }
        return filledCells(cells) == 0 ? List.of() : cells;
    }

    /**
     * 数值格按原样给文本，整数不带多余的 .0，日期落成 yyyy-MM-dd——
     * 把日期格读成序列号会让质保列出现「45000」这种没人能核对的值
     */
    private static String cellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim();
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> formulaText(cell);
            case NUMERIC -> numericText(cell);
            default -> "";
        };
    }

    private static String formulaText(Cell cell) {
        try {
            CellType cached = cell.getCachedFormulaResultType();
            return cached == CellType.NUMERIC ? numericText(cell) : cell.getStringCellValue().trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static String numericText(Cell cell) {
        if (DateUtil.isCellDateFormatted(cell)) {
            LocalDate date = cell.getLocalDateTimeCellValue().toLocalDate();
            return date.toString();
        }
        BigDecimal decimal = BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros();
        return decimal.scale() < 0 ? decimal.toPlainString() : decimal.toString();
    }

    private static Table readCsv(byte[] bytes) {
        String text = decode(bytes);
        List<List<String>> parsed = splitRows(text, detectDelimiter(text));
        List<String> header = List.of();
        List<List<String>> rows = new ArrayList<>();
        for (List<String> cells : parsed) {
            if (cells.isEmpty()) {
                continue;
            }
            if (header.isEmpty()) {
                if (filledCells(cells) >= 2) {
                    header = cells;
                }
                continue;
            }
            if (rows.size() < MAX_ROWS) {
                rows.add(cells);
            }
        }
        return new Table(header, rows);
    }

    /**
     * 按 UTF-8 硬解 GBK 得到的是替换符而不是异常，探一次再回落，否则中文品名全成乱码还照常交付
     */
    private static String decode(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
            return new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        }
        String utf8 = new String(bytes, StandardCharsets.UTF_8);
        return utf8.indexOf('\uFFFD') >= 0 ? new String(bytes, GBK) : utf8;
    }

    private static char detectDelimiter(String text) {
        String firstLine = text;
        int lineBreak = text.indexOf('\n');
        if (lineBreak > 0) {
            firstLine = text.substring(0, lineBreak);
        }
        char best = ',';
        int bestCount = 0;
        for (char candidate : DELIMITERS) {
            int count = 0;
            for (int index = 0; index < firstLine.length(); index++) {
                if (firstLine.charAt(index) == candidate) {
                    count++;
                }
            }
            if (count > bestCount) {
                best = candidate;
                bestCount = count;
            }
        }
        return best;
    }

    /**
     * 支持引号包裹与 "" 转义：报价备注里出现逗号或换行很常见，按 split 一刀切会把一行拆成两行
     */
    private static List<List<String>> splitRows(String text, char delimiter) {
        List<List<String>> rows = new ArrayList<>();
        List<String> current = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int index = 0; index < text.length(); index++) {
            char c = text.charAt(index);
            if (quoted) {
                if (c != '"') {
                    field.append(c);
                } else if (index + 1 < text.length() && text.charAt(index + 1) == '"') {
                    field.append('"');
                    index++;
                } else {
                    quoted = false;
                }
                continue;
            }
            if (c == '"') {
                quoted = true;
            } else if (c == delimiter) {
                current.add(field.toString().trim());
                field.setLength(0);
            } else if (c == '\n') {
                current.add(field.toString().trim());
                field.setLength(0);
                if (!isBlank(current)) {
                    rows.add(current);
                }
                current = new ArrayList<>();
            } else if (c != '\r') {
                field.append(c);
            }
        }
        if (!field.isEmpty() || !current.isEmpty()) {
            current.add(field.toString().trim());
            if (!isBlank(current)) {
                rows.add(current);
            }
        }
        return rows;
    }

    private static boolean isBlank(List<String> cells) {
        return filledCells(cells) == 0;
    }

    private static int filledCells(List<String> cells) {
        int filled = 0;
        for (String cell : cells) {
            if (cell != null && !cell.isBlank()) {
                filled++;
            }
        }
        return filled;
    }

    private static String extension(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
