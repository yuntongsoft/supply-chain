package com.supplychain.module.sales.service.impl;

import com.supplychain.module.sales.dto.SaleMarginAggDTO;
import com.supplychain.module.sales.dto.SaleMarginReportDTO;
import com.supplychain.module.sales.dto.SaleMarginRowDTO;
import com.supplychain.module.sales.mapper.SaleMarginMapper;
import com.supplychain.module.sales.vo.SaleMarginQueryVO;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 毛利报表单元测试：销售与退货按门店 + 商品合并，净额与毛利只做已落账快照相减，
 * 净销售额不大于 0 时毛利率留空。
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@ExtendWith(MockitoExtension.class)
class SaleMarginServiceImplTest {

    private static final Long STORE_ID = 5L;
    private static final Long PRODUCT_ID = 21L;

    @Mock
    private SaleMarginMapper saleMarginMapper;
    @Mock
    private WmsStoreNameSupport storeNameSupport;

    @Test
    void reportShouldMergeSalesAndReturnsAndComputeRate() {
        SaleMarginAggDTO sale = agg(STORE_ID, PRODUCT_ID, "P21", "苹果", "2", "10.00", "6.00");
        SaleMarginAggDTO refund = agg(STORE_ID, PRODUCT_ID, "P21", "苹果", "1", "5.00", "3.00");
        when(saleMarginMapper.selectSalesAgg(eq(STORE_ID), eq("苹果"), eq(null), eq(null)))
                .thenReturn(List.of(sale));
        when(saleMarginMapper.selectReturnsAgg(eq(STORE_ID), eq("苹果"), eq(null), eq(null)))
                .thenReturn(List.of(refund));
        when(storeNameSupport.loadStoreNames(anyList())).thenReturn(Map.of(STORE_ID, "中心店"));

        SaleMarginReportDTO report = new SaleMarginServiceImpl(saleMarginMapper, storeNameSupport)
                .report(query(" 苹果 "));

        assertEquals(1, report.getRows().size());
        SaleMarginRowDTO row = report.getRows().get(0);
        assertEquals("中心店", row.getStoreName());
        assertEquals(0, row.getNetSalesAmount().compareTo(new BigDecimal("5.00")));
        assertEquals(0, row.getNetCostAmount().compareTo(new BigDecimal("3.00")));
        assertEquals(0, row.getGrossProfit().compareTo(new BigDecimal("2.00")));
        assertEquals(0, row.getGrossRate().compareTo(new BigDecimal("40.00")));
        assertEquals(0, report.getNetSalesAmount().compareTo(new BigDecimal("5.00")));
        assertEquals(0, report.getGrossRate().compareTo(new BigDecimal("40.00")));
    }

    @Test
    void reportShouldKeepNegativeNetAndBlankRate() {
        SaleMarginAggDTO refund = agg(STORE_ID, PRODUCT_ID, "P21", "苹果", "1", "5.00", "3.00");
        when(saleMarginMapper.selectSalesAgg(eq(STORE_ID), eq(null), eq(null), eq(null)))
                .thenReturn(Collections.emptyList());
        when(saleMarginMapper.selectReturnsAgg(eq(STORE_ID), eq(null), eq(null), eq(null)))
                .thenReturn(List.of(refund));
        when(storeNameSupport.loadStoreNames(anyList())).thenReturn(Collections.emptyMap());

        SaleMarginReportDTO report = new SaleMarginServiceImpl(saleMarginMapper, storeNameSupport)
                .report(query(null));

        SaleMarginRowDTO row = report.getRows().get(0);
        assertEquals(0, row.getNetSalesAmount().compareTo(new BigDecimal("-5.00")));
        assertEquals(0, row.getGrossProfit().compareTo(new BigDecimal("-2.00")));
        assertNull(row.getGrossRate());
        assertNull(report.getGrossRate());
    }

    private SaleMarginQueryVO query(String keyword) {
        SaleMarginQueryVO query = new SaleMarginQueryVO();
        query.setStoreId(STORE_ID);
        query.setKeyword(keyword);
        return query;
    }

    private SaleMarginAggDTO agg(Long storeId, Long productId, String code, String name,
                                 String qty, String amount, String costAmount) {
        SaleMarginAggDTO agg = new SaleMarginAggDTO();
        agg.setStoreId(storeId);
        agg.setProductId(productId);
        agg.setProductCode(code);
        agg.setProductName(name);
        agg.setUnit("1");
        agg.setQty(new BigDecimal(qty));
        agg.setAmount(new BigDecimal(amount));
        agg.setCostAmount(new BigDecimal(costAmount));
        return agg;
    }
}
