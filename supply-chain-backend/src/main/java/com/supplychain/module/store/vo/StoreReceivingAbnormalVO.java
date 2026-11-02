package com.supplychain.module.store.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;
import java.util.List;

/**
 * 门店提交异常工单请求 VO
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@Schema(description = "门店提交异常工单请求")
public class StoreReceivingAbnormalVO {

    @NotBlank(message = "异常类型不能为空")
    @Schema(description = "异常类型：SHORTAGE-缺货，DAMAGE-破损，WRONG-错发", required = true)
    private String abnormalType;

    @Schema(description = "问题商品列表")
    private List<ItemProblemVO> items;

    @NotBlank(message = "问题描述不能为空")
    @Schema(description = "问题描述", required = true)
    private String description;

    @Schema(description = "图片URL列表")
    private List<String> images;

    @Data
    @Schema(description = "问题商品")
    public static class ItemProblemVO {
        @Schema(description = "采购单明细ID")
        private Long orderItemId;

        @Schema(description = "问题说明")
        private String problemDesc;
    }
}
