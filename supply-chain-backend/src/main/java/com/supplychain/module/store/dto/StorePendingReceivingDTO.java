package com.supplychain.module.store.dto;

import com.supplychain.module.purchase.dto.PendingReceivingItemDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 门店待收货订单 DTO（包含商品明细）
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Data
@Schema(description = "门店待收货订单")
public class StorePendingReceivingDTO {

    @Schema(description = "采购单ID")
    private Long id;

    @Schema(description = "采购单号")
    private String orderNo;

    @Schema(description = "供应商名称")
    private String supplierName;

    @Schema(description = "状态")
    private String status;

    @Schema(description = "发货时间")
    private LocalDateTime shipTime;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "商品明细列表")
    private List<PendingReceivingItemDTO> items;

    @Schema(description = "商品摘要（第一个商品名称 + 等N项）")
    private String goodsSummary;

    @Schema(description = "总金额")
    private BigDecimal totalAmount;

    @Schema(description = "最近一次收货时间")
    private LocalDateTime receiptTime;

    @Schema(description = "最近一次收货状态：0-待收货 1-已收货 2-部分收货 3-异常")
    private String receiptStatus;

    @Schema(description = "异常类型")
    private String abnormalType;

    @Schema(description = "异常状态：0-待处理 1-处理中 2-已解决 3-已关闭 4-已升级")
    private String abnormalStatus;

    @Schema(description = "异常处理方式")
    private String resolveMethod;

    @Schema(description = "异常处理结果")
    private String handleResult;

    @Schema(description = "管理员处理备注")
    private String adminRemark;
}
