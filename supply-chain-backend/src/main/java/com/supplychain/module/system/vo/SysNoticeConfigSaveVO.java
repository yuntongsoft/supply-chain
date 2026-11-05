package com.supplychain.module.system.vo;

import com.supplychain.common.validation.CreateGroup;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 通知配置新增/编辑请求
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Data
public class SysNoticeConfigSaveVO {

    private Long id;

    @NotBlank(message = "通知名称不能为空")
    private String noticeName;

    @NotBlank(message = "通知编码不能为空", groups = CreateGroup.class)
    private String noticeCode;

    private String noticeType;

    @Pattern(regexp = "[01]", message = "短信渠道开关取值不合法")
    private String smsEnabled;

    @Pattern(regexp = "[01]", message = "站内信渠道开关取值不合法")
    private String sysEnabled;

    @Pattern(regexp = "[01]", message = "邮件渠道开关取值不合法")
    private String emailEnabled;

    private String triggerRule;

    private String remark;

    @Pattern(regexp = "[01]", message = "配置状态取值不合法")
    private String status;
}
