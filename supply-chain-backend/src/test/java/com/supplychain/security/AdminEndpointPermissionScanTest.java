package com.supplychain.security;

import cn.dev33.satoken.annotation.SaCheckPermission;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 管理端写接口必须声明 @SaCheckPermission，遗漏时构建失败。
 *
 * @author supply-chain
 * @since 2026-11-05
 */
class AdminEndpointPermissionScanTest {

    /** 明确允许不挂功能权限的管理端接口：登录态自身操作与跨页面共用的上传能力 */
    private static final Set<String> ALLOWLIST = Set.of(
            "AuthController#login",
            "AuthController#logout",
            "AuthController#changePassword",
            "FIleUpLoadController#upload"
    );

    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "DELETE", "PATCH");

    /** AI 侧允许的权限码：写 ai_task_log、改 sys_config、带模型密钥的接口都只能挂这三个 */
    private static final Set<String> AI_PERMISSION_CODES = Set.of(
            "system:ai:view", "system:ai:edit", "system:ai:test");

    @Test
    void adminWriteEndpointsMustDeclarePermission() throws Exception {
        List<Class<?>> controllers = scanRestControllers();
        long adminControllerCount = controllers.stream().filter(this::isAdminController).count();
        assertFalse(controllers.isEmpty(), "未扫描到任何 Controller，测试类路径异常");
        assertTrue(adminControllerCount >= 10, "仅扫描到 " + adminControllerCount + " 个管理端 Controller，测试类路径异常");

        List<String> violations = new ArrayList<>();
        for (Class<?> controller : controllers) {
            if (!isAdminController(controller)) {
                continue;
            }
            boolean classChecked = AnnotatedElementUtils.hasAnnotation(controller, SaCheckPermission.class);
            for (Method method : controller.getDeclaredMethods()) {
                if (classChecked || !isWriteEndpoint(method)) {
                    continue;
                }
                if (AnnotatedElementUtils.hasAnnotation(method, SaCheckPermission.class)) {
                    continue;
                }
                String key = controller.getSimpleName() + "#" + method.getName();
                if (ALLOWLIST.contains(key)) {
                    continue;
                }
                violations.add(key + " (" + resolvePath(controller, method) + ")");
            }
        }
        assertTrue(violations.isEmpty(),
                "以下管理端写接口缺少 @SaCheckPermission:\n" + String.join("\n", violations));
    }

    /**
     * 上一条见到类级 @SaCheckPermission 就整类跳过，而 AiModelController 正是类级挂 view 的写法，
     * 六个写接口一条都没进扫描面。这里按方法级注解逐条核，并给数量下限：
     * 没有下限的话「一个都没扫到」和「全部合规」是同一条绿。
     */
    @Test
    void aiWriteEndpointsMustDeclareTheirOwnPermission() throws Exception {
        List<String> scanned = new ArrayList<>();
        List<String> violations = new ArrayList<>();
        for (Class<?> controller : scanRestControllers()) {
            if (!isAdminController(controller) || !underPath(controller, "/api/admin/ai")) {
                continue;
            }
            for (Method method : controller.getDeclaredMethods()) {
                if (!isWriteEndpoint(method)) {
                    continue;
                }
                String key = controller.getSimpleName() + "#" + method.getName();
                scanned.add(key + " " + resolvePath(controller, method));
                SaCheckPermission declared =
                        AnnotatedElementUtils.findMergedAnnotation(method, SaCheckPermission.class);
                if (declared == null) {
                    violations.add(key + " 没有方法级 @SaCheckPermission");
                } else if (Arrays.stream(declared.value()).noneMatch(AI_PERMISSION_CODES::contains)) {
                    violations.add(key + " 挂的不是 AI 权限码: " + Arrays.toString(declared.value()));
                }
            }
        }
        assertTrue(scanned.size() >= 7, "AI 写接口只扫到 " + scanned.size() + " 个（" + scanned + "），扫描面收窄了");
        assertTrue(violations.isEmpty(),
                "以下 AI 写接口的权限声明不合格:\n" + String.join("\n", violations));
    }

    /**
     * finance 三个 controller 全部挂类级 `finance:*:view`，同上一条的原因一样整类被跳过。
     * 台账的写权限一旦由查看权兜住，能看应付的人就能登记付款，所以逐条核方法级动作码。
     */
    @Test
    void financeWriteEndpointsMustDeclareTheirOwnAction() throws Exception {
        List<String> scanned = new ArrayList<>();
        List<String> violations = new ArrayList<>();
        for (Class<?> controller : scanRestControllers()) {
            if (!underPath(controller, "/api/admin/finance")) {
                continue;
            }
            for (Method method : controller.getDeclaredMethods()) {
                if (!isWriteEndpoint(method)) {
                    continue;
                }
                String key = controller.getSimpleName() + "#" + method.getName();
                scanned.add(key + " " + resolvePath(controller, method));
                SaCheckPermission declared =
                        AnnotatedElementUtils.findMergedAnnotation(method, SaCheckPermission.class);
                if (declared == null) {
                    violations.add(key + " 没有方法级 @SaCheckPermission");
                } else if (Arrays.stream(declared.value()).noneMatch(AdminEndpointPermissionScanTest::isFinanceAction)) {
                    violations.add(key + " 挂的不是 finance 的动作码: " + Arrays.toString(declared.value()));
                }
            }
        }
        assertTrue(scanned.size() >= 3,
                "finance 写接口只扫到 " + scanned.size() + " 个（" + scanned + "），扫描面收窄了");
        assertTrue(violations.isEmpty(),
                "以下 finance 写接口的权限声明不合格:\n" + String.join("\n", violations));
    }

    /** 查看权不能当写权用：付款、审核、作废都要落到具体动作码 */
    private static boolean isFinanceAction(String code) {
        return code.startsWith("finance:") && !code.endsWith(":view");
    }

    private boolean underPath(Class<?> controller, String prefix) {
        RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class);
        return mapping != null && mapping.path().length > 0 && mapping.path()[0].startsWith(prefix);
    }

    private List<Class<?>> scanRestControllers() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider provider =
                new ClassPathScanningCandidateComponentProvider(false);
        provider.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<Class<?>> controllers = new ArrayList<>();
        for (BeanDefinition definition : provider.findCandidateComponents("com.supplychain")) {
            controllers.add(Class.forName(definition.getBeanClassName()));
        }
        return controllers;
    }

    private boolean isAdminController(Class<?> controller) {
        RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class);
        if (mapping == null || mapping.path().length == 0) {
            return false;
        }
        return mapping.path()[0].startsWith("/api/admin");
    }

    private boolean isWriteEndpoint(Method method) {
        RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
        if (mapping == null) {
            return false;
        }
        for (org.springframework.web.bind.annotation.RequestMethod requestMethod : mapping.method()) {
            if (WRITE_METHODS.contains(requestMethod.name())) {
                return true;
            }
        }
        return false;
    }

    private String resolvePath(Class<?> controller, Method method) {
        RequestMapping classMapping = AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class);
        RequestMapping methodMapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
        String base = classMapping != null && classMapping.path().length > 0 ? classMapping.path()[0] : "";
        String suffix = methodMapping != null && methodMapping.path().length > 0 ? methodMapping.path()[0] : "";
        return base + suffix;
    }
}
