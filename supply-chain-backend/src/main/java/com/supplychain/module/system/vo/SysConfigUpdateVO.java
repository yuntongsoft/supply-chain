package com.supplychain.module.system.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 系统配置修改
 *
 * @author supply-chain
 * @since 2026-06-03
 */
@Data
@Schema(description = "系统配置修改")
public class SysConfigUpdateVO {

    /**
     * 主键ID
     */
    @Schema(description = "主键ID")
    @NotNull(message = "参数ID不能为空")
    private Long id;

    /**
     * 参数键
     */
    @Schema(description = "参数键")
    private String configKey;

    /**
     * 参数值
     */
    @Schema(description = "参数值")
    private String configValue;

    /**
     * 参数名称
     */
    @Schema(description = "参数名称")
    private String configName;

    /**
     * 参数分组
     */
    @Schema(description = "参数分组")
    private String configGroup;

    /**
     * 是否系统内置：0-否 1-是
     */
    @Schema(description = "是否系统内置：0-否 1-是")
    private String isSystem;

    /**
     * 备注
     */
    @Schema(description = "备注")
    private String remark;

    /**
     * 状态：0-启用 1-禁用
     */
    @Schema(description = "状态：0-启用 1-禁用")
    private String status;
}
