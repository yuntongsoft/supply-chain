package com.supplychain.module.wms.service.impl;

import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.wms.dto.WmsCostLogAggDTO;
import com.supplychain.module.wms.dto.WmsCostReportDTO;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.mapper.WmsInventoryLogMapper;
import com.supplychain.module.wms.mapper.WmsInventoryMapper;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import com.supplychain.module.wms.vo.WmsCostReportQueryVO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 成本报表单元测试：库存行与期间流水合并、无库存但有流水的行保留、金额合计
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@ExtendWith(MockitoExtension.class)
class WmsInventoryServiceImplTest {

    private static final Long STORE_ID = 5L;

    @Mock
    private WmsInventoryMapper inventoryMapper;
    @Mock
    private WmsInventoryLogMapper inventoryLogMapper;
    @Mock
    private WmsStoreNameSupport storeNameSupport;

    @Test
    void costReportShouldMergeInventoryWithPeriodLogs() {
        WmsInventoryServiceImpl service = new WmsInventoryServiceImpl(
                inventoryMapper, inventoryLogMapper, storeNameSupport);
        when(inventoryLogMapper.selectCostAgg(null, null, null)).thenReturn(List.of(
                agg(100L, "P100", "30", "300", "10", "90", "2", "18", "1", "9.5", "3", "27"),
                agg(300L, "P300", "0", "0", "5", "40", "0", "0", "0", "0", "0", "0")));
        when(inventoryMapper.selectList(any())).thenReturn(List.of(
                inventory(100L, "P100", "20", "9"),
                inventory(200L, "P200", "0", "0")));
        when(storeNameSupport.loadStoreNames(anyList())).thenReturn(Map.of(STORE_ID, "北京朝阳店"));

        WmsCostReportDTO report = service.costReport(new WmsCostReportQueryVO());

        assertEquals(2, report.getItems().size());
        assertEquals("P100", report.getItems().get(0).getProductCode());
        assertEquals("北京朝阳店", report.getItems().get(0).getStoreName());
        assertDecimal("180.00", report.getItems().get(0).getAmount());
        assertDecimal("27", report.getItems().get(0).getProfitCost());
        assertEquals("P300", report.getItems().get(1).getProductCode());
        assertDecimal("0", report.getItems().get(1).getQuantity());

        assertDecimal("180.00", report.getStockAmount());
        assertDecimal("300", report.getInboundCost());
        assertDecimal("130", report.getOutboundCost());
        assertDecimal("18", report.getLossCost());
        assertDecimal("9.5", report.getStocktakeLossCost());
        assertDecimal("27", report.getProfitCost());
    }

    @Test
    void costReportShouldRejectReversedPeriod() {
        WmsInventoryServiceImpl service = new WmsInventoryServiceImpl(
                inventoryMapper, inventoryLogMapper, storeNameSupport);
        WmsCostReportQueryVO query = new WmsCostReportQueryVO();
        query.setStartTime(LocalDateTime.of(2026, 11, 30, 0, 0));
        query.setEndTime(LocalDateTime.of(2026, 11, 1, 0, 0));

        assertThrows(BusinessException.class, () -> service.costReport(query));
        verifyNoInteractions(inventoryLogMapper, inventoryMapper);
    }

    private void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                () -> "expected " + expected + " but was " + actual);
    }

    private WmsInventory inventory(Long productId, String productCode, String quantity, String unitCost) {
        WmsInventory inventory = new WmsInventory();
        inventory.setStoreId(STORE_ID);
        inventory.setProductId(productId);
        inventory.setProductCode(productCode);
        inventory.setProductName(productCode + "-商品");
        inventory.setUnit("1");
        inventory.setQuantity(new BigDecimal(quantity));
        inventory.setLockedQty(BigDecimal.ZERO);
        inventory.setUnitCost(new BigDecimal(unitCost));
        return inventory;
    }

    private WmsCostLogAggDTO agg(Long productId, String productCode,
                                 String inboundQty, String inboundCost,
                                 String outboundQty, String outboundCost,
                                 String lossQty, String lossCost,
                                 String stocktakeLossQty, String stocktakeLossCost,
                                 String profitQty, String profitCost) {
        WmsCostLogAggDTO agg = new WmsCostLogAggDTO();
        agg.setStoreId(STORE_ID);
        agg.setProductId(productId);
        agg.setProductCode(productCode);
        agg.setProductName(productCode + "-商品");
        agg.setUnit("1");
        agg.setInboundQty(new BigDecimal(inboundQty));
        agg.setInboundCost(new BigDecimal(inboundCost));
        agg.setOutboundQty(new BigDecimal(outboundQty));
        agg.setOutboundCost(new BigDecimal(outboundCost));
        agg.setLossQty(new BigDecimal(lossQty));
        agg.setLossCost(new BigDecimal(lossCost));
        agg.setStocktakeLossQty(new BigDecimal(stocktakeLossQty));
        agg.setStocktakeLossCost(new BigDecimal(stocktakeLossCost));
        agg.setProfitQty(new BigDecimal(profitQty));
        agg.setProfitCost(new BigDecimal(profitCost));
        return agg;
    }
}
