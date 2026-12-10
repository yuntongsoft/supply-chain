package com.supplychain.security;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 精度口径静态门禁：单价 decimal(12,4)、金额 decimal(14,2)、台账数量 decimal(10,2)。
 * <p>
 * 口径的来源是迁移脚本本身，不是这里的常量：解析 sql/ 全量脚本（基线在前、日期脚本按序覆盖）
 * 得出每个 decimal 列的有效类型，再按列名归类断言。新增列只要沿用命名规范就自动落进同一条断言，
 * 不需要回来改这个测试；反过来说，谁在新迁移里给单价写了 decimal(10,2)，构建期就会红。
 * <p>
 * Java 与文档两侧一起钉：注释里写出的类型必须与它点名的列同类，单价舍入不许按 2 位，
 * 入参校验的小数位要放到与列一致。这类漂移不会让构建变红，只会在对账时表现为「单价 × 数量 ≠ 小计」。
 *
 * @author supply-chain
 * @since 2026-12-09
 */
class MoneyPrecisionScanTest {

    private static final String PRICE_SPEC = "decimal(12,4)";
    private static final String AMOUNT_SPEC = "decimal(14,2)";
    private static final String QUANTITY_SPEC = "decimal(10,2)";

    /**
     * 补货测算的三个统计量不是台账数：日均、标准差、安全库存都要过 z × σ × √LT 的连乘，
     * 收到 2 位会让舍入误差进到建议量；落到要货数的是已是 2 位的 suggested_qty。
     */
    private static final Map<String, String> DERIVED_COLUMNS = Map.of(
            "replenishment_suggestion.avg_daily_qty", "decimal(10,4)",
            "replenishment_suggestion.safety_qty", "decimal(10,4)",
            "replenishment_suggestion.daily_stddev", "decimal(10,4)");

    /** 配平不变式涉及的列：解析不到就说明 sql/ 目录没读全或正则失效，后面的断言会退化成空跑 */
    private static final List<String> MUST_RESOLVE = List.of(
            "wms_inventory.quantity", "wms_inventory.unit_cost", "wms_inventory_log.unit_cost",
            "wms_inventory_log.cost_amount", "wms_inventory_log.change_qty",
            "quote_item.unit_price", "quote_item.subtotal", "purchase_order_item.unit_price",
            "sale_order_item.sale_price", "sale_order_item.cost_unit", "sale_order_item.qty",
            "purchase_order.total_amount");

    /** CREATE TABLE 体内的列定义行 */
    private static final Pattern COLUMN_DEF =
            Pattern.compile("(?i)^\\s*`?([a-z0-9_]+)`?\\s+decimal\\s*\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*\\)");

    /** ALTER TABLE x ADD/MODIFY COLUMN y decimal(...)：本仓 house style 把它整段写进 SET @ddl 的字符串 */
    private static final Pattern INLINE_ALTER = Pattern.compile(
            "(?i)ALTER\\s+TABLE\\s+`?([a-z0-9_]+)`?\\s+(?:ADD|MODIFY)\\s+(?:COLUMN\\s+)?`?([a-z0-9_]+)`?"
                    + "\\s+decimal\\s*\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*\\)");

    /** 跨行写的 ALTER 子句，表名取该段 ALTER TABLE */
    private static final Pattern ALTER_CLAUSE = Pattern.compile(
            "(?i)^\\s*(?:ADD|MODIFY)\\s+COLUMN\\s+`?([a-z0-9_]+)`?\\s+decimal\\s*\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*\\)");

    private static final Pattern TABLE_HEAD = Pattern.compile(
            "(?i)^\\s*(?:CREATE\\s+TABLE(?:\\s+IF\\s+NOT\\s+EXISTS)?|ALTER\\s+TABLE)\\s+`?([a-z0-9_]+)`?");

    /** 代码里对某个列类型的文字描述 */
    private static final Pattern DECIMAL_MENTION =
            Pattern.compile("(?i)decimal\\s*\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*\\)");

    /** 描述里点名列时的取法：优先用列名归类，点不出列名才退回中文关键词 */
    private static final Pattern IDENTIFIER = Pattern.compile("(?i)[a-z0-9_]+(?:\\.[a-z0-9_]+)?");

    private static final Pattern PRICE_SETTER = Pattern.compile(
            "set(?:UnitPrice|UnitCost|CostUnit|PurchasePrice|SupplyPrice|ReferencePrice|SalePrice|RefundPrice)\\(");

    private static final Pattern SCALE_ARG = Pattern.compile("setScale\\(\\s*([A-Za-z0-9_.]+)");

    private static final Pattern SCALE_CONST = Pattern.compile(
            "\\b(PRICE_SCALE|COST_SCALE|QTY_SCALE|MONEY_SCALE|AMOUNT_SCALE)\\s*=\\s*(\\d+)");

    private static final Pattern QTY_WITH_MONEY_SCALE = Pattern.compile(
            "(?i)\\b\\w*(qty|quantity)\\w*\\s*=[^;]*setScale\\(\\s*MONEY_SCALE");

    private static final Pattern DIGITS = Pattern.compile(
            "(?i)@Digits\\s*\\([^)]*integer\\s*=\\s*(\\d+)\\s*,\\s*fraction\\s*=\\s*(\\d+)");

    private static final Pattern FIELD_DECL =
            Pattern.compile("(?i)^\\s*(?:private|protected|public)\\s+\\S+\\s+(\\w+)\\s*;");

    /** 单价的合法舍入位：字面 4，或 scaleConstantsMustMatchTheirNames 已证明取值为 4 的常量名 */
    private static final Set<String> PRICE_SCALES = Set.of("4", "PRICE_SCALE", "COST_SCALE");

    private static Map<String, String> parsedTypes;

    @Test
    void migrationsMustResolveEveryLedgerColumn() {
        Map<String, String> types = columnTypes();
        List<String> missing = MUST_RESOLVE.stream().filter(key -> !types.containsKey(key)).toList();
        assertTrue(missing.isEmpty(),
                "迁移脚本解析不到这些列，口径断言会变成空跑:\n" + String.join("\n", missing));
        assertTrue(types.size() >= 90, "只解析出 " + types.size() + " 个 decimal 列，sql/ 目录可能没读全");
    }

    @Test
    void unitPriceColumnsMustShareOneSpec() {
        assertColumnSpec(PRICE_SPEC, "单价 / 成本单价", this::isPrice);
    }

    @Test
    void amountColumnsMustShareOneSpec() {
        assertColumnSpec(AMOUNT_SPEC, "金额 / 小计", this::isAmount);
    }

    @Test
    void ledgerQuantityColumnsMustShareOneSpec() {
        assertColumnSpec(QUANTITY_SPEC, "台账数量", this::isQuantity);
    }

    /**
     * 统计量走白名单，所以白名单本身也要钉住：悄悄改掉它等于放宽口径。
     */
    @Test
    void derivedStatisticsColumnsKeepTheirDeclaredType() {
        Map<String, String> types = columnTypes();
        DERIVED_COLUMNS.forEach((column, spec) ->
                assertEquals(spec, types.get(column), column + " 与登记的例外类型不一致"));
    }

    /**
     * 注释写错精度不会让构建变红，但会让下一个人照着写舍入。
     */
    @Test
    void decimalMentionsInCodeMustMatchTheColumnTheyDescribe() {
        List<String> violations = new ArrayList<>();
        for (Path file : files(mainRoot(), ".java")) {
            List<String> lines = read(file).lines().toList();
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                Matcher mention = DECIMAL_MENTION.matcher(line);
                while (mention.find()) {
                    String actual = "decimal(" + mention.group(1) + "," + mention.group(2) + ")";
                    String expected = specDescribedBy(line, mention.start());
                    if (expected != null && !expected.equals(actual)) {
                        violations.add(relativize(file) + ":" + (i + 1) + " 写的是 " + actual
                                + "，口径是 " + expected);
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), "注释里的精度与列口径不一致:\n" + String.join("\n", violations));
    }

    @Test
    void priceSettersMustRoundToFourDecimals() {
        Map<String, Integer> scales = scaleConstants();
        List<String> violations = new ArrayList<>();
        for (Path file : files(mainRoot(), ".java")) {
            List<String> lines = read(file).lines().toList();
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (!PRICE_SETTER.matcher(line).find()) {
                    continue;
                }
                Matcher argument = SCALE_ARG.matcher(line);
                while (argument.find()) {
                    String name = argument.group(1);
                    Integer value = scales.get(name);
                    if (!PRICE_SCALES.contains(name) && (value == null || value != 4)) {
                        violations.add(relativize(file) + ":" + (i + 1) + " 单价按 " + name + " 舍入");
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "单价写入边界必须按 4 位舍入，否则库里存的单价 × 数量与小计对不上:\n"
                        + String.join("\n", violations));
    }

    /**
     * 常量名是口径在 Java 侧唯一的表达，名不符实比写死数字更坏。
     */
    @Test
    void scaleConstantsMustMatchTheirNames() {
        List<String> violations = new ArrayList<>();
        scaleConstants().forEach((name, value) -> {
            int expected = switch (name) {
                case "PRICE_SCALE", "COST_SCALE" -> 4;
                default -> 2;
            };
            if (value != expected) {
                violations.add(name + " = " + value + "，应为 " + expected);
            }
        });
        assertTrue(violations.isEmpty(), "舍入位常量与命名不符:\n" + String.join("\n", violations));
    }

    @Test
    void quantityRoundingMustNotBorrowTheMoneyConstant() {
        List<String> violations = new ArrayList<>();
        for (Path file : files(mainRoot(), ".java")) {
            List<String> lines = read(file).lines().toList();
            for (int i = 0; i < lines.size(); i++) {
                if (QTY_WITH_MONEY_SCALE.matcher(lines.get(i)).find()) {
                    violations.add(relativize(file) + ":" + (i + 1) + " 用金额常量舍入数量");
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "数量应走 QTY_SCALE；借 MONEY_SCALE 会让下一个人以为数量也是金额位数:\n"
                        + String.join("\n", violations));
    }

    /**
     * 入参校验的小数位少于列位数，4 位单价在进 Service 之前就被拦下或舍掉。
     */
    @Test
    void priceFieldValidationMustAcceptFourDecimals() {
        List<String> violations = new ArrayList<>();
        for (Path file : files(mainRoot(), ".java")) {
            List<String> lines = read(file).lines().toList();
            for (int i = 0; i < lines.size(); i++) {
                Matcher digits = DIGITS.matcher(lines.get(i));
                if (!digits.find()) {
                    continue;
                }
                String field = fieldDeclaredWithin(lines, i);
                if (field == null || !isPrice(field)) {
                    continue;
                }
                if (Integer.parseInt(digits.group(2)) < 4) {
                    violations.add(relativize(file) + ":" + (i + 1) + " " + field + " 只放行 "
                            + digits.group(2) + " 位小数，列口径是 4 位");
                }
            }
        }
        assertTrue(violations.isEmpty(), "单价入参位数偏窄:\n" + String.join("\n", violations));
    }

    @Test
    void guideDocumentsMustCarryTheFinalSpec() {
        Path repo = repoRoot();
        String agents = read(repo.resolve("AGENTS.md"));
        assertTrue(agents.contains("单价用 `decimal(12,4)`"),
                "AGENTS.md 的精度约定行还是旧口径，新人会照它建列");
        assertFalse(agents.contains("decimal(10,4)"), "AGENTS.md 仍在推荐 decimal(10,4) 单价");
        assertTrue(agents.contains("2026-12-09-money-precision.sql"),
                "AGENTS.md 的全新库执行顺序没列精度收敛脚本，新库跑完仍是旧精度");

        String design = read(repo.resolve("docs/database-design.md"));
        assertFalse(design.contains("精度不统一"),
                "docs/database-design.md 还留着「精度不统一」的自述，口径已经定稿");
        assertTrue(design.contains(PRICE_SPEC) && design.contains(AMOUNT_SPEC) && design.contains(QUANTITY_SPEC),
                "docs/database-design.md 要完整写出三类口径与统计量例外");
    }

    // ---------------------------------------------------------------- 断言工具

    private void assertColumnSpec(String spec, String label, Predicate<String> classifier) {
        List<String> violations = new ArrayList<>();
        columnTypes().forEach((column, actual) -> {
            if (DERIVED_COLUMNS.containsKey(column) || !classifier.test(column)) {
                return;
            }
            if (!spec.equals(actual)) {
                violations.add(column + " = " + actual);
            }
        });
        assertTrue(violations.isEmpty(), label + "列必须统一为 " + spec + ":\n" + String.join("\n", violations));
    }

    /** 列名与驼峰字段名共用一套后缀判定 */
    private static String leaf(String columnOrField) {
        int dot = columnOrField.lastIndexOf('.');
        return (dot < 0 ? columnOrField : columnOrField.substring(dot + 1)).toLowerCase().replace("_", "");
    }

    private boolean isPrice(String columnOrField) {
        String name = leaf(columnOrField);
        return name.endsWith("price") || name.endsWith("cost") || name.endsWith("costunit");
    }

    private boolean isAmount(String columnOrField) {
        if (isPrice(columnOrField)) {
            return false;
        }
        String name = leaf(columnOrField);
        return name.endsWith("amount") || name.endsWith("subtotal");
    }

    private boolean isQuantity(String columnOrField) {
        String name = leaf(columnOrField);
        return !isPrice(columnOrField) && !isAmount(columnOrField)
                && (name.endsWith("qty") || name.endsWith("quantity"));
    }

    /** 优先按描述点名的列归类，点不出列名时退回关键词；两类都点不出就不参与口径 */
    private String specDescribedBy(String line, int mentionStart) {
        String before = line.substring(0, mentionStart);
        Matcher identifiers = IDENTIFIER.matcher(before);
        String named = null;
        while (identifiers.find()) {
            named = identifiers.group();
        }
        if (named != null) {
            if (isPrice(named)) {
                return PRICE_SPEC;
            }
            if (isAmount(named)) {
                return AMOUNT_SPEC;
            }
            if (isQuantity(named)) {
                return QUANTITY_SPEC;
            }
        }
        String lower = line.toLowerCase();
        if (lower.contains("price") || lower.contains("cost") || lower.contains("单价") || lower.contains("成本")) {
            return PRICE_SPEC;
        }
        if (lower.contains("amount") || lower.contains("subtotal") || lower.contains("金额") || lower.contains("小计")) {
            return AMOUNT_SPEC;
        }
        if (lower.contains("qty") || lower.contains("quantity") || lower.contains("数量")) {
            return QUANTITY_SPEC;
        }
        return null;
    }

    private Map<String, Integer> scaleConstants() {
        Map<String, Integer> scales = new TreeMap<>();
        for (Path file : files(mainRoot(), ".java")) {
            Matcher matcher = SCALE_CONST.matcher(read(file));
            while (matcher.find()) {
                scales.putIfAbsent(matcher.group(1), Integer.parseInt(matcher.group(2)));
            }
        }
        return scales;
    }

    private String fieldDeclaredWithin(List<String> lines, int annotationIndex) {
        int limit = Math.min(lines.size(), annotationIndex + 6);
        for (int i = annotationIndex + 1; i < limit; i++) {
            Matcher field = FIELD_DECL.matcher(lines.get(i));
            if (field.find()) {
                return field.group(1);
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- 迁移解析

    /** 基线在前、日期脚本按文件名排序在后，同名列以最后一次定义为准 */
    private Map<String, String> columnTypes() {
        if (parsedTypes != null) {
            return parsedTypes;
        }
        Path baseline = sqlDir().resolve("supply_chain.sql");
        List<Path> migrations = new ArrayList<>(files(sqlDir(), ".sql"));
        migrations.sort(Comparator.comparing(path -> baseline.equals(path) ? "" : path.getFileName().toString()));

        Map<String, String> types = new TreeMap<>();
        for (Path file : migrations) {
            String table = null;
            for (String raw : read(file).split("\r?\n")) {
                String line = raw.strip();
                if (line.isEmpty() || line.startsWith("--")) {
                    continue;
                }
                Matcher head = TABLE_HEAD.matcher(line);
                if (head.find()) {
                    table = head.group(1);
                }
                Matcher inline = INLINE_ALTER.matcher(line);
                while (inline.find()) {
                    types.put(inline.group(1) + "." + inline.group(2), type(inline, 2));
                }
                Matcher clause = ALTER_CLAUSE.matcher(line);
                if (clause.find() && table != null) {
                    types.put(table + "." + clause.group(1), type(clause, 1));
                }
                Matcher definition = COLUMN_DEF.matcher(line);
                if (definition.find() && table != null) {
                    types.put(table + "." + definition.group(1), type(definition, 1));
                }
            }
        }
        parsedTypes = types;
        return types;
    }

    /** 精度在匹配组的 offset+1 / offset+2 位 */
    private static String type(Matcher matcher, int offset) {
        return "decimal(" + matcher.group(offset + 1) + "," + matcher.group(offset + 2) + ")";
    }

    // ---------------------------------------------------------------- 路径与读取

    private Path sqlDir() {
        Path local = Path.of("sql");
        if (Files.isDirectory(local)) {
            return local;
        }
        Path fromRepoRoot = Path.of("supply-chain-backend/sql");
        assertTrue(Files.isDirectory(fromRepoRoot), "静态门禁需能定位到 supply-chain-backend/sql");
        return fromRepoRoot;
    }

    private Path mainRoot() {
        Path direct = Path.of("src/main");
        if (Files.isDirectory(direct)) {
            return direct;
        }
        Path fromRepoRoot = Path.of("supply-chain-backend/src/main");
        assertTrue(Files.isDirectory(fromRepoRoot), "静态门禁需以 supply-chain-backend 为工作目录运行");
        return fromRepoRoot;
    }

    private Path repoRoot() {
        Path repo = sqlDir().toAbsolutePath().normalize().getParent().getParent();
        assertTrue(Files.isRegularFile(repo.resolve("AGENTS.md")), "静态门禁需能定位到仓库根目录的 AGENTS.md");
        return repo;
    }

    private List<Path> files(Path root, String... suffixes) {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.walk(root)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        String name = p.getFileName().toString();
                        for (String suffix : suffixes) {
                            if (name.endsWith(suffix)) {
                                return true;
                            }
                        }
                        return false;
                    })
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String relativize(Path file) {
        return file.toString().replace('\\', '/');
    }
}
