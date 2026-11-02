package com.supplychain.module.report.service;

import com.supplychain.module.report.dto.PurchaseStatsDTO;
import com.supplychain.module.report.dto.StoreStatsDTO;
import com.supplychain.module.report.dto.SupplierStatsDTO;

import java.io.OutputStream;
import java.time.LocalDate;

/**
 * 报表统计 Service 接口
 *
 * @author supply-chain
 * @since 2026-07-17
 */
public interface ReportService {

    /**
     * 门店数据报表（含汇总统计）
     */
    StoreStatsDTO getStoreStats(LocalDate startDate, LocalDate endDate);

    /**
     * 采购数据报表（含月度趋势、品类分布）
     */
    PurchaseStatsDTO getPurchaseStats(LocalDate startDate, LocalDate endDate);

    /**
     * 供应商数据报表
     */
    SupplierStatsDTO getSupplierStats(LocalDate startDate, LocalDate endDate);

    /**
     * 报表导出（直接写入输出流，生成 Excel）
     */
    void exportReport(String reportType, LocalDate startDate, LocalDate endDate, OutputStream outputStream);
}
