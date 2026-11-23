package com.supplychain.module.wms.service.impl;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.vo.WmsStocktakeAuditVO;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.entity.WmsStocktakeItem;
import com.supplychain.module.wms.entity.WmsStocktakeOrder;
import com.supplychain.module.wms.mapper.WmsInventoryMapper;
import com.supplychain.module.wms.mapper.WmsStocktakeItemMapper;
import com.supplychain.module.wms.mapper.WmsStocktakeOrderMapper;
import com.supplychain.module.wms.support.InventoryMovementSupport;
import com.supplychain.module.wms.support.StoreWarehouseSupport;
import com.supplychain.module.wms.support.WmsProductSupport;
import com.supplychain.module.wms.support.WmsSourceType;
import com.supplychain.module.wms.support.WmsStocktakeSupport;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 盘点审核链单元测试：差异以审核时点的实时库存重算、盘亏不足整笔拦截、状态被并发抢占时不落库。
 * 用真实的 WmsStocktakeSupport 走改账规则，只 mock 库存移动入口，保证被测的是本模块规则而非桩行为。
 *
 * @author supply-chain
 * @since 2026-11-21
 */
@ExtendWith(MockitoExtension.class)
class WmsStocktakeServiceImplTest {

    private static final Long ORDER_ID = 900L;
    private static final Long WAREHOUSE_ID = 10L;
    private static final Long STORE_ID = 5L;

    @Mock
    private WmsStocktakeOrderMapper stocktakeOrderMapper;
    @Mock
    private WmsStocktakeItemMapper stocktakeItemMapper;
    @Mock
    private StoreMapper storeMapper;
    @Mock
    private StoreWarehouseSupport storeWarehouseSupport;
    @Mock
    private WmsStoreNameSupport storeNameSupport;
    @Mock
    private WmsProductSupport productSupport;
    @Mock
    private WmsInventoryMapper inventoryMapper;
    @Mock
    private InventoryMovementSupport inventoryMovementSupport;
    @Mock
    private SysNotificationService notificationService;

    /**
     * 脱离 MyBatis-Plus 容器时 lambda 列缓存不会装填，
     * LambdaUpdateWrapper.set 解析列名会直接抛「can not find lambda cache」
     */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfo tableInfo = TableInfoHelper.initTableInfo(assistant, WmsStocktakeOrder.class);
        LambdaUtils.installCache(tableInfo);
    }

    @Test
    void auditShouldRecalcDifferenceWithRealtimeStockAndWriteProfitLossLogs() {
        WmsStocktakeServiceImpl service = newService();
        WmsStocktakeOrder order = pendingOrder();
        // 登记时的账面快照是 8/5/3，审核时实时库存变成 12/6/3，差异必须按实时值重算
        List<WmsStocktakeItem> items = new ArrayList<>(List.of(
                item(3L, 22L, "5", "3", "4.00"),
                item(1L, 21L, "10", "8", "3.00"),
                item(2L, 20L, "6", "5", "2.00")));

        when(stocktakeOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(stocktakeItemMapper.selectList(any())).thenReturn(items);
        when(inventoryMapper.selectCount(any())).thenReturn(1L);
        when(inventoryMapper.selectForUpdate(WAREHOUSE_ID, 20L)).thenReturn(inventory(20L, "6"));
        when(inventoryMapper.selectForUpdate(WAREHOUSE_ID, 21L)).thenReturn(inventory(21L, "12"));
        when(inventoryMapper.selectForUpdate(WAREHOUSE_ID, 22L)).thenReturn(inventory(22L, "3"));
        when(stocktakeOrderMapper.update(any(), any())).thenReturn(1);

        auditWithLogin(service, passAudit());

        ArgumentCaptor<WmsInventoryMoveDTO> moveCaptor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport, times(2)).move(moveCaptor.capture());
        List<WmsInventoryMoveDTO> moves = moveCaptor.getAllValues();

        // 商品 ID 升序逐行改账，避免多明细单据交叉审核互相等待
        WmsInventoryMoveDTO loss = moves.get(0);
        assertEquals(21L, loss.getProductId());
        assertEquals(StatusEnum.WmsChangeType.STOCKTAKE_LOSS_OUT.getValue(), loss.getChangeType());
        assertEquals(0, new BigDecimal("-2").compareTo(loss.getChangeQty()));
        WmsInventoryMoveDTO profit = moves.get(1);
        assertEquals(22L, profit.getProductId());
        assertEquals(StatusEnum.WmsChangeType.STOCKTAKE_PROFIT_IN.getValue(), profit.getChangeType());
        assertEquals(0, new BigDecimal("2").compareTo(profit.getChangeQty()));

        for (WmsInventoryMoveDTO move : moves) {
            assertEquals(WAREHOUSE_ID, move.getWarehouseId());
            assertEquals(STORE_ID, move.getStoreId());
            assertEquals("wms_stocktake_order", move.getSourceType());
            assertEquals(ORDER_ID, move.getSourceId());
            assertEquals("PD-1", move.getSourceNo());
            assertEquals(7L, move.getOperatorId());
            assertEquals("总部管理员", move.getOperatorName());
            // 流水时间取审核时刻，与库存生效时点一致
            assertNotNull(move.getOperateTime());
            assertEquals(order.getEffectiveTime(), move.getOperateTime());
        }
        assertEquals(StatusEnum.WmsChangeType.STOCKTAKE_LOSS_OUT.getLabel(), loss.getRemark());
        assertEquals(StatusEnum.WmsChangeType.STOCKTAKE_PROFIT_IN.getLabel(), profit.getRemark());

        // 零差异行不写流水，只回填账面快照
        ArgumentCaptor<WmsStocktakeItem> patchCaptor = ArgumentCaptor.forClass(WmsStocktakeItem.class);
        verify(stocktakeItemMapper, times(3)).updateById(patchCaptor.capture());
        WmsStocktakeItem zeroDiff = patchCaptor.getAllValues().stream()
                .filter(patch -> patch.getId() == 2L).findFirst().orElseThrow();
        assertEquals(0, new BigDecimal("6").compareTo(zeroDiff.getBookQty()));
        assertEquals(0, BigDecimal.ZERO.compareTo(zeroDiff.getDiffQty()));

        assertEquals(Integer.valueOf(2), order.getDiffItems());
        assertEquals(0, new BigDecimal("8.00").compareTo(order.getProfitAmount()));
        assertEquals(0, new BigDecimal("6.00").compareTo(order.getLossAmount()));
        assertEquals(0, new BigDecimal("2.00").compareTo(order.getDiffAmount()));

        verify(notificationService).notifyStocktakeApproved(STORE_ID, "PD-1");
    }

    @Test
    void auditShouldRollbackWholeOrderWhenStockNotEnoughForLoss() {
        WmsStocktakeServiceImpl service = newService();
        WmsStocktakeOrder order = pendingOrder();
        List<WmsStocktakeItem> items = new ArrayList<>(List.of(item(1L, 21L, "1", "9", "3.00")));

        when(stocktakeOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(stocktakeItemMapper.selectList(any())).thenReturn(items);
        when(inventoryMapper.selectCount(any())).thenReturn(1L);
        when(inventoryMapper.selectForUpdate(WAREHOUSE_ID, 21L)).thenReturn(inventory(21L, "9"));
        doThrow(new BusinessException("INSUFFICIENT_STOCK", "商品[叶菜]库存不足"))
                .when(inventoryMovementSupport).move(any(WmsInventoryMoveDTO.class));

        BusinessException exception = assertThrows(BusinessException.class, () -> auditWithLogin(service, passAudit()));
        assertEquals("INSUFFICIENT_STOCK", exception.getErrorCode());
        // 改账失败时单据状态与汇总都不能落库，留在待审核由门店重新清点
        verify(stocktakeOrderMapper, never()).update(any(), any());
        verifyNoInteractions(notificationService);
    }

    @Test
    void auditShouldRejectWhenOrderStatusAlreadyAdvancedByAnotherAuditor() {
        WmsStocktakeServiceImpl service = newService();
        WmsStocktakeOrder order = pendingOrder();
        List<WmsStocktakeItem> items = new ArrayList<>(List.of(item(1L, 21L, "6", "6", "3.00")));

        when(stocktakeOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(stocktakeItemMapper.selectList(any())).thenReturn(items);
        when(inventoryMapper.selectCount(any())).thenReturn(1L);
        when(inventoryMapper.selectForUpdate(WAREHOUSE_ID, 21L)).thenReturn(inventory(21L, "6"));
        when(stocktakeOrderMapper.update(any(), any())).thenReturn(0);

        BusinessException exception = assertThrows(BusinessException.class, () -> auditWithLogin(service, passAudit()));
        assertEquals("INVALID_STATUS", exception.getErrorCode());
        verifyNoInteractions(notificationService);
    }

    private WmsStocktakeServiceImpl newService() {
        WmsStocktakeSupport stocktakeSupport = new WmsStocktakeSupport(inventoryMapper, stocktakeItemMapper,
                inventoryMovementSupport);
        return new WmsStocktakeServiceImpl(stocktakeOrderMapper, stocktakeItemMapper, storeMapper,
                storeWarehouseSupport, stocktakeSupport, storeNameSupport, productSupport, notificationService);
    }

    /** 审核入口依赖 Sa-Token 取审核人，管理端只有登录态才有实名 */
    private void auditWithLogin(WmsStocktakeServiceImpl service, WmsStocktakeAuditVO auditVO) {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setUsername("admin");
        user.setRealName("总部管理员");
        SaSession session = mock(SaSession.class);
        when(session.get("user")).thenReturn(user);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::isLogin).thenReturn(true);
            stpUtil.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            stpUtil.when(StpUtil::getTokenSession).thenReturn(session);
            service.audit(ORDER_ID, auditVO);
        }
    }

    private WmsStocktakeAuditVO passAudit() {
        WmsStocktakeAuditVO auditVO = new WmsStocktakeAuditVO();
        auditVO.setPass(true);
        return auditVO;
    }

    private WmsStocktakeOrder pendingOrder() {
        WmsStocktakeOrder order = new WmsStocktakeOrder();
        order.setId(ORDER_ID);
        order.setStocktakeNo("PD-1");
        order.setWarehouseId(WAREHOUSE_ID);
        order.setStoreId(STORE_ID);
        order.setStocktakeType(StatusEnum.WmsStocktakeType.SAMPLE.getValue());
        order.setSourceType(WmsSourceType.STORE_SUBMIT);
        order.setTotalItems(3);
        order.setStatus(StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue());
        return order;
    }

    private WmsStocktakeItem item(Long id, Long productId, String actualQty, String bookQty, String unitPrice) {
        WmsStocktakeItem item = new WmsStocktakeItem();
        item.setId(id);
        item.setStocktakeId(ORDER_ID);
        item.setProductId(productId);
        item.setProductCode("P" + productId);
        item.setProductName("商品" + productId);
        item.setUnit("KG");
        item.setActualQty(new BigDecimal(actualQty));
        item.setBookQty(new BigDecimal(bookQty));
        item.setUnitPrice(new BigDecimal(unitPrice));
        return item;
    }

    private WmsInventory inventory(Long productId, String quantity) {
        WmsInventory inventory = new WmsInventory();
        inventory.setWarehouseId(WAREHOUSE_ID);
        inventory.setProductId(productId);
        inventory.setQuantity(new BigDecimal(quantity));
        return inventory;
    }
}
