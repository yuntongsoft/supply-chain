package com.supplychain.module.wms.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 原出库批次恢复入参：退货与作废把库存按当初消耗的批次逐条补回
 * 原流水额度不足或未核实（存量未回填）时，剩余数量按调用方给的成本快照补进未分批库存行
 *
 * @author supply-chain
 * @since 2026-12-13
 */
@Data
@Builder
public class WmsStockRestoreDTO {

    /**
     * 恢复入库的仓库ID
     */
    private Long warehouseId;

    /**
     * 门店ID，冗余写入库存行与流水
     */
    private Long storeId;

    /**
     * 商品ID
     */
    private Long productId;

    /**
     * 商品编码快照，仅无原流水可回时用于补登
     */
    private String productCode;

    /**
     * 商品名称快照，仅无原流水可回时用于补登
     */
    private String productName;

    /**
     * 规格快照，仅无原流水可回时用于补登
     */
    private String specification;

    /**
     * 计量单位快照，仅无原流水可回时用于补登
     */
    private String unit;

    /**
     * 本次写入流水的变动类型：14-出库作废回滚、16-销售退货入库；退货作废回冲时传 13
     */
    private String changeType;

    /**
     * 无原流水可回时的成本单价；为空或非正数时沿用库存行现有均价
     */
    private BigDecimal unitCost;

    /**
     * 原出库单据类型：wms_outbound_order / sale_order
     */
    private String originSourceType;

    /**
     * 原出库单据ID
     */
    private Long originSourceId;

    /**
     * 原出库明细ID，销售退货与销售作废按此定位；出库作废按商品与批次定位，传空
     */
    private Long originSourceItemId;

    /**
     * 原出库批次；传空表示不按批次过滤，只在出库明细没有批次快照的存量单据上使用
     */
    private String originBatchNo;

    /**
     * 本次恢复来源单据类型，如 sale_return_order、sale_order、wms_outbound_order
     */
    private String restoreSourceType;

    /**
     * 本次恢复来源单据ID
     */
    private Long restoreSourceId;

    /**
     * 本次恢复来源单据编号
     */
    private String restoreSourceNo;

    /**
     * 本次恢复来源单据明细ID
     */
    private Long restoreSourceItemId;

    /**
     * 恢复动作唯一键，同一动作重放不再二次回补
     */
    private String actionKey;

    /**
     * 请求恢复数量，必须大于 0
     */
    private BigDecimal requestedQty;

    /**
     * 操作人ID
     */
    private Long operatorId;

    /**
     * 操作人名称
     */
    private String operatorName;

    /**
     * 业务发生时间，为空时取当前时间
     */
    private LocalDateTime operateTime;
}
