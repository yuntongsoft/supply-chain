package com.supplychain.module.wms.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 库存变动入参，InventoryMovementSupport 的唯一入口载体
 * changeQty 为带符号数量：入库为正、出库为负
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Data
@Builder
public class WmsInventoryMoveDTO {

    /**
     * 仓库ID，与 productId 共同定位库存行，缺失时 move 直接抛错
     */
    private Long warehouseId;

    /**
     * 门店ID，冗余写入库存行与流水
     */
    private Long storeId;

    /**
     * 商品ID，缺失时 move 直接抛错
     */
    private Long productId;

    /**
     * 商品编码快照
     */
    private String productCode;

    /**
     * 商品名称快照，库存不足等提示文案会用到
     */
    private String productName;

    /**
     * 规格快照
     */
    private String specification;

    /**
     * 计量单位快照，字典 product_unit
     */
    private String unit;

    /**
     * 变动类型，取 StatusEnum.WmsChangeType 编码
     */
    private String changeType;

    /**
     * 带符号变动数量：入库为正、出库为负；为空或 0 时本次变动直接跳过
     */
    private BigDecimal changeQty;

    /**
     * 本次入库的成本单价，只有正数变动使用；为空或非正数时沿用库存行现有均价
     */
    private BigDecimal unitCost;

    /**
     * 来源单据类型，如 wms_inbound_order
     */
    private String sourceType;

    /**
     * 来源单据ID
     */
    private Long sourceId;

    /**
     * 来源单据编号
     */
    private String sourceNo;

    /**
     * 操作人ID
     */
    private Long operatorId;

    /**
     * 操作人名称
     */
    private String operatorName;

    /**
     * 业务发生时间，为空时取当前时间
     */
    private LocalDateTime operateTime;

    /**
     * 备注，写入流水
     */
    private String remark;
}
