package com.supplychain.module.wms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.wms.entity.WmsStockRestoreAction;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;

/**
 * 原出库恢复动作 Mapper
 *
 * @author supply-chain
 * @since 2026-12-12
 */
@Mapper
public interface WmsStockRestoreActionMapper extends BaseMapper<WmsStockRestoreAction> {

    /**
     * 登记恢复动作；action_key 唯一，重复登记返回 0 行，调用方据此判定该动作已执行过
     *
     * @return 实际插入行数
     */
    @Insert("INSERT IGNORE INTO wms_stock_restore_action "
            + "(action_key, source_type, source_id, source_no, source_item_id, requested_qty, restored_qty) "
            + "VALUES (#{actionKey}, #{sourceType}, #{sourceId}, #{sourceNo}, #{sourceItemId}, "
            + "#{requestedQty}, #{restoredQty})")
    int insertIgnore(@Param("actionKey") String actionKey, @Param("sourceType") String sourceType,
                     @Param("sourceId") Long sourceId, @Param("sourceNo") String sourceNo,
                     @Param("sourceItemId") Long sourceItemId, @Param("requestedQty") BigDecimal requestedQty,
                     @Param("restoredQty") BigDecimal restoredQty);

    /**
     * 按动作唯一键取登记行，动作重放时用于返回首次登记的实际恢复量
     */
    @Select("SELECT * FROM wms_stock_restore_action WHERE action_key = #{actionKey}")
    WmsStockRestoreAction selectByActionKey(@Param("actionKey") String actionKey);

    /**
     * 回填实际恢复数量；0 表示确无原出库可回，由调用方按旧口径补登
     *
     * @return 实际更新行数
     */
    @Update("UPDATE wms_stock_restore_action SET restored_qty = #{restoredQty} WHERE action_key = #{actionKey}")
    int complete(@Param("actionKey") String actionKey, @Param("restoredQty") BigDecimal restoredQty);
}
