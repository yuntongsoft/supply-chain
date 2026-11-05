package com.supplychain.common.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 统一响应结果类
 *
 * @param <T> 数据类型
 *
 * @author supply-chain
 * @since 2026-05-08
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Result<T> {

    /** 业务状态码，200 表示成功，500 为默认失败码 */
    private int code;
    /** 提示消息，成功时固定为 success */
    private String msg;
    /** 业务数据，失败时为空 */
    private T data;
    /** 业务错误码，成功时为空，供调用方按错误类型分支处理 */
    private String errorCode;

    /**
     * 成功响应（带数据）
     */
    public static <T> Result<T> success(T data) {
        return new Result<>(200, "success", data, null);
    }

    /**
     * 成功响应（无数据）
     */
    public static <T> Result<T> success() {
        return new Result<>(200, "success", null, null);
    }

    /**
     * 失败响应（自定义状态码和消息）
     */
    public static <T> Result<T> error(int code, String msg) {
        return new Result<>(code, msg, null, null);
    }

    /**
     * 失败响应（自定义状态码、业务错误码和消息）
     */
    public static <T> Result<T> error(int code, String errorCode, String msg) {
        return new Result<>(code, msg, null, errorCode);
    }

    /**
     * 失败响应（默认500状态码）
     */
    public static <T> Result<T> error(String msg) {
        return new Result<>(500, msg, null, null);
    }
}
