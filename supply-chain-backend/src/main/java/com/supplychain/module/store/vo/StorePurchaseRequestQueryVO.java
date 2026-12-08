package com.supplychain.module.store.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 门店要货单查询请求 VO
 *
 * @author supply-chain
 * @since 2026-06-10
 */
@Data
@Schema(description = "门店要货单查询请求")
public class StorePurchaseRequestQueryVO {

    @Schema(description = "状态筛选")
    private String status;

    @Schema(description = "只看未读的驳回单（首页待办用）：1-是", example = "1")
    private Integer rejectedUnread;

    @Schema(description = "关键词搜索（要货单号）")
    private String keyword;

    @Schema(description = "开始时间")
    private String startTime;

    @Schema(description = "结束时间")
    private String endTime;

    @Schema(description = "页码", example = "1")
    private Integer pageNum = 1;

    @Schema(description = "每页数量", example = "10")
    private Integer pageSize = 10;
}
