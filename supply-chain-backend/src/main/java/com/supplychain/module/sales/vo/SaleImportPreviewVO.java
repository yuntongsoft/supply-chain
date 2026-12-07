package com.supplychain.module.sales.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 销售导入预检结果：只读，不写业务表。给出的映射可回传给导入接口，
 * 出问题的行逐条列出，未匹配商品的行允许在页面上手工指定，避免静默丢行。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@Schema(description = "销售导入预检结果")
public class SaleImportPreviewVO {

    @Schema(description = "按当前映射能否直接导入：无缺列、无结构错误、无未匹配商品")
    private boolean readyToImport;

    @Schema(description = "Excel 数据总行数（不含表头）")
    private int totalRows;

    @Schema(description = "可正常导入的行数")
    private int okRows;

    @Schema(description = "字段校验失败的行数，需修改文件后重传")
    private int invalidRows;

    @Schema(description = "商品未匹配的行数，可在预览里手工指定商品")
    private int unmatchedRows;

    @Schema(description = "已确认的表头映射")
    private List<SaleImportMappingVO.MappingItem> mappings = new ArrayList<>();

    @Schema(description = "未识别的表头，只做展示，不会送模型")
    private List<String> unmappedHeaders = new ArrayList<>();

    @Schema(description = "缺失的必需列（中文名）")
    private List<String> missingColumns = new ArrayList<>();

    @Schema(description = "有问题的行，按行号升序")
    private List<PreviewRow> problemRows = new ArrayList<>();

    @Schema(description = "表头识别来源：LOCAL 本地认列 / AI 模型补认 / AI_DISABLED 等不可用原因")
    private String aiStatus;

    @Schema(description = "表头识别的一句说明，为空表示无需说明")
    private String aiMessage;

    @Schema(description = "整体结论，缺列时给出下一步动作")
    private String message;

    @Data
    @Schema(description = "预检问题行")
    public static class PreviewRow {

        @Schema(description = "Excel 行号，与导入错误、手工修正使用同一口径")
        private int rowNum;

        @Schema(description = "INVALID 字段错误 / PRODUCT_UNMATCHED 商品未匹配")
        private String status;

        @Schema(description = "问题说明")
        private String message;

        private String externalNo;

        private String storeCode;

        private String productCode;

        private String productName;

        private String specification;

        @Schema(description = "原始数量文本，仅用于核对")
        private String qtyText;
    }
}
