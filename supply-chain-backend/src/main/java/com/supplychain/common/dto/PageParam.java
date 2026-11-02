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

    /**
     * 页码兜底：非法值按第一页处理
     *
     * @return 有效页码
     */
    public Integer getPageNum() {
        return pageNum == null || pageNum < 1 ? 1 : pageNum;
    }

    /**
     * 每页数量兜底：限制在 1~100，防止超大分页拖垮查询
     *
     * @return 有效每页数量
     */
    public Integer getPageSize() {
        if (pageSize == null || pageSize < 1) {
            return 10;
        }
        return Math.min(pageSize, 100);
    }
}
