package com.supplychain.module.wms.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.wms.dto.WmsExpirySummaryDTO;
import com.supplychain.module.wms.dto.WmsExpiryWarningDTO;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.mapper.WmsInventoryMapper;
import com.supplychain.module.wms.support.WmsExpirySupport;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

/**
 * 临期预警单元测试：三档分桶、默认窗口与边界收敛
 *
 * @author supply-chain
 * @since 2026-12-13
 */
@ExtendWith(MockitoExtension.class)
class WmsExpiryWarningServiceImplTest {

    private static final Long STORE_ID = 5L;

    @Mock
    private WmsInventoryMapper inventoryMapper;
    @Mock
    private WmsStoreNameSupport storeNameSupport;

    @Test
    void pageWarningShouldBucketRowsAndResolveStoreName() {
        WmsExpiryWarningServiceImpl service = new WmsExpiryWarningServiceImpl(inventoryMapper, storeNameSupport);
        LocalDate today = LocalDate.now();
        when(inventoryMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<WmsInventory> page = invocation.getArgument(0);
            page.setRecords(List.of(
                    row(1L, 100L, "B1", today.minusDays(2)),
                    row(2L, 101L, "B2", today),
                    row(3L, 102L, "B3", today.plusDays(7)),
                    row(4L, 103L, "B4", today.plusDays(10))));
            page.setTotal(4);
            return page;
        });
        when(storeNameSupport.loadStoreNames(anyList())).thenReturn(Map.of(STORE_ID, "北京朝阳店"));

        PageResult<WmsExpiryWarningDTO> result = service.pageWarning(new PageParam(), 30);

        List<WmsExpiryWarningDTO> rows = result.getRecords();
        assertEquals(4, rows.size());
        assertEquals(WmsExpirySupport.STATUS_EXPIRED, rows.get(0).getStatus());
        assertEquals(Integer.valueOf(-2), rows.get(0).getDaysToExpiry());
        assertEquals("北京朝阳店", rows.get(0).getStoreName());
        assertDecimal("4", rows.get(0).getAvailableQty());
        assertEquals(WmsExpirySupport.STATUS_WITHIN_7, rows.get(1).getStatus());
        assertEquals(WmsExpirySupport.STATUS_WITHIN_7, rows.get(2).getStatus());
        assertEquals(WmsExpirySupport.STATUS_WARNING, rows.get(3).getStatus());
    }

    @Test
    void summaryShouldCountRowsIntoThreeBuckets() {
        WmsExpiryWarningServiceImpl service = new WmsExpiryWarningServiceImpl(inventoryMapper, storeNameSupport);
        LocalDate today = LocalDate.now();
        when(inventoryMapper.selectList(any())).thenReturn(List.of(
                row(1L, 100L, "B1", today.minusDays(1)),
                row(2L, 101L, "B2", today),
                row(3L, 102L, "B3", today.plusDays(6)),
                row(4L, 103L, "B4", today.plusDays(7)),
                row(5L, 104L, "B5", today.plusDays(30))));

        WmsExpirySummaryDTO summary = service.summary(30);

        assertEquals(1, summary.getExpiredCount());
        assertEquals(3, summary.getWithin7Count());
        assertEquals(1, summary.getWarningCount());
    }

    @Test
    void warnDaysShouldDefaultToThirtyAndClampOutOfRangeValues() {
        assertEquals(30, WmsExpiryWarningServiceImpl.normalizeWarnDays(null));
        assertEquals(1, WmsExpiryWarningServiceImpl.normalizeWarnDays(0));
        assertEquals(1, WmsExpiryWarningServiceImpl.normalizeWarnDays(-5));
        assertEquals(365, WmsExpiryWarningServiceImpl.normalizeWarnDays(500));
        assertEquals(7, WmsExpiryWarningServiceImpl.normalizeWarnDays(7));
    }

    private void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                () -> "expected " + expected + " but was " + actual);
    }

    private WmsInventory row(Long id, Long productId, String batchNo, LocalDate expiryDate) {
        WmsInventory inventory = new WmsInventory();
        inventory.setId(id);
        inventory.setWarehouseId(10L);
        inventory.setStoreId(STORE_ID);
        inventory.setProductId(productId);
        inventory.setProductCode("P" + productId);
        inventory.setProductName("P" + productId + "-商品");
        inventory.setUnit("1");
        inventory.setBatchNo(batchNo);
        inventory.setProductionDate(expiryDate.minusMonths(6));
        inventory.setExpiryDate(expiryDate);
        inventory.setQuantity(new BigDecimal("5"));
        inventory.setLockedQty(BigDecimal.ONE);
        inventory.setAvailableQty(new BigDecimal("4"));
        return inventory;
    }
}
