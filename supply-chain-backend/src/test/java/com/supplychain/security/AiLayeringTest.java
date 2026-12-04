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
 * AI 分层红线（ai-integration-plan §10）：common/ai 不认识任何业务模块，
 * 业务模块只认 AiGateway 一个入口。这条只能靠构建期扫源码来守——
 * 一旦某个业务 Service 直接持了 HttpClient 或自己去读密文，密钥外泄与超时拖垮事务就都没了拦点。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
class AiLayeringTest {

    /** common/ai 唯一允许反向依赖的业务包 */
    private static final String ALLOWED_BUSINESS_PACKAGE = "com.supplychain.module.system";

    /** 业务模块可以引用的 common/ai 类型：网关入口 + 契约值对象 + 回写与串联的两个入口 */
    private static final Set<String> ALLOWED_AI_TYPES = Set.of(
            "AiGateway", "AiTaskType", "AiEnd", "AiCallRequest", "AiCallResult",
            "AiSanitized", "AiErrorCode", "AiTaskDispatcher", "AiTrigger",
            "AiAdoptionSupport", "AiDraftPipeline", "AiDraftJob", "AiBizType");

    @Test
    void commonAiMustNotReachIntoBusinessModules() {
        List<String> violations = new ArrayList<>();
        for (Path file : sourcesUnder("com/supplychain/common/ai")) {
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
        List<String> violations = new ArrayList<>();
        for (Path file : sourcesUnder("com/supplychain")) {
            if (relativize(file).startsWith("com/supplychain/common/ai/")) {
                continue;
            }
            for (String imported : imports(file)) {
                if (imported.startsWith("java.net.http.")) {
                    violations.add(relativize(file) + " -> " + imported);
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "外呼只能收在 common/ai，业务侧不得自建 HTTP 客户端:\n" + String.join("\n", violations));
    }

    @Test
    void transportAndCipherDetailsMustStayInsideCommonAi() {
        List<String> violations = new ArrayList<>();
        for (Path file : sourcesUnder("com/supplychain")) {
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
        List<Path> files = sourcesUnder("com/supplychain");
        assertEquals(1, count(files, "AiGateway.java"), "AiGateway 必须唯一");
        assertEquals(1, count(files, "JdkAiClient.java"), "HTTP 传输实现必须唯一");
        assertTrue(files.stream().noneMatch(f -> relativize(f).startsWith("com/supplychain/module/ai/")),
                "不得另起 module/ai 包绕开 common/ai");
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

    private List<Path> sourcesUnder(String packagePath) {
        Path root = sourceRoot().resolve(packagePath);
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.walk(root)) {
            return stream.filter(p -> p.toString().endsWith(".java")).toList();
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

    private String relativize(Path file) {
        return file.toString().replace('\\', '/').replace(sourceRoot().toString().replace('\\', '/') + "/", "");
    }
}
