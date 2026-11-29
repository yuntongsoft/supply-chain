package com.supplychain.module.sales.service.impl;

import com.supplychain.module.sales.dto.SaleMarginAggDTO;
import com.supplychain.module.sales.dto.SaleMarginReportDTO;
import com.supplychain.module.sales.dto.SaleMarginRowDTO;
import com.supplychain.module.sales.mapper.SaleMarginMapper;
import com.supplychain.module.sales.service.SaleMarginService;
import com.supplychain.module.sales.vo.SaleMarginQueryVO;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 毛利报表实现：销售额与成本都取销售/退货落账时的快照，报表只做汇总不回算
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SaleMarginServiceImpl implements SaleMarginService {

    /** 金额精度，与销售、退货单据 decimal(14,2) 一致 */
    private static final int MONEY_SCALE = 2;

    /** 毛利率精度，百分数保留 2 位 */
    private static final int RATE_SCALE = 2;

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final SaleMarginMapper saleMarginMapper;
    private final WmsStoreNameSupport storeNameSupport;

    @Override
    public SaleMarginReportDTO report(SaleMarginQueryVO query) {
        String keyword = query.getKeyword() != null && !query.getKeyword().isBlank()
                ? query.getKeyword().trim() : null;
        List<SaleMarginAggDTO> sales = saleMarginMapper.selectSalesAgg(
                query.getStoreId(), keyword, query.getStartTime(), query.getEndTime());
        List<SaleMarginAggDTO> returns = saleMarginMapper.selectReturnsAgg(
                query.getStoreId(), keyword, query.getStartTime(), query.getEndTime());

        Map<String, SaleMarginRowDTO> rows = new LinkedHashMap<>();
        for (SaleMarginAggDTO agg : sales) {
            SaleMarginRowDTO row = rows.computeIfAbsent(keyOf(agg), key -> newRow(agg));
            row.setSaleQty(scaleMoney(agg.getQty()));
            row.setSalesAmount(scaleMoney(agg.getAmount()));
            row.setCostAmount(scaleMoney(agg.getCostAmount()));
        }
        for (SaleMarginAggDTO agg : returns) {
            SaleMarginRowDTO row = rows.computeIfAbsent(keyOf(agg), key -> newRow(agg));
            row.setRefundQty(scaleMoney(agg.getQty()));
            row.setRefundAmount(scaleMoney(agg.getAmount()));
            row.setRefundCostAmount(scaleMoney(agg.getCostAmount()));
        }

        List<SaleMarginRowDTO> items = new ArrayList<>(rows.values());
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(items.stream()
                .map(SaleMarginRowDTO::getStoreId).distinct().collect(Collectors.toList()));

        BigDecimal salesAmount = BigDecimal.ZERO;
        BigDecimal refundAmount = BigDecimal.ZERO;
        BigDecimal costAmount = BigDecimal.ZERO;
        BigDecimal refundCostAmount = BigDecimal.ZERO;
        for (SaleMarginRowDTO row : items) {
            row.setStoreName(emptyToDash(storeNames.get(row.getStoreId())));
            fillNet(row);
            salesAmount = salesAmount.add(row.getSalesAmount());
            refundAmount = refundAmount.add(row.getRefundAmount());
            costAmount = costAmount.add(row.getCostAmount());
            refundCostAmount = refundCostAmount.add(row.getRefundCostAmount());
        }
        items.sort(Comparator.comparing(SaleMarginRowDTO::getStoreId)
                .thenComparing(row -> row.getProductCode() == null ? "" : row.getProductCode()));

        SaleMarginReportDTO report = new SaleMarginReportDTO();
        report.setRows(items);
        report.setSalesAmount(salesAmount);
        report.setRefundAmount(refundAmount);
        report.setNetSalesAmount(salesAmount.subtract(refundAmount));
        report.setCostAmount(costAmount);
        report.setRefundCostAmount(refundCostAmount);
        report.setNetCostAmount(costAmount.subtract(refundCostAmount));
        report.setGrossProfit(report.getNetSalesAmount().subtract(report.getNetCostAmount()));
        report.setGrossRate(rate(report.getGrossProfit(), report.getNetSalesAmount()));
        log.info("[毛利报表] storeId: {}, keyword: {}, rows: {}, netSales: {}, gross: {}",
                query.getStoreId(), keyword, items.size(), report.getNetSalesAmount(), report.getGrossProfit());
        return report;
    }

    /**
     * 净额与毛利只按已落账金额相减，负净额（退货跨期多于销售）保留原值便于对账
     */
    private void fillNet(SaleMarginRowDTO row) {
        row.setNetSalesAmount(row.getSalesAmount().subtract(row.getRefundAmount()));
        row.setNetCostAmount(row.getCostAmount().subtract(row.getRefundCostAmount()));
        row.setGrossProfit(row.getNetSalesAmount().subtract(row.getNetCostAmount()));
        row.setGrossRate(rate(row.getGrossProfit(), row.getNetSalesAmount()));
    }

    private BigDecimal rate(BigDecimal profit, BigDecimal netSales) {
        if (netSales.signum() <= 0) {
            return null;
        }
        return profit.multiply(HUNDRED).divide(netSales, RATE_SCALE, RoundingMode.HALF_UP);
    }

    private SaleMarginRowDTO newRow(SaleMarginAggDTO agg) {
        SaleMarginRowDTO row = new SaleMarginRowDTO();
        row.setStoreId(agg.getStoreId());
        row.setProductId(agg.getProductId());
        row.setProductCode(agg.getProductCode());
        row.setProductName(agg.getProductName());
        row.setSpecification(agg.getSpecification());
        row.setUnit(agg.getUnit());
        row.setSaleQty(BigDecimal.ZERO);
        row.setSalesAmount(BigDecimal.ZERO);
        row.setRefundQty(BigDecimal.ZERO);
        row.setRefundAmount(BigDecimal.ZERO);
        row.setCostAmount(BigDecimal.ZERO);
        row.setRefundCostAmount(BigDecimal.ZERO);
        row.setNetSalesAmount(BigDecimal.ZERO);
        row.setNetCostAmount(BigDecimal.ZERO);
        row.setGrossProfit(BigDecimal.ZERO);
        return row;
    }

    private String keyOf(SaleMarginAggDTO agg) {
        return agg.getStoreId() + "|" + agg.getProductId();
    }

    private BigDecimal scaleMoney(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private String emptyToDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }
}
