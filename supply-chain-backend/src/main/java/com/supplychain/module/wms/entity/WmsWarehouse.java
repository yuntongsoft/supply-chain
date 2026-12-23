package com.supplychain.module.wms.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 仓库实体类，对应 wms_warehouse 表
 * 本期只有门店仓：门店创建时自动开通，与 store 一一对应
 *
 * @author LiuShengDong
 * @since 2026-11-18
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wms_warehouse")
public class WmsWarehouse extends BaseEntity {

    /**
     * 仓库编码，门店仓为 SW+门店编码，未删除记录内唯一
     */
    @TableField("warehouse_code")
    private String warehouseCode;

    /**
     * 仓库名称，门店仓为「门店名称+门店仓」
     */
    @TableField("warehouse_name")
    private String warehouseName;

    /**
     * 仓库类型：0-门店仓 1-总仓（预留，本期不写入）
     */
    @TableField("warehouse_type")
    private String warehouseType;

    /**
     * 归属门店ID（关联store），一座门店仓对应一个门店
     */
    @TableField("store_id")
    private Long storeId;

    /**
     * 仓库地址，默认取门店地址
     */
    @TableField("address")
    private String address;

    /**
     * 仓库联系人，默认取门店联系人
     */
    @TableField("contact_name")
    private String contactName;

    /**
     * 仓库联系电话，默认取门店联系电话
     */
    @TableField("contact_phone")
    private String contactPhone;

    /**
     * 状态：0-启用 1-停用，跟随门店状态开通时写入
     */
    @TableField("status")
    private String status;

    /**
     * 临期预警提前天数，0 表示不预警
     */
    @TableField("expiry_warn_days")
    private Integer expiryWarnDays;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;
}
