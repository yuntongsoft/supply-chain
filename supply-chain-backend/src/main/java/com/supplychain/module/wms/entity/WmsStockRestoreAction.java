package com.supplychain.module.wms.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 原出库恢复动作凭证，对应 wms_stock_restore_action 表
 * 退货与作废回补原批次时先凭 action_key 唯一键登记，同一动作重放不会二次回补库存
 *
 * @author supply-chain
 * @since 2026-12-12
 */
@Data
@TableName("wms_stock_restore_action")
public class WmsStockRestoreAction {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 业务恢复动作唯一键，由业务层按「来源类型:来源ID:来源明细ID:动作类型」拼装
     */
    private String actionKey;

    /**
     * 恢复来源单据类型：wms_outbound_order/sale_order
     */
    private String sourceType;

    /**
     * 恢复来源单据ID
     */
    private Long sourceId;

    /**
     * 恢复来源单据编号
     */
    private String sourceNo;

    /**
     * 恢复来源单据明细ID
     */
    private Long sourceItemId;

    /**
     * 请求恢复数量；为空表示恢复该明细全部剩余额度
     */
    private BigDecimal requestedQty;

    /**
     * 由原出库流水补回的数量，不含无流水可回时按未分批补登的部分；
     * 为空表示未完成，0 表示确无出库可恢复
     */
    private BigDecimal restoredQty;

    private LocalDateTime createTime;
}
