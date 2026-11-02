package com.supplychain.module.purchase.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 采购单履约记录实体类
 * 对应 purchase_order_fulfillment 表，记录供应商配货、发货等履约操作
 *
 * @author supply-chain
 * @since 2026-06-30
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("purchase_order_fulfillment")
public class PurchaseOrderFulfillment extends BaseEntity {

    /**
     * 采购单ID（关联purchase_order）
     */
    @TableField("order_id")
    private Long orderId;

    /**
     * 履约阶段：0-配货中 1-配货完成 2-已发货
     */
    @TableField("stage")
    private String stage;

    /**
     * 物流单号
     */
    @TableField("tracking_no")
    private String trackingNo;

    /**
     * 快递公司
     */
    @TableField("courier_company")
    private String courierCompany;

    /**
     * 发货时间
     */
    @TableField("delivery_time")
    private LocalDateTime deliveryTime;

    /**
     * 发货凭证（图片URL）
     */
    @TableField("delivery_proof")
    private String deliveryProof;

    /**
     * 打包视频（视频URL）
     */
    @TableField("packing_video")
    private String packingVideo;

    /**
     * 缺货备注
     */
    @TableField("stockout_remark")
    private String stockoutRemark;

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
     * 门店ID（按门店发货时记录）
     */
    @TableField("store_id")
    private Long storeId;

    /**
     * 配送方式（继承自报价单：EXPRESS-快递配送, LOGISTICS-物流配送, SELF_PICKUP-自提, DOOR_TO_DOOR-送货上门）
     */
    @TableField("delivery_type")
    private String deliveryType;

}
