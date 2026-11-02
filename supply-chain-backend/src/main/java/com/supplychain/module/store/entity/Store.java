package com.supplychain.module.store.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 门店实体类
 * 对应 store 表，管理门店基本信息
 *
 * @author supply-chain
 * @since 2026-06-10
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("store")
public class Store extends BaseEntity {

    /**
     * 门店编码
     */
    @TableField("store_code")
    private String storeCode;

    /**
     * 门店名称
     */
    @TableField("store_name")
    private String storeName;

    /**
     * 门店地址
     */
    @TableField("address")
    private String address;

    /**
     * 联系人
     */
    @TableField("contact_name")
    private String contactName;

    /**
     * 联系电话
     */
    @TableField("contact_phone")
    private String contactPhone;

    /**
     * 门店状态：0-启用 1-禁用
     */
    @TableField("status")
    private String status;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;

    /**
     * 所在区域
     */
    @TableField("region")
    private String region;

    /**
     * 门店等级：A/B/C
     */
    @TableField("level")
    private String level;

    /**
     * 本月要货数（前端展示用，关联查询统计）
     */
    @TableField(exist = false)
    private Integer requestCount;
}
