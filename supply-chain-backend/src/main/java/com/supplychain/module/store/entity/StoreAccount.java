package com.supplychain.module.store.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 门店账号实体类
 * 对应 store_account 表，存储门店操作员账号信息
 *
 * @author supply-chain
 * @since 2026-06-04
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("store_account")
public class StoreAccount extends BaseEntity {

    /**
     * 关联门店ID
     */
    @TableField("store_id")
    private Long storeId;

    /**
     * 登录账号
     */
    @TableField("account")
    private String account;

    /**
     * 登录密码（加密存储）
     */
    @TableField("password")
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;

    /**
     * 联系人姓名
     */
    @TableField("contact_name")
    private String contactName;

    /**
     * 联系电话
     */
    @TableField("contact_phone")
    private String contactPhone;

    /**
     * 账号状态：0-启用 1-禁用
     */
    @TableField("status")
    private String status;

    /**
     * 消息通知开关：0-开启（默认开启） 1-关闭
     */
    @TableField("notification_enabled")
    private String notificationEnabled;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;

}
