package com.supplychain.module.purchase.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 要货明细 Excel 导入结果
 */
@Data
public class ImportAggregateResultVO {

    private boolean success;

    private int totalRows;

    private int importedRows;

    private List<ImportError> errors = new ArrayList<>();

    private String aggregateNo;

    @Data
    public static class ImportError {
        private int rowNum;
        private String storeCode;
        private String productCode;
        private String message;

        public ImportError(int rowNum, String storeCode, String productCode, String message) {
            this.rowNum = rowNum;
            this.storeCode = storeCode;
            this.productCode = productCode;
            this.message = message;
        }
    }
}
