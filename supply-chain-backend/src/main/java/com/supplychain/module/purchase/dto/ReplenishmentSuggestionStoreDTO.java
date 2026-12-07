package com.supplychain.module.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 门店端看到的补货建议行。说明文案由服务端按固定模板拼装，
 * 类里不定义模型依据字段——那是 LLM 自由文本，容易写出进价、毛利这类门店端不能看的话。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@Schema(description = "门店补货建议")
public class ReplenishmentSuggestionStoreDTO {

    @Schema(description = "建议行 ID，按建议填充时回传")
    private Long id;

    @Schema(description = "商品 ID")
    private Long productId;

    @Schema(description = "商品名称")
    private String productName;

    @Schema(description = "商品编码")
    private String productCode;

    @Schema(description = "规格")
    private String specification;

    @Schema(description = "单位")
    private String unit;

    @Schema(description = "建议补货数量")
    private BigDecimal suggestedQty;

    /** 0-数据不足 1-待处理 2-已采纳 3-已忽略 */
    @Schema(description = "建议状态，2/3 只用于显示已处理")
    private Integer status;

    @Schema(description = "测算日期")
    private LocalDate asOfDate;

    @Schema(description = "固定模板说明")
    private String text;
}
