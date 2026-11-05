package com.supplychain.common.security;

import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.stp.StpInterface;
import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.module.system.service.PermissionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * Sa-Token 权限数据源
 * 只对管理后台账号生效，门店与供应商账号不参与后台权限判定
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StpInterfaceImpl implements StpInterface {

    private static final String ADMIN_SOURCE = "admin";
    private static final String PERMISSION_CACHE_PREFIX = "admin:permission:";
    private static final String ROLE_CACHE_PREFIX = "admin:role:";

    private final PermissionService permissionService;

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        Long userId = parseAdminUserId(loginId);
        if (userId == null) {
            return Collections.emptyList();
        }
        return cached(PERMISSION_CACHE_PREFIX, userId, () -> permissionService.getPermissionCodes(userId));
    }

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        Long userId = parseAdminUserId(loginId);
        if (userId == null) {
            return Collections.emptyList();
        }
        return cached(ROLE_CACHE_PREFIX, userId, () -> permissionService.getRoleCodes(userId));
    }

    private Long parseAdminUserId(Object loginId) {
        try {
            if (!ADMIN_SOURCE.equals(StpUtil.getTokenSession().get("source"))) {
                return null;
            }
            return Long.valueOf(String.valueOf(loginId));
        } catch (Exception e) {
            log.warn("[权限解析] 无法识别登录来源或账号ID，loginId={}", loginId);
            return null;
        }
    }

    /**
     * 同一请求内复用查询结果，避免类级与方法级注解重复查库
     */
    @SuppressWarnings("unchecked")
    private List<String> cached(String prefix, Long userId, Supplier<List<String>> loader) {
        String cacheKey = prefix + userId;
        try {
            Object value = SaHolder.getStorage().get(cacheKey);
            if (value instanceof List<?>) {
                return (List<String>) value;
            }
        } catch (Exception e) {
            // 非 Web 请求上下文没有请求存储，直接查库
        }
        List<String> result = loader.get();
        try {
            SaHolder.getStorage().set(cacheKey, result);
        } catch (Exception e) {
            // 缓存失败不影响鉴权结果
        }
        return result;
    }
}
