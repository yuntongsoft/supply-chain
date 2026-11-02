package com.supplychain.common.dto;

import lombok.Data;

/**
 * 分页参数类
 * 兼容前端 page/size 和后端 pageNum/pageSize 两种命名
 *
 * @author supply-chain
 * @since 2026-05-15
 */
@Data
public class PageParam {

    /**
     * 当前页码，默认1
     */
    private Integer pageNum = 1;

    /**
     * 每页大小，默认10
     */
    private Integer pageSize = 10;

    /**
     * 兼容前端的page
     */
    public void setPage(Integer page) {
        if (page != null) {
            this.pageNum = page;
        }
    }

    /**
     * 兼容前端的size
     */
    public void setSize(Integer size) {
        if (size != null) {
            this.pageSize = size;
        }
    }
}
