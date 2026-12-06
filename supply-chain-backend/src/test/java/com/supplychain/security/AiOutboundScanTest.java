package com.supplychain.security;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.ai.AiPromptCatalog;
import com.supplychain.common.ai.AiTaskType;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.bind.annotation.RequestMapping;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 出网与出参面扫描（AGENTS「出网前与入站后都要扫」里可静态判定的那半）。
 * 运行期脱敏由 AiDataSanitizerTest 覆盖，这里守的是人会直接写进仓库的东西：
 * 硬编码密钥、没有专属提示词的环节、以及把模型自由文本带到门店端与供应商端的出参类。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
class AiOutboundScanTest {

    /** OpenAI 风格密钥与云厂商 AK：出现即说明有人把口令写进了源码 */
    private static final Pattern KEY_LITERAL = Pattern.compile("(?i)\\b(sk-[A-Za-z0-9_-]{16,}|AKIA[0-9A-Z]{16})");

    /** 提示词样本里不许出现可用的手机号或身份证，避免真实数据被当成示例提交 */
    private static final Pattern PII_SAMPLE =
            Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)|\\b\\d{17}[0-9Xx]\\b");

    /** 模型自由文本理由只允许下发到管理端 */
    private static final List<String> FREE_TEXT_FIELDS = List.of("rationale", "aiRationale", "reasonText");

    /** 类级 @RequestMapping 是文件里第一个出现的映射注解，方法级用的是 @GetMapping 等派生注解 */
    private static final Pattern CLASS_REQUEST_MAPPING = Pattern.compile("@RequestMapping\\(\\s*\"([^\"]+)\"");

    /** 菜单种子里只有 UPDATE 语句的 component 是具名列，INSERT 的是位置值，不在此解析 */
    private static final Pattern MENU_COMPONENTS = Pattern.compile("component\\s*=\\s*'([^']*)'");

    private static final Pattern MENU_PERMISSION = Pattern.compile("permission\\s*=\\s*'(system:ai:[A-Za-z]+)'");

    /** 页面里的按钮权限写成 v-permission="'system:ai:edit'" */
    private static final Pattern AI_PERMISSION_LITERAL = Pattern.compile("system:ai:[A-Za-z]+");

    private final AiPromptCatalog promptCatalog = new AiPromptCatalog();

    @Test
    void mainSourcesAndResourcesMustNotCarryKeyLiterals() {
        List<String> hits = new ArrayList<>();
        for (Path file : files(mainRoot(), ".java", ".yml", ".xml", ".txt", ".sql")) {
            if (KEY_LITERAL.matcher(read(file)).find()) {
                hits.add(relativize(file));
            }
        }
        assertTrue(hits.isEmpty(), "源码或资源里出现密钥形态的字面量:\n" + String.join("\n", hits));
    }

    @Test
    void everyLlmTaskMustOwnItsPromptFile() throws IOException {
        String fallback = prompt("_default");
        List<String> violations = new ArrayList<>();
        for (AiTaskType task : AiTaskType.values()) {
            if (!task.isLlmUsable()) {
                continue;
            }
            String prompt = prompt(task.getCode());
            if (prompt.isBlank()) {
                violations.add(task.getCode() + " 缺少 ai/prompt/" + task.getCode() + ".txt");
            } else if (prompt.equals(fallback)) {
                violations.add(task.getCode() + " 仍在用通用骨架，业务口径没写进提示词");
            } else if (PII_SAMPLE.matcher(prompt).find()) {
                violations.add(task.getCode() + " 的提示词样本含可用手机号或证件号");
            }
            assertFalse(promptCatalog.systemPrompt(task).isBlank(), task.getCode() + " 提示词加载失败");
        }
        assertFalse(fallback.isBlank(), "_default 骨架缺失时，缺文件的环节会静默变成空提示词");
        assertTrue(violations.isEmpty(),
                "回退到通用骨架就等于让模型按通用问答回答业务问题:\n" + String.join("\n", violations));
    }

    @Test
    void storeAndSupplierEndpointsMustNotCarryFreeTextReason() {
        List<String> violations = new ArrayList<>();
        List<Class<?>> controllers = controllersUnder("store", "supplier");
        for (Class<?> controller : controllers) {
            for (Method method : controller.getDeclaredMethods()) {
                Class<?> payload = unwrap(method.getGenericReturnType());
                if (payload == null || payload.getName().startsWith("java.")) {
                    continue;
                }
                // 只看直接出参类的字段：两端的出参都是平铺 DTO，嵌套列表元素里的字段不在这一条的射程内，
                // 真要把草稿嵌进子对象，靠的是「两端出参类不定义该字段」这条约定而不是这个扫描
                for (Field field : payload.getDeclaredFields()) {
                    if (FREE_TEXT_FIELDS.contains(field.getName())) {
                        violations.add(controller.getSimpleName() + "#" + method.getName()
                                + " -> " + payload.getSimpleName() + "." + field.getName());
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "门店端与供应商端出参类不得定义模型生成的自由文本字段:\n" + String.join("\n", violations));
    }

    /**
     * 两端入口只收在 entrances 一处：门店/供应商 Token 调不动 /api/admin/**，
     * 所以既不能复用挂 system:ai:view 的配置接口，也不能给两端开任何模型写接口。
     */
    @Test
    void storeAndSupplierMustExposeEntrancesOnly() {
        List<String> violations = new ArrayList<>();
        for (Class<?> controller : controllersUnder("store", "supplier")) {
            if (!controller.getSimpleName().contains("Ai")) {
                continue;
            }
            for (Method method : controller.getDeclaredMethods()) {
                String path = mappingPath(controller, method);
                if (path != null && !path.endsWith("/entrances")) {
                    violations.add(controller.getSimpleName() + "#" + method.getName() + " -> " + path);
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "门店端与供应商端不开放模型配置入口，只允许 entrances:\n" + String.join("\n", violations));
    }

    @Test
    void aiConfigKeysMustBeSeededByMigration() {
        Path migration = migrationFile("2026-12-04-ai-foundation.sql");
        assertTrue(Files.exists(migration), "缺少 AI 基座迁移脚本: " + relativize(migration));
        String sql = read(migration);
        assertTrue(seeded(sql, "'ai_global_enabled'"), "总开关键未随迁移落库，读取侧只能永远按未启用处理");
        assertTrue(seeded(sql, "'ai_llm_disabled_tasks'"), "环节级收紧键未随迁移落库");
        assertTrue(seeded(sql, "'system:ai:view'"), "AI 管理页权限码未在菜单种子里登记");
    }

    /** 脚本头部的说明注释里也写了这些键名，只按整段子串判会在种子被注释掉时空过 */
    private boolean seeded(String sql, String literal) {
        return sql.lines()
                .map(String::strip)
                .filter(line -> !line.startsWith("--"))
                .anyMatch(line -> line.contains(literal));
    }

    private Path migrationFile(String name) {
        Path local = Path.of("sql").resolve(name);
        return Files.exists(local) ? local : Path.of("supply-chain-backend/sql").resolve(name);
    }

    /**
     * entrances 只要登录态：挂上功能权限后，采购员有 inquiry:award 却没有 system:ai:view，
     * 表现就是「开关开着、按钮一个都不出现」，比报错更难排查。
     */
    @Test
    void entrancesMustNotRequireFeaturePermission() {
        List<String> violations = new ArrayList<>();
        List<String> entrances = new ArrayList<>();
        for (Class<?> controller : aiControllers()) {
            for (Method method : controller.getDeclaredMethods()) {
                String path = mappingPath(controller, method);
                if (path == null) {
                    continue;
                }
                boolean guarded = AnnotatedElementUtils.hasAnnotation(method, SaCheckPermission.class)
                        || AnnotatedElementUtils.hasAnnotation(controller, SaCheckPermission.class);
                if (path.endsWith("/entrances")) {
                    entrances.add(path);
                    if (guarded) {
                        violations.add(path + " 挂了功能权限，无配置权限的业务角色只会看不见按钮而不是收到 403");
                    }
                }
                if (path.endsWith("/settings") && !guarded) {
                    violations.add(path + " 未挂任何功能权限，任何人都能读写 AI 配置状态");
                }
            }
        }
        Collections.sort(entrances);
        assertEquals(List.of("/api/admin/ai/entrances", "/api/store/ai/entrances",
                        "/api/supplier/ai/entrances"), entrances,
                "每端一个 entrances 且只在各自前缀下，前端 composable 才收得住");
        assertTrue(violations.isEmpty(),
                "AI 状态接口的门禁位置不对:\n" + String.join("\n", violations));
    }

    /**
     * 按基路径而不是类名定位：三端 Controller 命名并不齐（管理端叫 AiAdminController，
     * 两端叫 StoreAiController），用类名后缀过滤会静默漏掉管理端那个，门禁只剩下两端。
     */
    private List<Class<?>> aiControllers() {
        List<Class<?>> controllers = new ArrayList<>();
        Path root = mainRoot().resolve("java/com/supplychain/module");
        for (Path file : files(root, ".java")) {
            String slashed = sourcePathOf(file);
            if (!slashed.contains("/controller/")) {
                continue;
            }
            Matcher mapping = CLASS_REQUEST_MAPPING.matcher(read(file));
            if (mapping.find() && isAiPath(mapping.group(1))) {
                controllers.add(load(slashed.replace('/', '.')));
            }
        }
        assertEquals(5, controllers.size(),
                "AI 接口应集中在五控制器（管理端状态 + 调用记录 + 模型管理 + 两端入口），实际: "
                + controllers.stream().map(Class::getSimpleName).toList());
        return controllers;
    }

    private boolean isAiPath(String basePath) {
        return basePath.endsWith("/ai") || basePath.contains("/ai/");
    }

    /**
     * 管理端路由由后端菜单动态生成，component 值找不到对应 vue 时接口全对、构建全绿，
     * 只有管理员点进菜单才看到空白页。
     */
    @Test
    void aiMenuComponentMustHaveAdminPage() {
        List<String> migrations =
                List.of("2026-12-04-ai-foundation.sql", "2026-12-06-ai-task-log-menu.sql");
        Set<String> components = new TreeSet<>();
        List<String> missing = new ArrayList<>();
        for (String name : migrations) {
            Matcher matcher = MENU_COMPONENTS.matcher(read(migrationFile(name)));
            while (matcher.find()) {
                String component = matcher.group(1);
                if (component.isBlank()) {
                    continue;
                }
                components.add(component);
                if (!Files.isRegularFile(adminSrc().resolve("views/" + component + ".vue"))) {
                    missing.add(name + " -> " + component);
                }
            }
        }
        assertTrue(missing.isEmpty(), "菜单 component 没有对应的管理端页面，点进去是空白: " + missing);
        assertEquals(Set.of("system/ai", "system/ai-logs"), components,
                "菜单种子的 component 口径变了，门禁要一起改");
    }

    private Path adminSrc() {
        Path local = Path.of("../supply-chain-admin/src");
        if (Files.isDirectory(local)) {
            return local;
        }
        Path fromRepoRoot = Path.of("supply-chain-admin/src");
        assertTrue(Files.isDirectory(fromRepoRoot), "静态门禁需能定位到 supply-chain-admin 目录");
        return fromRepoRoot;
    }

    /**
     * AI 动作码三向核对：后端注解、菜单种子、前端 v-permission 任一处漂移，
     * 表现都是「按钮显示了点着 403」或「有权限却看不见按钮」，只能静态挡住。
     */
    @Test
    void aiPermissionCodesMustMatchMenuSeedAndPage() {
        Set<String> fromCode = new TreeSet<>();
        for (Class<?> controller : aiControllers()) {
            collectPermissions(controller, fromCode);
            for (Method method : controller.getDeclaredMethods()) {
                collectPermissions(method, fromCode);
            }
        }

        Set<String> fromSeed = new TreeSet<>();
        Matcher seed = MENU_PERMISSION.matcher(read(migrationFile("2026-12-04-ai-foundation.sql")));
        while (seed.find()) {
            fromSeed.add(seed.group(1));
        }
        assertEquals(fromSeed, fromCode, "后端注解与菜单种子的动作码不一致");

        Path page = adminSrc().resolve("views/system/ai.vue");
        assertTrue(Files.isRegularFile(page), "AI 管理页缺失，按钮权限只能核对到后端与种子两向");
        Set<String> used = new TreeSet<>();
        Matcher matcher = AI_PERMISSION_LITERAL.matcher(read(page));
        while (matcher.find()) {
            used.add(matcher.group());
        }
        assertTrue(fromSeed.containsAll(used),
                "页面用了种子里没登记的按钮权限，点了只会 403: " + used);
    }

    private void collectPermissions(java.lang.reflect.AnnotatedElement element, Set<String> target) {
        SaCheckPermission annotation = AnnotatedElementUtils.findMergedAnnotation(element, SaCheckPermission.class);
        if (annotation != null) {
            target.addAll(List.of(annotation.value()));
        }
    }

    private String prompt(String code) throws IOException {
        ClassPathResource resource = new ClassPathResource("ai/prompt/" + code + ".txt");
        if (!resource.exists()) {
            return "";
        }
        try (InputStream in = resource.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        }
    }

    /** 只取 Result<T> / Result<PageResult<T>> 里的数据类，容器本身不在检查范围 */
    private Class<?> unwrap(Type type) {
        if (type instanceof ParameterizedType parameterized) {
            Type inner = parameterized.getActualTypeArguments()[0];
            return unwrap(inner);
        }
        return type instanceof Class ? (Class<?>) type : null;
    }

    private List<Class<?>> controllersUnder(String... leafPackages) {
        Path moduleRoot = mainRoot().resolve("java/com/supplychain/module");
        List<Class<?>> controllers = new ArrayList<>();
        for (Path file : files(moduleRoot, ".java")) {
            String slashed = sourcePathOf(file);
            for (String leaf : leafPackages) {
                if (slashed.contains("/controller/" + leaf + "/")) {
                    controllers.add(load(slashed.replace('/', '.')));
                }
            }
        }
        assertFalse(controllers.isEmpty(), "未扫描到门店端或供应商端 Controller，测试类路径异常");
        return controllers;
    }

    /** 相对 src/main/java 的包路径（斜杠形式、去掉 .java 后缀） */
    private String sourcePathOf(Path file) {
        Path base = mainRoot().resolve("java");
        return base.relativize(file).toString().replace('\\', '/').replace(".java", "");
    }

    private Class<?> load(String className) {
        try {
            return Class.forName(className, false, getClass().getClassLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("Controller 类加载失败: " + className, e);
        }
    }

    private String mappingPath(Class<?> controller, Method method) {
        RequestMapping classMapping = AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class);
        RequestMapping methodMapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
        if (classMapping == null || classMapping.path().length == 0
                || methodMapping == null || methodMapping.path().length == 0) {
            return null;
        }
        return classMapping.path()[0] + methodMapping.path()[0];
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

    private Path mainRoot() {
        Path direct = Path.of("src/main");
        if (Files.isDirectory(direct)) {
            return direct;
        }
        Path fromRepoRoot = Path.of("supply-chain-backend/src/main");
        assertTrue(Files.isDirectory(fromRepoRoot), "静态门禁需以 supply-chain-backend 为工作目录运行");
        return fromRepoRoot;
    }

    private String relativize(Path file) {
        return file.toString().replace('\\', '/');
    }
}
