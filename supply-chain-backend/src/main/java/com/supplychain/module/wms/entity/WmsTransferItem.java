package com.supplychain.module.wms.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 调拨明细实体类，对应 wms_transfer_item 表
 * 一行对应一个商品的一条实际调拨批次：审核时跨批次会在同一单下拆成多行，
 * 账面快照仅用于展示，审核按实时可用量校验
 *
 * @author LiuShengDong
 * @since 2026-11-23
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wms_transfer_item")
public class WmsTransferItem extends BaseEntity {

    /**
     * 调拨单ID（关联wms_transfer_order）
     */
    @TableField("transfer_id")
    private Long transferId;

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
     * 计量单位快照，字典 product_unit
     */
    @TableField("unit")
    private String unit;

    /**
     * 实际调拨批次，空为未分批或拆行前单据
     */
    @TableField("batch_no")
    private String batchNo;

    /**
     * 批次生产日期快照
     */
    @TableField("production_date")
    private LocalDate productionDate;

    /**
     * 批次有效期快照，调入仓按同一效期落账
     */
    @TableField("expiry_date")
    private LocalDate expiryDate;

    /**
     * 批次原供应商快照
     */
    @TableField("supplier_id")
    private Long supplierId;

    /**
     * 登记时调出仓库的账面可用量快照
     */
    @TableField("book_qty")
    private BigDecimal bookQty;

    /**
     * 调拨数量
     */
    @TableField("transfer_qty")
    private BigDecimal transferQty;

    /**
     * 单价，仅用于调拨金额登记
     */
    @TableField("unit_price")
    private BigDecimal unitPrice;

    /**
     * 金额 = 调拨数量 × 单价
     */
    @TableField("amount")
    private BigDecimal amount;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;
}
