package com.supplychain.module.finance.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 结算明细实体类，对应 finance_bill_item 表
 * 确认后每行写一条台账行，三单匹配因此在采购单明细行级对齐开票与付款
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("finance_bill_item")
public class FinanceBillItem extends BaseEntity {

    /**
     * 结算单ID
     */
    @TableField("bill_id")
    private Long billId;

    /**
     * 采购单ID，整单核销不挂单时为空
     */
    @TableField("order_id")
    private Long orderId;

    /**
     * 采购单明细ID，行级核销键，与台账行的 orderItemId 同粒度
     */
    @TableField("order_item_id")
    private Long orderItemId;

    /**
     * 商品ID快照
     */
    @TableField("product_id")
    private Long productId;

    /**
     * 商品名称快照
     */
    @TableField("product_name")
    private String productName;

    /**
     * 本次开票或付款涉及数量，按金额登记时可为空
     */
    @TableField("quantity")
    private BigDecimal quantity;

    /**
     * 本行含税金额，正数；合计即结算单金额
     */
    @TableField("amount")
    private BigDecimal amount;

    /**
     * 确认后写入的台账行ID，作废据此定位原行再写反向行；未确认为空
     */
    @TableField("ledger_id")
    private Long ledgerId;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;
}
