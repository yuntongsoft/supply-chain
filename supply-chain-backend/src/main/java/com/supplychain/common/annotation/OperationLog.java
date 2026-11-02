package com.supplychain.common.annotation;

import java.lang.annotation.*;

/**
 * 操作日志注解
 * 用于标记需要记录操作日志的方法
 *
 * 使用示例：
 * <pre>
 * {@code @OperationLog(module = "用户管理", operationType = "新增", description = "创建新用户")}
 * public Result<Void> createUser(@RequestBody UserDTO dto) { ... }
 * </pre>
 *
 * @author supply-chain
 * @since 2026-05-25
 */
@Target({ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface OperationLog {
    
    /**
     * 操作模块名称
     * 例如：用户管理、角色管理、商品管理等
     */
    String module() default "";
    
    /**
     * 操作类型
     * 例如：新增、修改、删除、查询、审核等
     */
    String operationType() default "";
    
    /**
     * 操作描述
     * 支持 SpEL 表达式，例如：#{#dto.username}
     */
    String description() default "";
    
    /**
     * 是否记录请求参数
     * 默认记录
     */
    boolean recordParams() default true;
    
    /**
     * 是否记录返回结果
     * 默认不记录（避免日志过大）
     */
    boolean recordResult() default false;
}
