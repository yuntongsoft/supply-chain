package com.supplychain.module.wms.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.wms.dto.WmsCostItemDTO;
import com.supplychain.module.wms.dto.WmsCostLogAggDTO;
import com.supplychain.module.wms.dto.WmsCostReportDTO;
import com.supplychain.module.wms.dto.WmsInventoryDTO;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.entity.WmsWarehouse;
import com.supplychain.module.wms.mapper.WmsInventoryLogMapper;
import com.supplychain.module.wms.mapper.WmsInventoryMapper;
import com.supplychain.module.wms.mapper.WmsWarehouseMapper;
import com.supplychain.module.wms.support.WmsExpirySupport;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import com.supplychain.module.wms.vo.WmsCostReportQueryVO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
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
    private WmsWarehouseMapper warehouseMapper;
    @Mock
    private WmsStoreNameSupport storeNameSupport;

    @Test
    void costReportShouldMergeInventoryWithPeriodLogs() {
        WmsInventoryServiceImpl service = new WmsInventoryServiceImpl(
                inventoryMapper, inventoryLogMapper, warehouseMapper, storeNameSupport);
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
                inventoryMapper, inventoryLogMapper, warehouseMapper, storeNameSupport);
        WmsCostReportQueryVO query = new WmsCostReportQueryVO();
        query.setStartTime(LocalDateTime.of(2026, 11, 30, 0, 0));
        query.setEndTime(LocalDateTime.of(2026, 11, 1, 0, 0));

        assertThrows(BusinessException.class, () -> service.costReport(query));
        verifyNoInteractions(inventoryLogMapper, inventoryMapper);
    }

    @Test
    void costReportShouldAggregateBatchRowsByStoreAndProduct() {
        WmsInventoryServiceImpl service = new WmsInventoryServiceImpl(
                inventoryMapper, inventoryLogMapper, warehouseMapper, storeNameSupport);
        when(inventoryLogMapper.selectCostAgg(null, null, null)).thenReturn(List.of());
        // 同一商品两个批次，报表只出一行：数量相加、金额按批次加权
        when(inventoryMapper.selectList(any())).thenReturn(List.of(
                inventory(100L, "P100", "2", "3.3333"),
                inventory(100L, "P100", "3", "3.3334"),
                inventory(200L, "P200", "4", "5")));
        when(storeNameSupport.loadStoreNames(anyList())).thenReturn(Map.of(STORE_ID, "北京朝阳店"));

        WmsCostReportDTO report = service.costReport(new WmsCostReportQueryVO());

        assertEquals(2, report.getItems().size());
        WmsCostItemDTO p100 = report.getItems().get(0);
        assertDecimal("5", p100.getQuantity());
        assertDecimal("3.3334", p100.getUnitCost());
        assertDecimal("16.67", p100.getAmount());
        assertDecimal("20.00", report.getItems().get(1).getAmount());
        assertDecimal("36.67", report.getStockAmount());
    }

    @Test
    void pageInventoryShouldMarkExpiryStatusWithWarehouseWarnWindow() {
        WmsInventoryServiceImpl service = new WmsInventoryServiceImpl(
                inventoryMapper, inventoryLogMapper, warehouseMapper, storeNameSupport);
        LocalDate today = LocalDate.now();
        when(inventoryMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<WmsInventory> page = invocation.getArgument(0);
            page.setRecords(List.of(
                    inventoryRow(1L, 10L, 100L, "B1", today.plusDays(10)),
                    inventoryRow(2L, 20L, 101L, "B2", today.minusDays(1)),
                    inventoryRow(3L, 20L, 102L, "B3", today.plusDays(90)),
                    inventoryRow(4L, 10L, 103L, null, null)));
            page.setTotal(page.getRecords().size());
            return page;
        });
        // 10 号仓提前 30 天预警，20 号仓配置为不预警
        when(warehouseMapper.selectBatchIds(any())).thenReturn(List.of(
                warehouse(10L, 30), warehouse(20L, 0)));
        when(storeNameSupport.loadStoreNames(anyList())).thenReturn(Map.of(STORE_ID, "北京朝阳店"));

        PageResult<WmsInventoryDTO> result = service.pageInventory(new PageParam(), STORE_ID, null, null);

        List<WmsInventoryDTO> rows = result.getRecords();
        assertEquals(4, rows.size());
        assertEquals(Integer.valueOf(10), rows.get(0).getDaysToExpiry());
        assertEquals(WmsExpirySupport.STATUS_EXPIRING, rows.get(0).getExpiryStatus());
        assertEquals(Integer.valueOf(-1), rows.get(1).getDaysToExpiry());
        assertEquals(WmsExpirySupport.STATUS_EXPIRED, rows.get(1).getExpiryStatus());
        assertEquals(WmsExpirySupport.STATUS_NORMAL, rows.get(2).getExpiryStatus());
        assertNull(rows.get(3).getDaysToExpiry());
        assertNull(rows.get(3).getExpiryStatus());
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

    private WmsInventory inventoryRow(Long id, Long warehouseId, Long productId, String batchNo,
                                      LocalDate expiryDate) {
        WmsInventory inventory = new WmsInventory();
        inventory.setId(id);
        inventory.setWarehouseId(warehouseId);
        inventory.setStoreId(STORE_ID);
        inventory.setProductId(productId);
        inventory.setProductCode("P" + productId);
        inventory.setProductName("P" + productId + "-商品");
        inventory.setUnit("1");
        inventory.setBatchNo(batchNo);
        inventory.setExpiryDate(expiryDate);
        inventory.setQuantity(new BigDecimal("5"));
        inventory.setLockedQty(BigDecimal.ZERO);
        inventory.setUnitCost(new BigDecimal("2"));
        return inventory;
    }

    private WmsWarehouse warehouse(Long id, Integer expiryWarnDays) {
        WmsWarehouse warehouse = new WmsWarehouse();
        warehouse.setId(id);
        warehouse.setExpiryWarnDays(expiryWarnDays);
        return warehouse;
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
