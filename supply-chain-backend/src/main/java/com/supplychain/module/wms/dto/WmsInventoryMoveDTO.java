package com.supplychain.module.wms.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 库存变动入参，InventoryMovementSupport 的唯一入口载体
 * changeQty 为带符号数量：入库为正、出库为负
 *
 * @author LiuShengDong
 * @since 2026-11-18
 */
@Data
@Builder
public class WmsInventoryMoveDTO {

    /**
     * 仓库ID，与 productId 共同确定要变动的库存行集合（同商品可有多批次），缺失时 move 直接抛错
     */
    private Long warehouseId;

    /**
     * 门店ID，冗余写入库存行与流水
     */
    private Long storeId;

    /**
     * 商品ID，缺失时 move 直接抛错
     */
    private Long productId;

    /**
     * 商品编码快照
     */
    private String productCode;

    /**
     * 商品名称快照，库存不足等提示文案会用到
     */
    private String productName;

    /**
     * 规格快照
     */
    private String specification;

    /**
     * 计量单位快照，字典 product_unit
     */
    private String unit;

    /**
     * 变动类型，取 StatusEnum.WmsChangeType 编码
     */
    private String changeType;

    /**
     * 带符号变动数量：入库为正、出库为负；为空或 0 时本次变动直接跳过
     */
    private BigDecimal changeQty;

    /**
     * 本次入库的成本单价，只有正数变动使用；为空或非正数时沿用库存行现有均价
     */
    private BigDecimal unitCost;

    /**
     * 批次号：入库由系统生成后传入；出库只有 forceBatch=true 时才只从该批次扣减，否则忽略本字段按有效期先到期先出
     */
    private String batchNo;

    /**
     * 是否严格按 batchNo 扣减：退货与作废回原批次时置 true，空批次也是有效目标，不走先到期先出
     */
    private Boolean forceBatch;

    /**
     * 生产日期，仅入库落账使用
     */
    private LocalDate productionDate;

    /**
     * 有效期至，仅入库落账使用；出库的批次有效期取自库存行
     */
    private LocalDate expiryDate;

    /**
     * 入库来源供应商，仅入库落账使用
     */
    private Long supplierId;

    /**
     * 来源单据类型，如 wms_inbound_order
     */
    private String sourceType;

    /**
     * 来源单据ID
     */
    private Long sourceId;

    /**
     * 来源单据编号
     */
    private String sourceNo;

    /**
     * 来源单据明细ID，真实出库流水必须带，退货与作废据此回到原批次
     */
    private Long sourceItemId;

    /**
     * 恢复动作关联的原出库流水ID，只有退货与作废回填
     */
    private Long originalLogId;

    /**
     * 恢复动作ID，与 originalLogId 组成同一动作唯一约束
     */
    private Long restoreActionId;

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

    /**
     * 备注，写入流水
     */
    private String remark;
}
