package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsInventory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 库存 Mapper 接口
 * 库存行按「仓库 + 商品 + 批次」拆分，同一商品的多行必须一次性按 id 升序加锁，
 * 既避免交叉审核死锁，也让先到期先出的扣减在同一份快照上完成
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Mapper
public interface WmsInventoryMapper extends BaseMapper<WmsInventory> {

    /**
     * 锁读同一仓库同一商品的全部批次行，按主键升序取锁
     */
    @Select("SELECT * FROM wms_inventory WHERE warehouse_id = #{warehouseId} AND product_id = #{productId} "
            + "AND deleted = 0 ORDER BY id FOR UPDATE")
    List<WmsInventory> selectAllForUpdate(@Param("warehouseId") Long warehouseId,
                                          @Param("productId") Long productId);

    /**
     * 入库增量：数量与可用量同步增加，单位成本按批次移动加权平均重算
     *
     * @return 实际更新行数
     */
    @Update("UPDATE wms_inventory SET quantity = quantity + #{deltaQty}, "
            + "available_qty = available_qty + #{deltaQty}, unit_cost = #{unitCost}, "
            + "version = version + 1, update_time = NOW() "
            + "WHERE id = #{id} AND deleted = 0")
    int addQuantityById(@Param("id") Long id, @Param("deltaQty") BigDecimal deltaQty,
                        @Param("unitCost") BigDecimal unitCost);

    /**
     * 出库扣减：数量与可用量同步减少，可用量不足时返回 0 行而不是扣成负数
     *
     * @return 实际更新行数
     */
    @Update("UPDATE wms_inventory SET quantity = quantity + #{deltaQty}, "
            + "available_qty = available_qty + #{deltaQty}, "
            + "version = version + 1, update_time = NOW() "
            + "WHERE id = #{id} AND deleted = 0 AND available_qty + #{deltaQty} >= 0")
    int deductAvailableById(@Param("id") Long id, @Param("deltaQty") BigDecimal deltaQty);

    /**
     * 在途占用：锁定数量增加、可用量等额减少；可用量不足时返回 0 行
     *
     * @return 实际更新行数
     */
    @Update("UPDATE wms_inventory SET locked_qty = locked_qty + #{qty}, "
            + "available_qty = available_qty - #{qty}, "
            + "version = version + 1, update_time = NOW() "
            + "WHERE id = #{id} AND deleted = 0 AND available_qty >= #{qty}")
    int increaseLockedById(@Param("id") Long id, @Param("qty") BigDecimal qty);

    /**
     * 释放在途占用：锁定数量减少、可用量等额增加；占用不足时返回 0 行
     *
     * @return 实际更新行数
     */
    @Update("UPDATE wms_inventory SET locked_qty = locked_qty - #{qty}, "
            + "available_qty = available_qty + #{qty}, "
            + "version = version + 1, update_time = NOW() "
            + "WHERE id = #{id} AND deleted = 0 AND locked_qty >= #{qty}")
    int decreaseLockedById(@Param("id") Long id, @Param("qty") BigDecimal qty);

    /**
     * 补全批次元数据：同一批次行首次拿到生产日期、有效期或供应商时写入，已有值不覆盖
     *
     * @return 实际更新行数
     */
    @Update("UPDATE wms_inventory SET production_date = #{productionDate}, expiry_date = #{expiryDate}, "
            + "supplier_id = #{supplierId}, update_time = NOW() "
            + "WHERE id = #{id} AND deleted = 0")
    int updateBatchMetaById(@Param("id") Long id, @Param("productionDate") LocalDate productionDate,
                            @Param("expiryDate") LocalDate expiryDate,
                            @Param("supplierId") Long supplierId);
}
