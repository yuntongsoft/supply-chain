package com.supplychain.module.dashboard.service;

import com.supplychain.module.dashboard.dto.DashboardDTO;

import java.time.LocalDate;

/**
 * 首页看板 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-23
 */
public interface DashboardService {

    /**
     * 获取首页看板数据（分组待办卡片、待办事项、采购趋势、品类金额分布）
     *
     * @param startDate 统计起始日期，为空时取结束日所在月首日
     * @param endDate   统计结束日期，为空时取今天
     */
    DashboardDTO getStatistics(LocalDate startDate, LocalDate endDate);
}
