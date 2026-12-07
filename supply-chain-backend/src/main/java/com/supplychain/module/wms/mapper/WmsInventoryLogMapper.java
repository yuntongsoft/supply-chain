package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.dto.WmsCostLogAggDTO;
import com.supplychain.module.wms.dto.WmsProductLastOutboundDTO;
import com.supplychain.module.wms.entity.WmsInventoryLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 库存流水 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Mapper
public interface WmsInventoryLogMapper extends BaseMapper<WmsInventoryLog> {

    /**
     * 按门店 + 商品汇总期间内的出入库、报损、盘盈亏成本；cost_amount 带符号，
     * 出库类取反后即为正的成本金额，历史未落成本的流水按 0 计入
     *
     * @param storeId 门店ID，为空表示全部门店
     * @param startTime 操作时间起（含），为空不限
     * @param endTime 操作时间止（含），为空不限
     * @return 每个门店商品一行
     */
    @Select({"<script>",
            "SELECT store_id, product_id,",
            "MAX(product_code) AS product_code, MAX(product_name) AS product_name, MAX(unit) AS unit,",
            "IFNULL(SUM(CASE WHEN change_qty > 0 THEN change_qty ELSE 0 END), 0) AS inbound_qty,",
            "IFNULL(SUM(CASE WHEN change_qty > 0 THEN cost_amount ELSE 0 END), 0) AS inbound_cost,",
            "IFNULL(SUM(CASE WHEN change_type = '3' THEN change_qty ELSE 0 END), 0) AS profit_qty,",
            "IFNULL(SUM(CASE WHEN change_type = '3' THEN cost_amount ELSE 0 END), 0) AS profit_cost,",
            "IFNULL(SUM(CASE WHEN change_qty &lt; 0 THEN -change_qty ELSE 0 END), 0) AS outbound_qty,",
            "IFNULL(SUM(CASE WHEN change_qty &lt; 0 THEN -cost_amount ELSE 0 END), 0) AS outbound_cost,",
            "IFNULL(SUM(CASE WHEN change_type = '7' THEN -change_qty ELSE 0 END), 0) AS loss_qty,",
            "IFNULL(SUM(CASE WHEN change_type = '7' THEN -cost_amount ELSE 0 END), 0) AS loss_cost,",
            "IFNULL(SUM(CASE WHEN change_type = '8' THEN -change_qty ELSE 0 END), 0) AS stocktake_loss_qty,",
            "IFNULL(SUM(CASE WHEN change_type = '8' THEN -cost_amount ELSE 0 END), 0) AS stocktake_loss_cost",
            "FROM wms_inventory_log",
            "WHERE deleted = 0",
            "<if test='storeId != null'>AND store_id = #{storeId}</if>",
            "<if test='startTime != null'>AND operate_time &gt;= #{startTime}</if>",
            "<if test='endTime != null'>AND operate_time &lt;= #{endTime}</if>",
            "GROUP BY store_id, product_id",
            "</script>"})
    List<WmsCostLogAggDTO> selectCostAgg(@Param("storeId") Long storeId,
                                         @Param("startTime") LocalDateTime startTime,
                                         @Param("endTime") LocalDateTime endTime);

    /**
     * 按仓库 + 商品取最近一次真实出库时间，用于盘点时提示长期无出库的行。
     * 盘亏出库与入库作废回滚只是账面修正，货没有走出门店，把它们算进来会让一次全盘
     * 把所有盘亏行的「无出库天数」清零，滞销提示就再也出不来了
     *
     * @param warehouseId 仓库ID，仓库必须非空
     * @param productIds 商品ID集合，调用方保证非空
     * @return 每个有出库记录的商品一行，无出库记录的商品不出现在结果中
     */
    @Select({"<script>",
            "SELECT product_id AS productId, MAX(operate_time) AS lastOutboundTime",
            "FROM wms_inventory_log",
            "WHERE deleted = 0 AND warehouse_id = #{warehouseId} AND change_qty &lt; 0",
            "AND change_type NOT IN ('8', '13')",
            "AND product_id IN",
            "<foreach collection='productIds' item='productId' open='(' separator=',' close=')'>",
            "#{productId}",
            "</foreach>",
            "GROUP BY product_id",
            "</script>"})
    List<WmsProductLastOutboundDTO> selectLastOutboundByProducts(@Param("warehouseId") Long warehouseId,
                                                                 @Param("productIds") Collection<Long> productIds);
}
