package com.supplychain.module.purchase.dto;

import com.baomidou.mybatisplus.annotation.TableField;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 采购单履约记录 DTO
 *
 * @author supply-chain
 * @since 2026-06-11
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "采购单履约记录")
public class PurchaseOrderFulfillmentDTO {

    /**
     * 主键ID
     */
    private Long id;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;

    /**
     * 采购单ID（关联purchase_order）
     */
    private Long orderId;

    /**
     * 履约阶段：0-配货中 1-配货完成 2-已发货
     */
    private String stage;

    /**
     * 物流单号
     */
    private String trackingNo;

    /**
     * 快递公司
     */
    private String courierCompany;

    /**
     * 发货时间
     */
    private LocalDateTime deliveryTime;

    /**
     * 发货凭证（图片URL）
     */
    private String deliveryProof;

    /**
     * 打包视频（视频URL）
     */
    private String packingVideo;

    /**
     * 缺货备注
     */
    private String stockoutRemark;

    /**
     * 操作人ID
     */
    private Long operatorId;

    /**
     * 操作人姓名
     */
    private String operatorName;

    /**
     * 门店ID（按门店发货时记录）
     */
    private Long storeId;

    /**
     * 配送方式（继承自报价单：EXPRESS-快递配送, LOGISTICS-物流配送, SELF_PICKUP-自提, DOOR_TO_DOOR-送货上门）
     */
    private String deliveryType;

    /**
     * 门店名称（非数据库字段，用于前端显示）
     */
    private String storeName;
}
