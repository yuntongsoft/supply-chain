package com.supplychain.module.purchase.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 采购单创建请求VO
 * 支持多供应商采购，指定每个供应商的实际采购数量
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@Schema(description = "采购单创建请求")
public class PurchaseOrderCreateVO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "询价单ID")
    @NotNull(message = "询价单ID不能为空")
    private Long inquiryId;

    @Valid
    @Schema(description = "下单前需要同步的采购价，可为空")
    private List<PurchasePriceUpdateItem> priceUpdates;
}
