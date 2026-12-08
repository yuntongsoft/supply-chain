package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 可直接采购的要货单 DTO：审核通过后仍有未询价、没被买满的需求行
 *
 * @author supply-chain
 * @since 2026-12-08
 */
@Data
@Schema(description = "可直接采购的要货单")
public class ManualPurchaseRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "要货单ID")
    private Long requestId;

    @Schema(description = "要货单号")
    private String requestNo;

    @Schema(description = "门店名称")
    private String storeName;

    @Schema(description = "期望到货时间")
    private LocalDateTime expectedArrivalTime;

    @Schema(description = "还有剩余需求的商品行数")
    private Integer openItemCount;
}
