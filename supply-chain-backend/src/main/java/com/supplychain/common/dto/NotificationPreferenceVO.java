package com.supplychain.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 通知偏好更新请求
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Data
public class NotificationPreferenceVO {

    @NotBlank(message = "通知开关不能为空")
    @Pattern(regexp = "[01]", message = "通知开关取值不合法")
    private String notificationEnabled;
}
