package com.supplychain.module.store.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 收货明细实体类
 * 对应 receiving_item 表，记录收货单中具体商品的实际到货数量及验收情况
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("receiving_item")
public class ReceivingItem extends BaseEntity {

    /**
     * 收货记录ID（关联receiving_record）
     */
    @TableField("receiving_id")
    private Long receivingId;

    /**
     * 采购单明细ID（关联purchase_order_item）
     */
    @TableField("order_item_id")
    private Long orderItemId;

    /**
     * 商品ID（关联product）
     */
    @TableField("product_id")
    private Long productId;

    /**
     * 商品名称
     */
    @TableField("product_name")
    private String productName;

    /**
     * 商品编码
     */
    @TableField("product_code")
    private String productCode;

    /**
     * 规格
     */
    @TableField("specification")
    private String specification;

    /**
     * 单位
     */
    @TableField("unit")
    private String unit;

    /**
     * 批次号，收货入库时由系统按「入库单号-行号」生成
     */
    @TableField("batch_no")
    private String batchNo;

    /**
     * 生产日期，门店可选填；有日期时按商品保质期推算有效期
     */
    @TableField("production_date")
    private LocalDate productionDate;

    /**
     * 有效期至，收货入库时按生产日期 + 商品保质期推算；生产日期为空则留空
     */
    @TableField("expiry_date")
    private LocalDate expiryDate;

    /**
     * 约定数量
     */
    @TableField("ordered_quantity")
    private BigDecimal orderedQuantity;

    /**
     * 实际到货数量
     */
    @TableField("actual_quantity")
    private BigDecimal actualQuantity;

    /**
     * 破损数量
     */
    @TableField("damaged_quantity")
    private BigDecimal damagedQuantity;

    /**
     * 缺货数量
     */
    @TableField("shortage_quantity")
    private BigDecimal shortageQuantity;

    /**
     * 验收结果：0-正常 1-异常
     */
    @TableField("result")
    private String result;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;
}
