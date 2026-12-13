package com.supplychain.module.wms.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 出库明细实体类，对应 wms_outbound_item 表
 * 商品名称、规格、单位均为下单时的快照，商品资料后续变更不影响历史单据
 *
 * @author supply-chain
 * @since 2026-11-19
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wms_outbound_item")
public class WmsOutboundItem extends BaseEntity {

    /**
     * 出库单ID（关联wms_outbound_order）
     */
    @TableField("outbound_id")
    private Long outboundId;

    /**
     * 采购单明细ID（关联purchase_order_item），采购退货时用于按行核对已退数量
     */
    @TableField("order_item_id")
    private Long orderItemId;

    /**
     * 商品ID（关联product），库存行按「仓库+商品」定位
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
     * 计量单位（字典 product_unit），出库数量以此为单位
     */
    @TableField("unit")
    private String unit;

    /**
     * 批次号快照；一次出库跨多个批次时按批次拆行
     */
    @TableField("batch_no")
    private String batchNo;

    /**
     * 有效期快照
     */
    @TableField("expiry_date")
    private LocalDate expiryDate;

    /**
     * 出库数量
     */
    @TableField("outbound_qty")
    private BigDecimal outboundQty;

    /**
     * 出库单价快照，按「采购明细单价 → 登记入参单价 → 最近一次合格入库价 → 商品参考成本」依次取
     */
    @TableField("unit_price")
    private BigDecimal unitPrice;

    /**
     * 出库金额 = 出库数量 × 出库单价
     */
    @TableField("amount")
    private BigDecimal amount;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;
}
