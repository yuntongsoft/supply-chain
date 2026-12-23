package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 收货明细 DTO
 *
 * @author LiuShengDong
 * @since 2026-06-11
 */
@Data
@Schema(description = "收货明细")
public class ReceivingItemDTO {

    @Schema(description = "明细ID")
    private Long id;

    @Schema(description = "收货记录ID")
    private Long receivingId;

    @Schema(description = "采购单明细ID")
    private Long orderItemId;

    @Schema(description = "商品ID")
    private Long productId;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "商品编码")
    private String productCode;

    @Schema(description = "规格")
    private String specification;

    @Schema(description = "单位")
    private String unit;

    @Schema(description = "批次号，收货入库时由系统生成")
    private String batchNo;

    @Schema(description = "生产日期，门店可选填")
    private LocalDate productionDate;

    @Schema(description = "有效期至，按商品保质期由生产日期推算")
    private LocalDate expiryDate;

    @Schema(description = "应收数量")
    private BigDecimal orderedQuantity;

    @Schema(description = "供应商实发数量")
    private BigDecimal shippedQuantity;

    @Schema(description = "实收数量")
    private BigDecimal actualQuantity;

    @Schema(description = "破损数量")
    private BigDecimal damagedQuantity;

    @Schema(description = "缺货数量")
    private BigDecimal shortageQuantity;

    @Schema(description = "收货结果：0-正常，1-异常")
    private String result;

    @Schema(description = "备注")
    private String remark;
}
