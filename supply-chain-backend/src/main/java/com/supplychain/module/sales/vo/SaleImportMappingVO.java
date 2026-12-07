package com.supplychain.module.sales.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 销售导入确认入参：预览阶段确认过的表头映射与手工修正行。
 * 提交时不再调用模型，只按这份映射把文件重新解析一遍，保证预览看到的就是落库的结果。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@Schema(description = "销售导入确认入参")
public class SaleImportMappingVO {

    @Schema(description = "表头映射：文件原表头 → 系统固定列")
    private List<MappingItem> mappings = new ArrayList<>();

    @Schema(description = "手工修正：Excel 行号 → 指定商品ID，用于预览里没匹配上的商品")
    private List<RowOverride> overrides = new ArrayList<>();

    @Data
    @Schema(description = "单条表头映射")
    public static class MappingItem {

        @Schema(description = "文件里的原表头，逐字照抄")
        private String sourceHeader;

        @Schema(description = "系统固定列标识")
        private String targetColumn;

        public MappingItem() {
        }

        public MappingItem(String sourceHeader, String targetColumn) {
            this.sourceHeader = sourceHeader;
            this.targetColumn = targetColumn;
        }
    }

    @Data
    @Schema(description = "单行商品修正")
    public static class RowOverride {

        @Schema(description = "Excel 行号，与预览返回的行号一致")
        private Integer rowNum;

        @Schema(description = "手工指定的商品ID")
        private Long productId;
    }
}
