package com.supplychain.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 未读消息数统计 DTO
 *
 * @author supply-chain
 * @since 2026-06-01
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "未读消息数统计")
public class UnreadCountDTO {

    @Schema(description = "总未读数")
    private Long total;

    @Schema(description = "要货单相关通知未读数")
    private Long purchaseRequest;

    @Schema(description = "采购单相关通知未读数")
    private Long purchaseOrder;

    @Schema(description = "询价单相关通知未读数")
    private Long inquiry;

    @Schema(description = "系统通知未读数")
    private Long system;
}
