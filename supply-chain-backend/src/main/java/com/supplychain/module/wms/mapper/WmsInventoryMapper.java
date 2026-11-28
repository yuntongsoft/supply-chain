package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsInventory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;

/**
 * 库存 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Mapper
public interface WmsInventoryMapper extends BaseMapper<WmsInventory> {

    /**
     * 行锁读取库存行，串行化同一仓库同一商品的并发出入库
     */
    @Select("SELECT * FROM wms_inventory WHERE warehouse_id = #{warehouseId} AND product_id = #{productId} "
            + "AND deleted = 0 FOR UPDATE")
    WmsInventory selectForUpdate(@Param("warehouseId") Long warehouseId, @Param("productId") Long productId);

    /**
     * 按增量更新库存数量与单位成本并推进版本号；条件带上可用量校验（在库减去在途占用），
     * 扣不够时返回 0 行而不是把可用量扣成负数
     *
     * @return 实际更新行数
     */
    @Update("UPDATE wms_inventory SET quantity = quantity + #{deltaQty}, unit_cost = #{unitCost}, "
            + "version = version + 1, update_time = NOW() "
            + "WHERE warehouse_id = #{warehouseId} AND product_id = #{productId} AND deleted = 0 "
            + "AND quantity + #{deltaQty} >= locked_qty")
    int updateQuantityAndCostIfEnough(@Param("warehouseId") Long warehouseId, @Param("productId") Long productId,
                                      @Param("deltaQty") BigDecimal deltaQty,
                                      @Param("unitCost") BigDecimal unitCost);

    /**
     * 增加在途占用数量；占用不计入可用量，只做账面上的到货占位
     *
     * @return 实际更新行数，库存行不存在时返回 0
     */
    @Update("UPDATE wms_inventory SET locked_qty = locked_qty + #{qty}, version = version + 1, "
            + "update_time = NOW() "
            + "WHERE warehouse_id = #{warehouseId} AND product_id = #{productId} AND deleted = 0")
    int increaseLocked(@Param("warehouseId") Long warehouseId, @Param("productId") Long productId,
                       @Param("qty") BigDecimal qty);

    /**
     * 释放在途占用数量；带占用充足校验，重复解锁时返回 0 行
     *
     * @return 实际更新行数
     */
    @Update("UPDATE wms_inventory SET locked_qty = locked_qty - #{qty}, version = version + 1, "
            + "update_time = NOW() "
            + "WHERE warehouse_id = #{warehouseId} AND product_id = #{productId} AND deleted = 0 "
            + "AND locked_qty >= #{qty}")
    int decreaseLocked(@Param("warehouseId") Long warehouseId, @Param("productId") Long productId,
                       @Param("qty") BigDecimal qty);
}
