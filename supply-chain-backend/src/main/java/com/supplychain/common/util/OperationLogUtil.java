package com.supplychain.common.util;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.system.entity.SysLog;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.system.service.SysLogService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;

import java.time.LocalDateTime;

/**
 * 操作日志工具类
 * 提供便捷的方法记录操作日志
 *
 * 使用示例：
 * <pre>
 * {@code
 * // 简单用法
 * OperationLogUtil.log("用户管理", "新增", "创建用户: admin");
 *
 * // 详细用法
 * OperationLogUtil.log("用户管理", "修改", "修改用户信息", businessId, true);
 * }
 * </pre>
 *
 * @author supply-chain
 * @since 2026-05-18
 */
@Slf4j
@Component
public class OperationLogUtil {
    
    /** 日志服务实例，通过 setter 注入到静态字段，供静态方法内部使用 */
    private static SysLogService sysLogService;
    
    /**
     * 注入日志服务，静态方法无法直接依赖注入，故在此转存到静态字段
     *
     * @param service 日志服务
     */
    @Autowired
    public void setSysLogService(SysLogService service) {
        sysLogService = service;
    }
    
    /**
     * 记录操作日志（简化版）
     *
     * @param module 模块名称
     * @param operationType 操作类型
     * @param content 操作内容
     */
    public static void log(String module, String operationType, String content) {
        log(module, operationType, content, null, true);
    }
    
    /**
     * 记录操作日志（完整版）
     *
     * @param module 模块名称
     * @param operationType 操作类型
     * @param content 操作内容
     * @param businessId 关联业务ID
     * @param success 是否成功
     */
    public static void log(String module, String operationType, String content, Long businessId, boolean success) {
        try {
            SysLog sysLog = new SysLog();
            
            // 设置操作人信息
            Long userId = LoginUserUtil.getUserId();
            String username = getUsernameFromSession();
            String source = LoginUserUtil.getSource();
            sysLog.setOperatorId(userId);
            sysLog.setOperatorName(username != null ? username : "未知用户");
            sysLog.setSource(source);
            
            // 设置基本信息
            sysLog.setModule(module);
            sysLog.setOperationType(operationType);
            sysLog.setOperationContent(content);
            sysLog.setBusinessId(businessId);
            sysLog.setResult(success ? StatusEnum.SuccessStatus.SUCCESS.getValue() : StatusEnum.SuccessStatus.FAIL.getValue());
            sysLog.setOperationTime(LocalDateTime.now());
            
            // 获取 IP
            try {
                HttpServletRequest request = getRequest();
                if (request != null) {
                    sysLog.setIp(getClientIp(request));
                }
            } catch (Exception e) {
                log.warn("[操作日志] 获取IP失败", e);
            }
            
            // 异步保存
            if (sysLogService != null) {
                sysLogService.saveAsync(sysLog);
            } else {
                log.warn("[操作日志] SysLogService 未注入，无法保存日志");
            }
            
        } catch (Exception e) {
            log.error("[操作日志] 记录日志失败", e);
        }
    }
    
    /**
     * 记录成功操作日志
     *
     * @param module 模块名称
     * @param operationType 操作类型
     * @param content 操作内容
     */
    public static void logSuccess(String module, String operationType, String content) {
        log(module, operationType, content, null, true);
    }
    
    /**
     * 记录失败操作日志
     *
     * @param module 模块名称
     * @param operationType 操作类型
     * @param content 操作内容
     */
    public static void logError(String module, String operationType, String content) {
        log(module, operationType, content, null, false);
    }
    
    /**
     * 记录成功操作日志（带业务ID）
     *
     * @param module 模块名称
     * @param operationType 操作类型
     * @param content 操作内容
     * @param businessId 业务ID
     */
    public static void logSuccess(String module, String operationType, String content, Long businessId) {
        log(module, operationType, content, businessId, true);
    }
    
    /**
     * 记录失败操作日志（带业务ID）
     *
     * @param module 模块名称
     * @param operationType 操作类型
     * @param content 操作内容
     * @param businessId 业务ID
     */
    public static void logError(String module, String operationType, String content, Long businessId) {
        log(module, operationType, content, businessId, false);
    }
    
    /**
     * 从 Session 中获取当前用户名
     */
    private static String getUsernameFromSession() {
        try {
            SysUser user = LoginUserUtil.getUser();
            return user != null ? user.getUsername() : null;
        } catch (Exception e) {
            log.warn("[操作日志] 获取用户名失败", e);
            return null;
        }
    }
    
    /**
     * 获取客户端真实IP
     * 考虑反向代理、负载均衡等场景
     *
     * @param request HTTP请求对象
     * @return 客户端IP地址
     */
    private static String getClientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("Proxy-Client-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("WL-Proxy-Client-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        
        // 对于通过多个代理的情况，第一个IP为客户端真实IP
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        
        return ip;
    }
    
    /**
     * 获取 HTTP 请求对象
     */
    private static HttpServletRequest getRequest() {
        try {
            return ((org.springframework.web.context.request.ServletRequestAttributes) 
                RequestContextHolder.getRequestAttributes()).getRequest();
        } catch (Exception e) {
            return null;
        }
    }
}
