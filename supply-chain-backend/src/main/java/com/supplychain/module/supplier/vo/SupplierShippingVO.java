package com.supplychain.module.supplier.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 供应商发货请求 VO
 *
 * @author supply-chain
 * @since 2026-06-19
 */
@Data
@Schema(description = "供应商发货请求")
public class SupplierShippingVO {

    @Schema(description = "各门店发货详情")
    private List<ShipDetail> shipDetails;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "门店发货详情")
    public static class ShipDetail {
        
        @Schema(description = "门店ID")
        private Long storeId;

        @Schema(description = "配送方式（继承自报价单：EXPRESS-快递配送, LOGISTICS-物流配送, SELF_PICKUP-自提, DOOR_TO_DOOR-送货上门）")
        private String deliveryType;

        @Schema(description = "物流公司（三方快递时必填）")
        private String logisticsCompany;

        @Schema(description = "物流单号（三方快递时必填）")
        private String trackingNo;

        @Schema(description = "备注（自配送时可填写）")
        private String remark;
    }
}
