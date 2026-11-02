package com.supplychain.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 系统日志实体类
 * 对应 sys_log 表，记录所有审核、报价、下单、发货等操作日志
 *
 * @author supply-chain
 * @since 2026-06-01
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_log")
public class SysLog extends BaseEntity {

    /**
     * 操作人ID
     */
    @TableField("operator_id")
    private Long operatorId;

    /**
     * 操作人姓名
     */
    @TableField("operator_name")
    private String operatorName;

    /**
     * 操作类型（如：审核、报价、下单、发货等操作）
     */
    @TableField("operation_type")
    private String operationType;

    /**
     * 操作内容
     */
    @TableField("operation_content")
    private String operationContent;

    /**
     * 操作模块
     */
    @TableField("module")
    private String module;

    /**
     * 关联业务ID
     */
    @TableField("business_id")
    private Long businessId;

    /**
     * 操作IP
     */
    @TableField("ip")
    private String ip;

    /**
     * 操作来源：admin-管理后台, store-门店小程序, supplier-供应商小程序
     */
    @TableField("source")
    private String source;

    /**
     * 操作时间
     */
    @TableField("operation_time")
    private LocalDateTime operationTime;

    /**
     * 操作结果：0-成功 1-失败
     */
    @TableField("result")
    private String result;

}
