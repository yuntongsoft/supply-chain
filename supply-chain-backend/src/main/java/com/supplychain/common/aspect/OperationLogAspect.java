package com.supplychain.common.aspect;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.system.entity.SysLog;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.system.service.SysLogService;
import com.supplychain.common.util.LoginUserUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.*;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.multipart.MultipartFile;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 操作日志切面
 * 自动拦截带有 @OperationLog 注解的方法，记录操作日志
 *
 * @author supply-chain
 * @since 2026-05-27
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class OperationLogAspect {
    
    /** 敏感字段，写入日志前统一脱敏 */
    private static final Pattern SENSITIVE_FIELD_PATTERN = Pattern.compile(
            "(\"(?:password|oldPassword|newPassword|confirmPassword|token|accessToken|refreshToken|secret|clientSecret)\"\\s*:\\s*)\"[^\"]*\"",
            Pattern.CASE_INSENSITIVE);
    /** 操作描述中的 SpEL 占位符 */
    private static final Pattern SPEL_PATTERN = Pattern.compile("#\\{([^}]+)}");
    private static final ExpressionParser SPEL_PARSER = new SpelExpressionParser();
    private static final DefaultParameterNameDiscoverer PARAMETER_NAME_DISCOVERER =
            new DefaultParameterNameDiscoverer();
    /** 请求属性名：方法执行前捕获的操作人信息 */
    private static final String OPERATOR_ATTR = "operationLogOperator";
    
    /** 日志服务，负责把切面采集到的操作日志异步落库 */
    private final SysLogService sysLogService;
    /** JSON 序列化器，把请求参数对象转成文本写入日志内容 */
    private final ObjectMapper objectMapper;
    
    /**
     * 定义切点：拦截所有带有 @OperationLog 注解的方法
     */
    @Pointcut("@annotation(com.supplychain.common.annotation.OperationLog)")
    public void operationLogPointcut() {
    }
    
    /**
     * 前置通知：在方法执行前记录开始时间
     */
    @Before("operationLogPointcut()")
    public void doBefore(JoinPoint joinPoint) {
        // 可以在这里记录开始时间，用于计算执行时长
        long startTime = System.currentTimeMillis();
        RequestContextHolder.currentRequestAttributes()
            .setAttribute("startTime", startTime, 0);
        // 登出会销毁会话，操作人必须在方法执行前捕获
        OperatorSnapshot operator = captureOperator();
        if (operator != null) {
            RequestContextHolder.currentRequestAttributes()
                .setAttribute(OPERATOR_ATTR, operator, 0);
        }
    }
    
    /**
     * 后置通知：在方法执行后记录日志（无论成功失败）
     */
    @AfterReturning(pointcut = "operationLogPointcut()", returning = "result")
    public void doAfterReturning(JoinPoint joinPoint, Object result) {
        saveLog(joinPoint, result, true);
    }
    
    /**
     * 异常通知：在方法抛出异常时记录日志
     */
    @AfterThrowing(pointcut = "operationLogPointcut()", throwing = "exception")
    public void doAfterThrowing(JoinPoint joinPoint, Exception exception) {
        saveLog(joinPoint, exception.getMessage(), false);
    }
    
    /**
     * 保存操作日志
     *
     * @param joinPoint 切点
     * @param result 返回结果或异常信息
     * @param success 是否成功
     */
    private void saveLog(JoinPoint joinPoint, Object result, boolean success) {
        try {
            // 获取方法签名
            MethodSignature signature = (MethodSignature) joinPoint.getSignature();
            Method method = signature.getMethod();
            
            // 获取注解信息
            OperationLog operationLog = method.getAnnotation(OperationLog.class);
            if (operationLog == null) {
                return;
            }
            
            // 创建日志对象
            SysLog sysLog = new SysLog();
            
            // 设置操作人信息（支持多端）
            OperatorSnapshot operator = currentOperator(joinPoint);
            sysLog.setOperatorId(operator.id());
            sysLog.setOperatorName(operator.name() != null ? operator.name() : "未知用户");
            sysLog.setSource(operator.source());
            
            // 设置模块和操作类型
            sysLog.setModule(operationLog.module());
            sysLog.setOperationType(operationLog.operationType());
            
            // 设置操作内容（支持 SpEL 表达式）
            String description = resolveDescription(operationLog, joinPoint);
            if (StrUtil.isNotBlank(description)) {
                sysLog.setOperationContent(description);
            } else {
                // 如果没有描述，生成默认描述
                sysLog.setOperationContent(generateDefaultDescription(joinPoint));
            }
            
            // 设置操作结果
            sysLog.setResult(success ? StatusEnum.SuccessStatus.SUCCESS.getValue() : StatusEnum.SuccessStatus.FAIL.getValue());
            
            // 设置操作时间
            sysLog.setOperationTime(LocalDateTime.now());
            
            // 获取请求信息
            jakarta.servlet.http.HttpServletRequest request = getRequest();
            if (request != null) {
                // 设置 IP
                sysLog.setIp(getClientIp(request));
                
                // 如果需要记录参数
                if (operationLog.recordParams()) {
                    String params = getParams(joinPoint, request);
                    if (StrUtil.isNotBlank(params)) {
                        sysLog.setOperationContent(sysLog.getOperationContent() + " | 参数: " + params);
                    }
                }
            }
            
            // 异步保存日志（避免影响主业务流程）
            sysLogService.saveAsync(sysLog);
            
        } catch (Exception e) {
            log.error("[操作日志] 记录日志失败", e);
        }
    }
    
    /**
     * 求值操作描述中的 SpEL 占位符，无法解析的表达式替换为空串
     */
    private String resolveDescription(OperationLog operationLog, JoinPoint joinPoint) {
        String template = operationLog.description();
        if (StrUtil.isBlank(template) || !template.contains("#{")) {
            return template;
        }
        Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
        StandardEvaluationContext context = new StandardEvaluationContext();
        String[] names = PARAMETER_NAME_DISCOVERER.getParameterNames(method);
        Object[] args = joinPoint.getArgs();
        if (names != null) {
            for (int i = 0; i < names.length; i++) {
                Object value = i < args.length ? args[i] : null;
                context.setVariable(names[i], value);
                context.setVariable("p" + i, value);
                context.setVariable("a" + i, value);
            }
        }
        Matcher matcher = SPEL_PATTERN.matcher(template);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String expression = matcher.group(1);
            String value;
            try {
                Object evaluated = SPEL_PARSER.parseExpression(expression).getValue(context);
                value = evaluated != null ? evaluated.toString() : "";
            } catch (Exception e) {
                log.debug("[操作日志] 描述表达式求值失败: {}", expression, e);
                value = "";
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /**
     * 获取操作人：优先当前登录账号，其次方法执行前的快照，最后从入参中提取账号名
     */
    private OperatorSnapshot currentOperator(JoinPoint joinPoint) {
        try {
            if (StpUtil.isLogin()) {
                return new OperatorSnapshot(StpUtil.getLoginIdAsLong(),
                        LoginUserUtil.getUsername(), LoginUserUtil.getSource());
            }
        } catch (Exception e) {
            log.debug("[操作日志] 获取当前登录人失败", e);
        }
        OperatorSnapshot snapshot = getRequestOperator();
        if (snapshot != null) {
            return snapshot;
        }
        return new OperatorSnapshot(null, getArgUsername(joinPoint), inferSource());
    }

    /**
     * 在方法执行前捕获操作人，避免登出销毁会话后丢失操作人
     */
    private OperatorSnapshot captureOperator() {
        try {
            if (!StpUtil.isLogin()) {
                return null;
            }
            return new OperatorSnapshot(StpUtil.getLoginIdAsLong(),
                    LoginUserUtil.getUsername(), LoginUserUtil.getSource());
        } catch (Exception e) {
            return null;
        }
    }

    private OperatorSnapshot getRequestOperator() {
        try {
            Object value = RequestContextHolder.currentRequestAttributes().getAttribute(OPERATOR_ATTR, 0);
            return value instanceof OperatorSnapshot snapshot ? snapshot : null;
        } catch (Exception e) {
            return null;
        }
    }

    private String getArgUsername(JoinPoint joinPoint) {
        for (Object arg : joinPoint.getArgs()) {
            if (arg == null) {
                continue;
            }
            try {
                Object value = arg.getClass().getMethod("getUsername").invoke(arg);
                if (value != null && StrUtil.isNotBlank(value.toString())) {
                    return value.toString();
                }
            } catch (Exception ignored) {
                // 该参数没有 username 字段
            }
        }
        return null;
    }

    private String inferSource() {
        jakarta.servlet.http.HttpServletRequest request = getRequest();
        if (request == null) {
            return null;
        }
        String uri = request.getRequestURI();
        if (uri.startsWith("/api/store/")) {
            return "store";
        }
        if (uri.startsWith("/api/supplier/")) {
            return "supplier";
        }
        return "admin";
    }

    private record OperatorSnapshot(Long id, String name, String source) {
    }

    /**
     * 从 Session 中获取当前用户名
     */
    private String getUsernameFromSession() {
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
    private String getClientIp(jakarta.servlet.http.HttpServletRequest request) {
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
    private jakarta.servlet.http.HttpServletRequest getRequest() {
        try {
            return ((org.springframework.web.context.request.ServletRequestAttributes) 
                RequestContextHolder.getRequestAttributes()).getRequest();
        } catch (Exception e) {
            return null;
        }
    }
    
    /**
     * 获取请求参数
     */
    private String getParams(JoinPoint joinPoint, jakarta.servlet.http.HttpServletRequest request) {
        try {
            Object[] args = joinPoint.getArgs();
            if (args == null || args.length == 0) {
                return "";
            }
            
            StringBuilder sb = new StringBuilder();
            for (Object arg : args) {
                if (arg == null) {
                    continue;
                }
                // 忽略某些类型的参数
                if (arg instanceof jakarta.servlet.http.HttpServletRequest || 
                    arg instanceof jakarta.servlet.http.HttpServletResponse ||
                    arg instanceof MultipartFile) {
                    continue;
                }
                // 转换为 JSON
                sb.append(objectMapper.writeValueAsString(arg)).append(", ");
            }
            
            if (sb.length() > 0) {
                sb.setLength(sb.length() - 2); // 去掉最后的 ", "
            }
            
            // 限制长度，避免日志过大
            String params = SENSITIVE_FIELD_PATTERN.matcher(sb.toString()).replaceAll("$1\"***\"");
            return params.length() > 500 ? params.substring(0, 500) + "..." : params;
            
        } catch (Exception e) {
            log.warn("[操作日志] 获取参数失败", e);
            return "";
        }
    }
    
    /**
     * 生成默认描述
     */
    private String generateDefaultDescription(JoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        String methodName = signature.getName();
        String className = signature.getDeclaringTypeName();
        return className + "." + methodName;
    }
}
