package com.supplychain.module.wms.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.wms.dto.WmsCostReportDTO;
import com.supplychain.module.wms.dto.WmsInventoryDTO;
import com.supplychain.module.wms.dto.WmsInventoryLogDTO;
import com.supplychain.module.wms.dto.WmsInventorySummaryDTO;
import com.supplychain.module.wms.vo.WmsCostReportQueryVO;
import com.supplychain.module.wms.vo.WmsInventoryLogQueryVO;

/**
 * 库存查询 Service
 *
 * @author supply-chain
 * @since 2026-11-18
 */
public interface WmsInventoryService {

    /**
     * 分页查询库存
     *
     * @param param   分页参数
     * @param storeId 门店ID，为空表示全部门店（管理端）
     * @param keyword 商品名称或编码模糊词
     * @param batchNo 批次号模糊词，为空不过滤
     * @return 库存分页结果
     */
    PageResult<WmsInventoryDTO> pageInventory(PageParam param, Long storeId, String keyword, String batchNo);

    /**
     * 库存汇总统计
     *
     * @param storeId 门店ID，为空表示全部门店（管理端）
     * @return 在库种类数与数量合计
     */
    WmsInventorySummaryDTO summary(Long storeId);

    /**
     * 分页查询库存流水
     *
     * @param param 分页参数
     * @param query 过滤条件
     * @return 流水分页结果
     */
    PageResult<WmsInventoryLogDTO> pageLogs(PageParam param, WmsInventoryLogQueryVO query);

    /**
     * 库存成本报表：当前库存成本与期间出入库、报损、盘盈亏成本
     *
     * @param query 门店与流水时间过滤条件
     * @return 按门店与商品汇总的成本明细及金额合计
     */
    WmsCostReportDTO costReport(WmsCostReportQueryVO query);
}
