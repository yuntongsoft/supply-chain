package com.supplychain.module.file.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 文件存储配置实体类
 * 对应 file_storage_config 表，管理文件存储相关配置
 *
 * @author supply-chain
 * @since 2026-07-06
 */
@Data
@EqualsAndHashCode(callSuper = false)
@TableName("file_storage_config")
public class FileStorageConfig extends BaseEntity {

    /**
     * 配置名
     */
    @TableField("name")
    private String name;

    /**
     * 存储器类型：local/minio/oss/cos
     */
    @TableField("storage")
    private String storage;

    /**
     * 存储器编号（可为空）
     */
    @TableField("code")
    private String code;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;

    /**
     * 是否为主配置：0-否 1-是
     */
    @TableField("master")
    private Boolean master;

    /**
     * 存储配置（JSON格式）
     */
    @TableField("config")
    private String config;

}
