package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.dto.WmsCostLogAggDTO;
import com.supplychain.module.wms.dto.WmsProductLastOutboundDTO;
import com.supplychain.module.wms.entity.WmsInventoryLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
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

    /**
     * 锁定可恢复的原出库流水：只取真实出库、额度已核实（restored_qty 非空）且仍有剩余额度的行。
     * 按主键升序取锁，先恢复最早消耗的批次；存量未回填额度的行不参与，由调用方按旧口径补登
     *
     * @param sourceType     原出库单据类型
     * @param sourceId       原出库单据ID
     * @param sourceItemId   原出库明细ID，为空不按明细过滤
     * @param productId      商品ID，为空不按商品过滤
     * @param batchKey       批次归一键（NULL→空串），为空不按批次过滤
     * @return 待恢复流水，按主键升序
     */
    @Select({"<script>",
            "SELECT * FROM wms_inventory_log",
            "WHERE deleted = 0 AND change_qty &lt; 0 AND original_log_id IS NULL",
            "AND restored_qty IS NOT NULL AND ABS(change_qty) &gt; restored_qty",
            "AND source_type = #{sourceType} AND source_id = #{sourceId}",
            "<if test='sourceItemId != null'>AND source_item_id = #{sourceItemId}</if>",
            "<if test='productId != null'>AND product_id = #{productId}</if>",
            "<if test='batchKey != null'>AND batch_key = #{batchKey}</if>",
            "ORDER BY id",
            "FOR UPDATE",
            "</script>"})
    List<WmsInventoryLog> selectRestorableLogsForUpdate(@Param("sourceType") String sourceType,
                                                        @Param("sourceId") Long sourceId,
                                                        @Param("sourceItemId") Long sourceItemId,
                                                        @Param("productId") Long productId,
                                                        @Param("batchKey") String batchKey);

    /**
     * 累加恢复额度：条件里带剩余额度校验，并发恢复或重复恢复都不会把额度记超
     *
     * @return 实际更新行数，0 表示额度已变化
     */
    @Update("UPDATE wms_inventory_log SET restored_qty = restored_qty + #{qty} "
            + "WHERE id = #{id} AND deleted = 0 AND change_qty < 0 AND original_log_id IS NULL "
            + "AND restored_qty IS NOT NULL AND ABS(change_qty) - restored_qty >= #{qty}")
    int increaseRestoredQty(@Param("id") Long id, @Param("qty") BigDecimal qty);

    /**
     * 锁定一次恢复动作产生的补货流水：退货作废时据此释放原流水额度，
     * 并把补回的原批次按同一批次重新出库。
     * 同时按来源三元组过滤，是为了走 idx_restore_source 把加锁范围收窄到本明细；
     * 只按 restore_action_id 过滤没有可用索引，FOR UPDATE 会沿原流水索引整段加锁
     *
     * @param actionId     恢复动作ID
     * @param sourceType   本次恢复来源单据类型
     * @param sourceId     本次恢复来源单据ID
     * @param sourceItemId 本次恢复来源单据明细ID
     * @return 该动作写下的补货流水，按原流水ID升序
     */
    @Select("SELECT * FROM wms_inventory_log WHERE deleted = 0 AND original_log_id IS NOT NULL "
            + "AND restore_action_id = #{actionId} AND source_type = #{sourceType} "
            + "AND source_id = #{sourceId} AND source_item_id = #{sourceItemId} "
            + "ORDER BY original_log_id FOR UPDATE")
    List<WmsInventoryLog> selectRestoreLogsForUpdate(@Param("actionId") Long actionId,
                                                     @Param("sourceType") String sourceType,
                                                     @Param("sourceId") Long sourceId,
                                                     @Param("sourceItemId") Long sourceItemId);

    /**
     * 释放恢复额度：退货作废后货已重新出库，额度要让回给后续作废动作
     *
     * @return 实际更新行数，0 表示额度已变化
     */
    @Update("UPDATE wms_inventory_log SET restored_qty = restored_qty - #{qty} "
            + "WHERE id = #{id} AND deleted = 0 AND restored_qty >= #{qty}")
    int decreaseRestoredQty(@Param("id") Long id, @Param("qty") BigDecimal qty);
}
