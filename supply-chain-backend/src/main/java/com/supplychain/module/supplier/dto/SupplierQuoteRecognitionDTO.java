package com.supplychain.module.supplier.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 供应商端报价识别结果。
 *
 * <p>出参类里没有依据文本字段：门店端与供应商端不下发模型生成的自由文本，
 * 行级 {@code note} 是服务端按固定模板拼的确认提示，不是模型原文。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@Builder
@Schema(description = "供应商报价识别结果")
public class SupplierQuoteRecognitionDTO {

    @Schema(description = "询价单ID")
    private Long inquiryId;

    /** IMAGE-图片走视觉模型，PDF-PDF 页图走视觉模型，SHEET-表格本地解析 */
    @Schema(description = "识别通道：IMAGE、PDF、SHEET")
    private String channel;

    /** READY-模型产出，LOCAL-表格全靠本地别名，HEADER_MAPPED-表格经模型认列，其余是 AiErrorCode 名 */
    @Schema(description = "识别结果码，前端按码给态")
    private String aiReason;

    /** 失败时是给供应商的下一步动作；识别成功时只在有补充要说时给，例如 PDF 只读了前几页 */
    @Schema(description = "一句话说明：失败原因与处置，或成功后的补充提示（如 PDF 超页），无内容时为 null")
    private String aiMessage;

    /** 本次 ai_task_log 行 ID，提交报价时原样带回用于回写采纳；表格纯本地解析没有调用，一件值都没预填上时同样为 null */
    @Schema(description = "AI 任务ID，提交报价时带回；没有可回写的预填值时为 null")
    private Long aiTaskId;

    @Schema(description = "按询价明细给出的预填行")
    private List<Suggestion> items;

    @Schema(description = "附件里没对上任一明细的行，逐条回显原文")
    private List<Unmatched> unmatched;

    @Data
    @Builder
    @Schema(description = "一条询价明细的预填值")
    public static class Suggestion {

        @Schema(description = "询价明细ID，回填的定位键")
        private Long inquiryItemId;

        @Schema(description = "商品ID")
        private Long productId;

        @Schema(description = "商品编码")
        private String productCode;

        @Schema(description = "商品名称")
        private String productName;

        @Schema(description = "规格")
        private String specification;

        @Schema(description = "单位")
        private String unit;

        /** 识别不到即为 null，前端保持原值不覆盖 */
        @Schema(description = "识别出的单价")
        private BigDecimal unitPrice;

        @Schema(description = "识别出的最大供货量")
        private BigDecimal maxSupplyQuantity;

        /** warranty_plan 字典里的码，认不出为 null */
        @Schema(description = "质保方案码")
        private String warranty;

        @Schema(description = "附件里的备注原文")
        private String remark;

        @Schema(description = "本行需人工确认的固定模板提示")
        private String note;
    }

    @Data
    @Builder
    @Schema(description = "附件里未能对应到询价明细的行")
    public static class Unmatched {

        @Schema(description = "附件里的商品名称或编码")
        private String sourceName;

        @Schema(description = "没对上的原因")
        private String reason;
    }
}
