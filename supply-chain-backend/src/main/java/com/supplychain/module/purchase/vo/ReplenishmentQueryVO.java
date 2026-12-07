package com.supplychain.module.purchase.vo;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 管理端补货建议查询条件。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
public class ReplenishmentQueryVO {

    /** 门店 ID，为空时查全部门店 */
    private Long storeId;

    /** 0-数据不足 1-待处理 2-已采纳 3-已忽略 */
    private Integer status;

    /** 基准日起，含当日 */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    /** 基准日止，含当日 */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    /** 门店名称、商品编码或商品名称的模糊关键词 */
    private String keyword;
}
