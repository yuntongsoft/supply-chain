package com.supplychain.module.sales.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 销售单 Excel 导入结果
 * 同一外部单号的多行合并成一张销售单；整批事务落库，任一行校验失败或库存不足都会整批回滚
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Data
@Schema(description = "销售单 Excel 导入结果")
public class SaleImportResultVO {

    @Schema(description = "是否导入成功，无任何错误行时为 true")
    private boolean success;

    @Schema(description = "Excel 数据总行数（不含表头）")
    private int totalRows;

    @Schema(description = "成功导入的销售单数")
    private int importedOrders;

    @Schema(description = "成功导入的明细行数")
    private int importedRows;

    @Schema(description = "因外部单号已存在而跳过的销售单数")
    private int skippedOrders;

    @Schema(description = "本次生成的销售单号")
    private List<String> saleNos = new ArrayList<>();

    @Schema(description = "导入失败的行明细")
    private List<ImportError> errors = new ArrayList<>();

    /**
     * 单行导入错误信息
     */
    @Data
    @Schema(description = "单行导入错误信息")
    public static class ImportError {

        @Schema(description = "Excel 中的行号，从 1 开始（不含表头）")
        private int rowNum;

        @Schema(description = "外部单号")
        private String externalNo;

        @Schema(description = "门店编码")
        private String storeCode;

        @Schema(description = "商品编码")
        private String productCode;

        @Schema(description = "失败原因")
        private String message;

        public ImportError(int rowNum, String externalNo, String storeCode, String productCode, String message) {
            this.rowNum = rowNum;
            this.externalNo = externalNo;
            this.storeCode = storeCode;
            this.productCode = productCode;
            this.message = message;
        }
    }
}
