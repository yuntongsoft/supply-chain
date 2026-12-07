package com.supplychain.module.purchase.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 重复或并行在途的单据行：给审核人一个能点进去核对的落点，只回单据号与数量，
 * 不回门店名与供应商名（这两项页面本来就有）
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class ApprovalDocRowDTO {

    private Long storeId;

    private Long productId;

    private Long docId;

    private String docNo;

    private BigDecimal quantity;
}
