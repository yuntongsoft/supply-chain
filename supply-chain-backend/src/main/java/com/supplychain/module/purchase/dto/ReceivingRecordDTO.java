package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 收货记录 DTO
 *
 * @author supply-chain
 * @since 2026-06-11
 */
@Data
@Schema(description = "收货记录")
public class ReceivingRecordDTO {

    @Schema(description = "收货记录ID")
    private Long id;

    @Schema(description = "采购单ID")
    private Long orderId;

    @Schema(description = "门店ID")
    private Long storeId;

    @Schema(description = "门店名称")
    private String storeName;

    @Schema(description = "收货时间")
    private LocalDateTime receivingTime;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "操作人ID")
    private Long operatorId;

    @Schema(description = "操作人姓名")
    private String operatorName;

    @Schema(description = "状态")
    private Integer status;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "收货明细列表")
    private List<ReceivingItemDTO> items;
}
