package com.supplychain.module.finance.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 结算明细行
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@Schema(description = "结算明细行")
public class FinanceBillItemDTO {

    @Schema(description = "结算明细ID")
    private Long id;

    @Schema(description = "采购单ID，整单核销时为空")
    private Long orderId;

    @Schema(description = "采购单明细ID，行级三单匹配的键")
    private Long orderItemId;

    @Schema(description = "关联采购单号，仅详情接口回填")
    private String orderNo;

    @Schema(description = "商品ID")
    private Long productId;

    @Schema(description = "商品名称快照")
    private String productName;

    @Schema(description = "本次涉及数量，按金额登记时为空")
    private BigDecimal quantity;

    @Schema(description = "本行含税金额")
    private BigDecimal amount;

    @Schema(description = "已写入的台账行ID，为空表示该金额未入台账")
    private Long ledgerId;

    @Schema(description = "备注")
    private String remark;
}
