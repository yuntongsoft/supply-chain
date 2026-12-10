package com.supplychain.module.supplier.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;

/**
 * 供应商提交报价请求 VO
 *
 * @author supply-chain
 * @since 2026-06-23
 */
@Data
@Schema(description = "供应商提交报价请求")
public class SupplierQuoteSubmitVO {

    @NotNull(message = "询价单ID不能为空")
    @Schema(description = "询价单ID", required = true)
    private Long inquiryId;

    @Schema(description = "供货周期")
    private String supplyCycle;

    @Schema(description = "交货方式")
    private String deliveryMode;

    @Schema(description = "售后服务说明")
    private String afterSaleDesc;

    @NotEmpty(message = "报价明细不能为空")
    @Schema(description = "报价明细列表", required = true)
    private List<QuoteItemVO> items;

    /** 报价识别草稿回填后提交时带回，手工填写不传 */
    @Schema(description = "AI 草稿任务ID，用于回写采纳")
    private Long aiTaskId;

    @Data
    @Schema(description = "报价明细项")
    public static class QuoteItemVO {
        @NotNull(message = "询价明细ID不能为空")
        @Schema(description = "询价明细ID", required = true)
        private Long inquiryItemId;

        @NotNull(message = "商品ID不能为空")
        @Schema(description = "商品ID", required = true)
        private Long productId;

        @Schema(description = "商品名称")
        private String productName;

        @Schema(description = "商品编码")
        private String productCode;

        @Schema(description = "规格")
        private String specification;

        @Schema(description = "单位")
        private String unit;

        @NotNull(message = "单价不能为空")
        @DecimalMin(value = "0.01", message = "单价必须大于0")
        @Digits(integer = 8, fraction = 4, message = "单价最多8位整数、4位小数")
        @Schema(description = "单价", required = true)
        private BigDecimal unitPrice;

        @NotNull(message = "数量不能为空")
        @DecimalMin(value = "0", message = "数量不能为负数")
        @Digits(integer = 8, fraction = 2, message = "数量最多8位整数、2位小数")
        @Schema(description = "数量", required = true)
        private BigDecimal quantity;

        @NotNull(message = "最大供货数量不能为空")
        @DecimalMin(value = "0.01", message = "最大供货数量必须大于0")
        @Digits(integer = 8, fraction = 2, message = "最大供货数量最多8位整数、2位小数")
        @Schema(description = "数量", required = true)
        private BigDecimal maxSupplyQuantity;

        @Schema(description = "质保期")
        private String warranty;

        @Schema(description = "备注")
        private String remark;

        /** 商品图片 ID 列表 */
        @Schema(description= "商品图片 ID 列表")
        private List<Long> productImage;

        /** 商品视频 ID 列表 */
        @Schema(description= "商品视频 ID 列表")
        private List<Long> productVideo;
    }

}
