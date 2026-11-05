package com.supplychain.module.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.util.List;

/**
 * 管理后台 - 批量发送通知请求 DTO
 *
 * @author supply-chain
 * @since 2026-05-29
 */
@Data
public class AdminSendNoticeDTO {

    /**
     * 通知标题
     */
    @NotBlank(message = "通知标题不能为空")
    private String title;

    /**
     * 通知内容
     */
    @NotBlank(message = "通知内容不能为空")
    private String content;

    /**
     * 通知编码
     */
    @NotBlank(message = "通知编码不能为空")
    private String notifyCode;

    /**
     * 接收类型: all-全部 / 0-门店 / 1-供应商 / 2-管理员
     */
    @NotBlank(message = "接收类型不能为空")
    @Pattern(regexp = "all|[012]", message = "接收类型取值不合法")
    private String receiverType;

    /**
     * 指定接收者ID列表（receiverType != "all" 时使用）
     */
    private List<Long> receiverIds;
}
