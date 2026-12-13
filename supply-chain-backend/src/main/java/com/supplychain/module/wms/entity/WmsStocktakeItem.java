package com.supplychain.module.wms.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 盘点明细实体类，对应 wms_stocktake_item 表
 * 一行对应一个商品（或一个批次）的清点结果，账面数量以审核生效时的实时库存为准回写
 *
 * @author supply-chain
 * @since 2026-11-21
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wms_stocktake_item")
public class WmsStocktakeItem extends BaseEntity {

    /**
     * 盘点单ID（关联wms_stocktake_order）
     */
    @TableField("stocktake_id")
    private Long stocktakeId;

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
     * 计量单位（字典 product_unit），清点数量以此为单位
     */
    @TableField("unit")
    private String unit;

    /**
     * 批次号快照；null 为商品级盘点（抽盘/追加），空串为未分批库存行，其余为实际批次
     */
    @TableField("batch_no")
    private String batchNo;

    /**
     * 有效期快照
     */
    @TableField("expiry_date")
    private LocalDate expiryDate;

    /**
     * 账面数量，登记时取库存行数量，审核生效时按实时库存回写
     */
    @TableField("book_qty")
    private BigDecimal bookQty;

    /**
     * 实盘数量，现场清点结果；null 表示未盘（全盘漏盘按账面保留），0 表示盘空
     */
    @TableField("actual_qty")
    private BigDecimal actualQty;

    /**
     * 差异数量 = 实盘数量 - 账面数量，正为盘盈、负为盘亏
     */
    @TableField("diff_qty")
    private BigDecimal diffQty;

    /**
     * 单价快照，按「最近一次合格入库价 → 商品参考成本」取值，仅用于差异金额估值
     */
    @TableField("unit_price")
    private BigDecimal unitPrice;

    /**
     * 差异金额 = 差异数量 × 单价
     */
    @TableField("diff_amount")
    private BigDecimal diffAmount;

    /**
     * 备注，可记录盘点现场情况
     */
    @TableField("remark")
    private String remark;
}
