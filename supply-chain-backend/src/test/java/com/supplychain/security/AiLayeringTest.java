package com.supplychain.security;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AI 分层红线：common/ai 不认识业务模块，业务模块只认登记过的入口类型，
 * 且只有 module.system 能看到选模与记账细节。这条只能靠构建期扫源码来守——
 * 一旦某个业务 Service 直接持了 HttpClient 或自己去读密文，密钥外泄与超时拖垮事务就都没了拦点。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
class AiLayeringTest {

    /** common/ai 唯一允许反向依赖的业务包 */
    private static final String ALLOWED_BUSINESS_PACKAGE = "com.supplychain.module.system";

    /** 包改名或从错误的目录跑测试会让扫描目录为空、三条门禁同时变成空过，所以要钉住文件数下限 */
    private static final int COMMON_AI_FILES = 25;
    private static final int WHOLE_SOURCE_TREE_FILES = 300;

    /** 业务模块可以引用的 common/ai 类型：网关入口 + 契约值对象 + 回写与串联的两个入口 + 图片预处理 + 采纳效果探针 */
    private static final Set<String> ALLOWED_AI_TYPES = Set.of(
            "AiGateway", "AiTaskType", "AiEnd", "AiCallRequest", "AiCallResult",
            "AiSanitized", "AiErrorCode", "AiTaskDispatcher", "AiTrigger",
            "AiAdoptionSupport", "AiDraftPipeline", "AiDraftJob", "AiBizType", "AiImageSupport", "AiPdfSupport",
            "AdoptionEvidenceProbe", "AdoptionEvidence");

    @Test
    void commonAiMustNotReachIntoBusinessModules() {
        List<Path> files = sourcesUnder("com/supplychain/common/ai", COMMON_AI_FILES);
        List<String> violations = new ArrayList<>();
        for (Path file : files) {
            for (String imported : imports(file)) {
                if (imported.startsWith("com.supplychain.module.")
                        && !imported.startsWith(ALLOWED_BUSINESS_PACKAGE)) {
                    violations.add(relativize(file) + " -> " + imported);
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "common/ai 只能依赖 module.system，越界引用:\n" + String.join("\n", violations));
    }

    @Test
    void onlyJdkHttpClientInsideCommonAi() {
        List<Path> all = sourcesUnder("com/supplychain", WHOLE_SOURCE_TREE_FILES);
        List<String> violations = new ArrayList<>();
        for (Path file : all) {
            if (relativize(file).startsWith("com/supplychain/common/ai/")) {
                continue;
            }
            if (read(file).contains("java.net.http.")) {
                violations.add(relativize(file));
            }
        }
        assertTrue(violations.isEmpty(),
                "模型调用只能收在 common/ai，业务侧不得自建 HTTP 客户端:\n" + String.join("\n", violations));
        // 反过来也要成立：出口确实落在 common/ai 里，否则上面那条只是在扫一堆没有 HttpClient 的文件
        assertTrue(all.stream().filter(f -> relativize(f).startsWith("com/supplychain/common/ai/"))
                        .anyMatch(f -> read(f).contains("java.net.http.HttpClient")),
                "唯一传输实现要在 common/ai 内，JdkAiClient 被搬走时这条要一起失败");
    }

    @Test
    void transportAndCipherDetailsMustStayInsideCommonAi() {
        List<String> violations = new ArrayList<>();
        for (Path file : sourcesUnder("com/supplychain", WHOLE_SOURCE_TREE_FILES)) {
            String path = relativize(file);
            if (path.startsWith("com/supplychain/common/ai/") || path.startsWith("com/supplychain/module/system/")) {
                continue;
            }
            for (String imported : imports(file)) {
                if (!imported.startsWith("com.supplychain.common.ai.")) {
                    continue;
                }
                String type = imported.substring(imported.lastIndexOf('.') + 1);
                if (!ALLOWED_AI_TYPES.contains(type)) {
                    violations.add(path + " -> " + type);
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "module.system 之外只能用 AiGateway 等登记过的入口类型:\n" + String.join("\n", violations));
    }

    @Test
    void gatewayMustRemainTheSingleOutboundEntry() {
        List<Path> files = sourcesUnder("com/supplychain", WHOLE_SOURCE_TREE_FILES);
        assertEquals(1, count(files, "AiGateway.java"), "AiGateway 必须唯一");
        assertEquals(1, count(files, "JdkAiClient.java"), "HTTP 传输实现必须唯一");
        assertTrue(files.stream().noneMatch(f -> relativize(f).startsWith("com/supplychain/module/ai/")),
                "不得另起 module/ai 包绕开 common/ai");
    }

    /**
     * 采纳效果指标只认探针：把询价/采购/销售的 Mapper 直接注进指标 Service，
     * 报表层就和三个业务模块焊死，而指标 SQL 恰是最没人回头验的一类代码。
     * 拦的是「module.system 之外的任何业务包」而不是只带 Mapper 后缀的名字——entity 同样是表映射，
     * 按类名筛会让「引业务 entity 再在内存里算」这条路合规地绕过去。
     */
    @Test
    void adoptionMetricsReachBusinessFactsOnlyThroughProbes() {
        Path service = sourceRoot()
                .resolve("com/supplychain/module/system/service/impl/AiAdoptionMetricServiceImpl.java");
        assertTrue(Files.exists(service), "指标实现类改名或搬走时这条门禁会空过");
        List<String> imports = imports(service);
        assertTrue(imports.contains("com.supplychain.common.ai.AdoptionEvidenceProbe"),
                "既成事实要靠探针回查，探针被摘掉时这条要一起失败");
        List<String> violations = imports.stream()
                .filter(i -> i.startsWith("com.supplychain.module."))
                .filter(i -> !i.startsWith(ALLOWED_BUSINESS_PACKAGE))
                .toList();
        assertTrue(violations.isEmpty(),
                "采纳效果统计不得直接引用业务 Mapper 与业务表对象:\n" + String.join("\n", violations));
    }

    private long count(List<Path> files, String fileName) {
        return files.stream().filter(f -> f.getFileName().toString().equals(fileName)).count();
    }

    private List<String> imports(Path file) {
        List<String> imports = new ArrayList<>();
        for (String line : read(file).split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("import ") && trimmed.contains("com.supplychain.")) {
                imports.add(trimmed.substring("import ".length())
                        .replace(";", "").trim());
            }
        }
        return imports;
    }

    private String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private List<Path> sourcesUnder(String packagePath, int atLeast) {
        Path root = sourceRoot().resolve(packagePath);
        assertTrue(Files.isDirectory(root), "扫描目录缺失：" + packagePath + "，包改名后这条门禁会空过");
        List<Path> files;
        try (Stream<Path> stream = Files.walk(root)) {
            files = stream.filter(p -> p.toString().endsWith(".java")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        assertTrue(files.size() >= atLeast,
                "扫描到 " + files.size() + " 个源文件，少于预期的 " + atLeast + " 个，判定范围已失效");
        return files;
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

    private String relativize(Path file) {
        return file.toString().replace('\\', '/').replace(sourceRoot().toString().replace('\\', '/') + "/", "");
    }
}
