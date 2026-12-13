package com.supplychain.module.wms.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 入库明细实体类，对应 wms_inbound_item 表
 * 数量口径与收货明细保持一致，只有 qualified_qty（实收-破损）会进库存
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wms_inbound_item")
public class WmsInboundItem extends BaseEntity {

    /**
     * 入库单ID（关联wms_inbound_order）
     */
    @TableField("inbound_id")
    private Long inboundId;

    /**
     * 收货明细ID（关联receiving_item），期初回补按收货明细逐行落
     */
    @TableField("receiving_item_id")
    private Long receivingItemId;

    /**
     * 采购单明细ID（关联purchase_order_item），提供采购单价
     */
    @TableField("order_item_id")
    private Long orderItemId;

    /**
     * 商品ID（关联product），与入库仓库、批次号共同确定库存行
     */
    @TableField("product_id")
    private Long productId;

    /**
     * 商品编码快照
     */
    @TableField("product_code")
    private String productCode;

    /**
     * 商品名称快照
     */
    @TableField("product_name")
    private String productName;

    /**
     * 规格快照
     */
    @TableField("specification")
    private String specification;

    /**
     * 计量单位（字典 product_unit），库存数量以此为单位
     */
    @TableField("unit")
    private String unit;

    /**
     * 批次号快照
     */
    @TableField("batch_no")
    private String batchNo;

    /**
     * 生产日期快照
     */
    @TableField("production_date")
    private LocalDate productionDate;

    /**
     * 有效期快照
     */
    @TableField("expiry_date")
    private LocalDate expiryDate;

    /**
     * 应收数量，取采购明细数量
     */
    @TableField("expected_qty")
    private BigDecimal expectedQty;

    /**
     * 实收数量，门店确认收货时填报
     */
    @TableField("received_qty")
    private BigDecimal receivedQty;

    /**
     * 合格入库数量 = 实收 - 破损，只有该数量计入库存
     */
    @TableField("qualified_qty")
    private BigDecimal qualifiedQty;

    /**
     * 破损数量，不进库存，供索赔与异常统计
     */
    @TableField("damaged_qty")
    private BigDecimal damagedQty;

    /**
     * 短缺数量 = 实际发货量（无发货量时取采购量） - 实收，不为负
     */
    @TableField("shortage_qty")
    private BigDecimal shortageQty;

    /**
     * 采购单价，取采购明细单价
     */
    @TableField("unit_price")
    private BigDecimal unitPrice;

    /**
     * 入库金额 = 合格数量 × 采购单价
     */
    @TableField("amount")
    private BigDecimal amount;

    /**
     * 备注，取收货明细备注
     */
    @TableField("remark")
    private String remark;
}
