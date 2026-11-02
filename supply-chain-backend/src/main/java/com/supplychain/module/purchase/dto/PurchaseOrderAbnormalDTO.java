package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 异常记录 DTO
 *
 * @author supply-chain
 * @since 2026-06-09
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "异常记录")
public class PurchaseOrderAbnormalDTO {

    @Schema(description = "异常ID")
    private Long id;

    @Schema(description = "采购单ID")
    private Long orderId;

    @Schema(description = "采购单号")
    private String orderNo;

    @Schema(description = "供应商名称")
    private String supplierName;

    @Schema(description = "异常类型编码")
    private String abnormalType;

    @Schema(description = "异常描述")
    private String description;

    @Schema(description = "处理方式编码")
    private String handleMethod;

    @Schema(description = "处理结果")
    private String handleResult;

    @Schema(description = "异常状态编码")
    private String abnormalStatus;

    @Schema(description = "证据图片(JSON数组)")
    private String evidenceImages;

    @Schema(description = "证据文件(JSON数组)")
    private String evidenceFiles;

    @Schema(description = "供应商回复")
    private String supplierResponse;

    @Schema(description = "供应商回复时间")
    private LocalDateTime supplierResponseTime;

    @Schema(description = "管理员备注")
    private String adminRemark;

    @Schema(description = "管理员处理时间")
    private LocalDateTime adminHandleTime;

    @Schema(description = "退款金额")
    private BigDecimal refundAmount;

    @Schema(description = "赔偿金额")
    private BigDecimal compensationAmount;

    @Schema(description = "解决时间")
    private LocalDateTime resolveTime;

    @Schema(description = "解决方式")
    private String resolveMethod;

    @Schema(description = "升级次数")
    private Integer escalationCount;

    @Schema(description = "最后升级时间")
    private LocalDateTime lastEscalationTime;

    @Schema(description = "操作人ID")
    private Long operatorId;

    @Schema(description = "操作人姓名")
    private String operatorName;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;
}
