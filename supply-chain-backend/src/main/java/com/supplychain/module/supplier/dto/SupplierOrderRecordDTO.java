package com.supplychain.module.supplier.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "供应商业务订单记录")
public class SupplierOrderRecordDTO {

    @Schema(description = "采购单ID")
    private Long id;

    @Schema(description = "采购单号")
    private String orderNo;

    @Schema(description = "商品摘要")
    private String productSummary;

    @Schema(description = "商品数量")
    private Integer itemCount;

    @Schema(description = "订单金额")
    private BigDecimal totalAmount;

    @Schema(description = "下单时间")
    private String createTime;

    @Schema(description = "订单状态")
    private String status;
}
