package com.supplychain.module.wms.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 库存实体类，对应 wms_inventory 表
 * 粒度为「仓库 + 商品」，一个商品在一座仓库里只有一行；
 * 数量只能通过 InventoryMovementService 变更，业务代码不得直接更新本表
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wms_inventory")
public class WmsInventory extends BaseEntity {

    /**
     * 仓库ID（关联wms_warehouse），与 productId 共同唯一定位一行库存
     */
    @TableField("warehouse_id")
    private Long warehouseId;

    /**
     * 门店ID（关联store），冗余自仓库，便于门店端免联表查询
     */
    @TableField("store_id")
    private Long storeId;

    /**
     * 商品ID（关联product），本期不到批次、不到库位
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
     * 计量单位（字典 product_unit），quantity 即以该单位计量
     */
    @TableField("unit")
    private String unit;

    /**
     * 账面在库数量，等于该仓库该商品全部流水 change_qty 之和
     */
    @TableField("quantity")
    private BigDecimal quantity;

    /**
     * 占用数量（调拨在途占用），可用数量 = quantity - lockedQty
     */
    @TableField("locked_qty")
    private BigDecimal lockedQty;

    /**
     * 库存单位成本（移动加权平均）：入库按本次单价加权更新，出库按当前均价记账、均价不变
     */
    @TableField("unit_cost")
    private BigDecimal unitCost;

    /**
     * 版本号，每次数量变更 +1；并发出入库由 SELECT ... FOR UPDATE 行锁串行化
     */
    @TableField("version")
    private Integer version;

    /**
     * 备注，期初回补脚本写入「期初回补」，运行期新建的库存行为空
     */
    @TableField("remark")
    private String remark;
}
