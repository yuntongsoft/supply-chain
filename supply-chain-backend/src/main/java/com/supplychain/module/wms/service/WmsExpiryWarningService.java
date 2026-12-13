package com.supplychain.module.wms.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.wms.dto.WmsExpirySummaryDTO;
import com.supplychain.module.wms.dto.WmsExpiryWarningDTO;

/**
 * 临期预警查询 Service
 *
 * @author supply-chain
 * @since 2026-12-13
 */
public interface WmsExpiryWarningService {

    /**
     * 临期预警批次列表，已过期批次不受预警窗口限制
     *
     * @param param    分页参数
     * @param warnDays 预警提前天数，空取 30，超出 1~365 按边界收敛
     * @return 临期预警分页结果
     */
    PageResult<WmsExpiryWarningDTO> pageWarning(PageParam param, Integer warnDays);

    /**
     * 临期预警汇总，与列表同窗同口径
     *
     * @param warnDays 预警提前天数，空取 30，超出 1~365 按边界收敛
     * @return 已过期 / 7 天内 / 预警期内批次数
     */
    WmsExpirySummaryDTO summary(Integer warnDays);
}
