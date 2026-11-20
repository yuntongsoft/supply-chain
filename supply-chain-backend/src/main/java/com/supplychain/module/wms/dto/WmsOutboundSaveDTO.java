package com.supplychain.module.wms.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 出库单登记入参
 * 管理端与门店端共用；门店端的 storeId 由登录态覆盖，不接受前端传入
 *
 * @author supply-chain
 * @since 2026-11-19
 */
@Data
@Schema(description = "出库单登记入参")
public class WmsOutboundSaveDTO {

    @Schema(description = "门店ID，管理端必填；门店端由登录态决定")
    private Long storeId;

    @Schema(description = "出库类型：1-采购退货 3-其他出库 4-报损出库 5-领用出库")
    private String outboundType;

    @Schema(description = "采购单ID，采购退货必填")
    private Long orderId;

    @Schema(description = "证据图片文件ID的JSON数组字符串，报损建议上传")
    private String evidenceImages;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "出库明细")
    private List<Item> items;

    /**
     * 出库明细行入参，商品编码/名称/规格/单位由后端按商品资料快照
     */
    @Data
    @Schema(description = "出库明细行入参")
    public static class Item {

        @Schema(description = "商品ID")
        private Long productId;

        @Schema(description = "采购单明细ID，采购退货必填")
        private Long orderItemId;

        @Schema(description = "出库数量，需大于 0")
        private BigDecimal outboundQty;

        @Schema(description = "单价，留空时依次取最近合格入库价与商品参考成本；采购退货一律取采购明细单价")
        private BigDecimal unitPrice;

        @Schema(description = "备注")
        private String remark;
    }
}
