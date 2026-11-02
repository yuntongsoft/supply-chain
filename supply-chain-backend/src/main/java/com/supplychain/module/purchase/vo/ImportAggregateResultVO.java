package com.supplychain.module.purchase.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 要货明细 Excel 导入结果
 *
 * @author supply-chain
 * @since 2026-06-10
 */
@Data
public class ImportAggregateResultVO {

    /**
     * 是否导入成功，无任何错误行时为 true
     */
    private boolean success;

    /**
     * Excel 数据总行数（不含表头）
     */
    private int totalRows;

    /**
     * 成功导入的明细行数
     */
    private int importedRows;

    /**
     * 导入失败的行明细
     */
    private List<ImportError> errors = new ArrayList<>();

    /**
     * 本次导入生成或关联的需求汇总单号
     */
    private String aggregateNo;

    /**
     * 单行导入错误信息
     */
    @Data
    public static class ImportError {
        /**
         * Excel 中的行号，从 1 开始
         */
        private int rowNum;
        /**
         * 门店编码
         */
        private String storeCode;
        /**
         * 商品编码
         */
        private String productCode;
        /**
         * 失败原因
         */
        private String message;

        /**
         * 构造单行导入错误
         *
         * @param rowNum      Excel 行号
         * @param storeCode   门店编码
         * @param productCode 商品编码
         * @param message     失败原因
         */
        public ImportError(int rowNum, String storeCode, String productCode, String message) {
            this.rowNum = rowNum;
            this.storeCode = storeCode;
            this.productCode = productCode;
            this.message = message;
        }
    }
}
