package com.supplychain.module.finance.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 应付台账查询参数
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@Schema(description = "应付台账查询参数")
public class PayableQueryVO {

    @Schema(description = "供应商ID，留空查全部供应商")
    private Long supplierId;

    @Schema(description = "关键字，按供应商名称模糊匹配")
    private String keyword;

    @Schema(description = "只看还有未付余额的供应商")
    private Boolean onlyUnpaid;
}
