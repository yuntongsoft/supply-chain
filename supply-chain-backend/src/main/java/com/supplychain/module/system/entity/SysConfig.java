package com.supplychain.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 系统参数配置实体类
 * 对应 sys_config 表，自定义配置报价有效期、审核时效、单据自动过期时间等全局参数
 *
 * @author supply-chain
 * @since 2026-05-29
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_config")
public class SysConfig extends BaseEntity {

    /**
     * 参数键
     */
    @TableField("config_key")
    private String configKey;

    /**
     * 参数值
     */
    @TableField("config_value")
    private String configValue;

    /**
     * 参数名称
     */
    @TableField("config_name")
    private String configName;

    /**
     * 参数分组
     */
    @TableField("config_group")
    private String configGroup;

    /**
     * 是否系统内置：0-否 1-是
     */
    @TableField("is_system")
    private String isSystem;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;

    /**
     * 状态：0-启用 1-禁用
     */
    @TableField("status")
    private String status;

}
