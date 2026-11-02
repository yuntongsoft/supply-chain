package com.supplychain.module.dashboard.service;

import com.supplychain.module.dashboard.dto.DashboardDTO;

/**
 * 首页看板 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-23
 */
public interface DashboardService {

    /**
     * 获取首页统计数据（待审数、询价中、待履约、异常数等）
     */
    DashboardDTO getStatistics();
}
