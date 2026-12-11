package com.supplychain.security;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 台账写入面静态门禁：ledger_entry 只有 LedgerSupport 一个写入口，且没有任何 mapper XML 直接写这张表。
 * 唯一写入口靠注释守不住——谁都能在业务 Service 里注入 Mapper 补一行 INSERT，
 * 而「分录类型 = 金额方向」「重跑不重复插」这两条不变量一旦旁落，界面上两张单据都显示自己那一笔是对的，
 * 只在月底对账时表现为差额。
 *
 * @author supply-chain
 * @since 2026-12-10
 */
class LedgerWriteAccessScanTest {

    /** 台账唯一的写入者 */
    private static final String GATEKEEPER = "com/supplychain/module/finance/support/LedgerSupport.java";

    /** 台账归 finance 模块所有：其他模块要入账只能通过 LedgerSupport，不碰 Mapper */
    private static final String OWNER_PACKAGE = "com/supplychain/module/finance/";

    private static final int WHOLE_SOURCE_TREE_FILES = 300;
    private static final int MAPPER_XML_FILES = 10;

    /** 注入 LedgerEntryMapper 的字段与构造参数，用它反查调用者而不是硬编码变量名 */
    private static final Pattern MAPPER_DECLARATION = Pattern.compile("LedgerEntryMapper\\s+(\\w+)");

    /** BaseMapper 的全部写方法：insert / update / updateById / updateWithFill / delete / deleteById */
    private static final String WRITE_METHODS = "(insert|update|delete)\\w*\\s*\\(";

    /** 任何 XML 里对台账表的写语句，含 MyBatis-Plus 之外的手写 DML */
    private static final Pattern TABLE_WRITE =
            Pattern.compile("(?i)\\b(insert\\s+into|update|delete\\s+from)\\s+`?ledger_entry`?");

    @Test
    void ledgerEntryMapperMustStayInsideFinance() {
        List<String> violations = new ArrayList<>();
        int referencing = 0;
        for (Path file : sourcesUnder("com/supplychain", WHOLE_SOURCE_TREE_FILES)) {
            String path = relativize(file);
            if (!read(file).contains("LedgerEntryMapper")) {
                continue;
            }
            referencing++;
            if (!path.startsWith(OWNER_PACKAGE)) {
                violations.add(path);
            }
        }
        assertTrue(referencing >= 4,
                "只有 " + referencing + " 个源文件引用 LedgerEntryMapper，扫描面收窄了这条判定就是空跑");
        assertTrue(violations.isEmpty(),
                "台账 Mapper 只能在 finance 模块内使用，跨模块入账请走 LedgerSupport:\n" + String.join("\n", violations));
    }

    /**
     * 读取面可以有多家，写入口只能有一个：LedgerSupport 之外的 select 是合法的，
     * insert / update / delete 就是把幂等键和符号校验搬到没人复核的地方
     */
    @Test
    void onlyLedgerSupportMayWriteTheLedger() {
        List<String> violations = new ArrayList<>();
        for (Path file : sourcesUnder("com/supplychain", WHOLE_SOURCE_TREE_FILES)) {
            String path = relativize(file);
            if (GATEKEEPER.equals(path)) {
                continue;
            }
            String source = read(file);
            Set<String> receivers = receivers(source);
            if (receivers.isEmpty()) {
                continue;
            }
            Matcher write = Pattern.compile("(?<![A-Za-z0-9_])(" + String.join("|", receivers) + ")\\s*\\.\\s*"
                    + WRITE_METHODS).matcher(source);
            while (write.find()) {
                violations.add(path + " -> " + write.group(1) + "." + write.group(2));
            }
        }
        assertTrue(violations.isEmpty(),
                "ledger_entry 的写入必须经 LedgerSupport，否则幂等键与金额方向就没人校验:\n"
                        + String.join("\n", violations));
        // 反过来要成立：拦的是真实存在的写调用，否则「一条都没扫到」和「全部合规」是同一条绿
        assertTrue(read(sourceRoot().resolve(GATEKEEPER)).contains("ledgerEntryMapper.insert("),
                "LedgerSupport 不再写台账时，本文件几条断言都会静默空过");
    }

    @Test
    void onlyLedgerSupportMayBuildALedgerRow() {
        List<String> violations = new ArrayList<>();
        for (Path file : sourcesUnder("com/supplychain", WHOLE_SOURCE_TREE_FILES)) {
            String path = relativize(file);
            if (!GATEKEEPER.equals(path) && read(file).contains("new LedgerEntry(")) {
                violations.add(path);
            }
        }
        assertTrue(violations.isEmpty(),
                "台账行的字段组装只留一处，party_type 与幂等键才不会被各自拼一份:\n"
                        + String.join("\n", violations));
    }

    /**
     * XML 侧同样不开口子：LedgerEntryMapper.xml 只有三条 select，
     * 别处的 XML 也不许绕过 Java 直接改这张表
     */
    @Test
    void noMapperXmlWritesTheLedger() {
        List<String> violations = new ArrayList<>();
        for (Path file : mapperXml()) {
            Matcher dml = TABLE_WRITE.matcher(read(file));
            while (dml.find()) {
                violations.add(relativizeResources(file) + " -> " + dml.group(1).toUpperCase());
            }
        }
        String ledgerXml = read(resourcesRoot().resolve("mapper/LedgerEntryMapper.xml"));
        for (String element : List.of("<insert", "<update", "<delete")) {
            assertFalse(ledgerXml.contains(element), "LedgerEntryMapper.xml 出现了 " + element + " 元素");
        }
        assertTrue(violations.isEmpty(),
                "台账表的 DML 不得出现在任何 mapper XML 里:\n" + String.join("\n", violations));
    }

    private Set<String> receivers(String source) {
        Set<String> names = new LinkedHashSet<>();
        Matcher declaration = MAPPER_DECLARATION.matcher(source);
        while (declaration.find()) {
            names.add(declaration.group(1));
        }
        // 接口声明行也会匹配上（"LedgerEntryMapper extends"），它不是调用者
        names.remove("extends");
        return names;
    }

    private List<Path> sourcesUnder(String packagePath, int atLeast) {
        Path root = sourceRoot().resolve(packagePath);
        assertTrue(Files.isDirectory(root), "扫描目录缺失：" + packagePath + "，包改名后这条门禁会空过");
        List<Path> files = walk(root, ".java");
        assertTrue(files.size() >= atLeast,
                "扫描到 " + files.size() + " 个源文件，少于预期的 " + atLeast + " 个，判定范围已失效");
        return files;
    }

    private List<Path> mapperXml() {
        Path root = resourcesRoot().resolve("mapper");
        assertTrue(Files.isDirectory(root), "resources/mapper 目录缺失，XML 侧的门禁会空过");
        List<Path> files = walk(root, ".xml");
        assertTrue(files.size() >= MAPPER_XML_FILES,
                "只扫到 " + files.size() + " 个 mapper XML，resources 目录可能没读全");
        return files;
    }

    private List<Path> walk(Path root, String suffix) {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(suffix))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Path sourceRoot() {
        Path direct = Path.of("src/main/java");
        if (Files.isDirectory(direct)) {
            return direct;
        }
        Path fromRepoRoot = Path.of("supply-chain-backend/src/main/java");
        assertTrue(Files.isDirectory(fromRepoRoot), "静态门禁需以 supply-chain-backend 为工作目录运行");
        return fromRepoRoot;
    }

    private Path resourcesRoot() {
        Path direct = Path.of("src/main/resources");
        if (Files.isDirectory(direct)) {
            return direct;
        }
        Path fromRepoRoot = Path.of("supply-chain-backend/src/main/resources");
        assertTrue(Files.isDirectory(fromRepoRoot), "静态门禁需以 supply-chain-backend 为工作目录运行");
        return fromRepoRoot;
    }

    private String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String relativize(Path file) {
        return strip(file, sourceRoot());
    }

    private String relativizeResources(Path file) {
        return strip(file, resourcesRoot());
    }

    private String strip(Path file, Path root) {
        return file.toString().replace('\\', '/')
                .replace(root.toString().replace('\\', '/') + "/", "");
    }
}
