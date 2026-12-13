package com.supplychain.module.wms.service.impl;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.dto.WmsProductLastOutboundDTO;
import com.supplychain.module.wms.dto.WmsStocktakeItemDTO;
import com.supplychain.module.wms.dto.WmsStocktakeOrderDTO;
import com.supplychain.module.wms.vo.WmsStocktakeAuditVO;
import com.supplychain.module.wms.vo.WmsStocktakeCountVO;
import com.supplychain.module.wms.vo.WmsStocktakeQueryVO;
import com.supplychain.module.wms.vo.WmsStocktakeSaveVO;
import com.supplychain.module.wms.vo.WmsStocktakeSubmitVO;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.entity.WmsStocktakeItem;
import com.supplychain.module.wms.entity.WmsStocktakeOrder;
import com.supplychain.module.wms.entity.WmsWarehouse;
import com.supplychain.module.wms.mapper.WmsInventoryLogMapper;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
    private WmsInventoryLogMapper inventoryLogMapper;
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
        // updateItemCount 用 LambdaUpdateWrapper 显式写 NULL，明细实体的列缓存同样要装填
        TableInfo itemTableInfo = TableInfoHelper.initTableInfo(assistant, WmsStocktakeItem.class);
        LambdaUtils.installCache(itemTableInfo);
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
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, 20L)).thenReturn(List.of(inventory(20L, "6")));
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, 21L)).thenReturn(List.of(inventory(21L, "12")));
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, 22L)).thenReturn(List.of(inventory(22L, "3")));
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
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, 21L)).thenReturn(List.of(inventory(21L, "9")));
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
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, 21L)).thenReturn(List.of(inventory(21L, "6")));
        when(stocktakeOrderMapper.update(any(), any())).thenReturn(0);

        BusinessException exception = assertThrows(BusinessException.class, () -> auditWithLogin(service, passAudit()));
        assertEquals("INVALID_STATUS", exception.getErrorCode());
        verifyNoInteractions(notificationService);
    }

    @Test
    void createFullShouldSnapshotOneRowPerBatchAsCountingWithoutTouchingStock() {
        WmsStocktakeServiceImpl service = newService();
        when(storeMapper.selectOne(any())).thenReturn(store());
        when(storeWarehouseSupport.ensureWarehouse(STORE_ID)).thenReturn(warehouse());
        when(stocktakeOrderMapper.selectCount(any())).thenReturn(0L);
        // 21 号商品两个批次，B1 在途占用 2、有批次成本；B2 无成本；22 号是未分批历史行
        when(inventoryMapper.selectList(any())).thenReturn(List.of(
                batchedInventory(21L, "B1", "10", "2", "2.80"),
                batchedInventory(21L, "B2", "4", null, null),
                inventory(22L, "5")));
        when(productSupport.loadProducts(any())).thenReturn(Map.of(
                21L, product(21L, "3.00"), 22L, product(22L, "4.00")));
        when(productSupport.latestUnitPrice(WAREHOUSE_ID, 21L)).thenReturn(new BigDecimal("3.00"));
        when(productSupport.latestUnitPrice(WAREHOUSE_ID, 22L)).thenReturn(null);
        when(stocktakeOrderMapper.insert(any(WmsStocktakeOrder.class))).thenAnswer(invocation -> {
            WmsStocktakeOrder inserted = invocation.getArgument(0);
            inserted.setId(ORDER_ID);
            return 1;
        });

        Long orderId = createWithLogin(service, fullSaveVO());

        assertEquals(ORDER_ID, orderId);
        ArgumentCaptor<WmsStocktakeOrder> orderCaptor = ArgumentCaptor.forClass(WmsStocktakeOrder.class);
        verify(stocktakeOrderMapper).insert(orderCaptor.capture());
        WmsStocktakeOrder saved = orderCaptor.getValue();
        assertEquals(StatusEnum.WmsStocktakeStatus.COUNTING.getValue(), saved.getStatus());
        assertEquals(WmsSourceType.STORE_SUBMIT, saved.getSourceType());
        assertEquals(Integer.valueOf(3), saved.getTotalItems());
        // 全盘生成后全部行都未盘，漏盘项数等于明细数
        assertEquals(Integer.valueOf(3), saved.getMissedItems());
        assertEquals(Integer.valueOf(0), saved.getDiffItems());
        assertNotNull(saved.getCheckDate());

        ArgumentCaptor<WmsStocktakeItem> itemCaptor = ArgumentCaptor.forClass(WmsStocktakeItem.class);
        verify(stocktakeItemMapper, times(3)).insert(itemCaptor.capture());
        List<WmsStocktakeItem> inserted = itemCaptor.getAllValues();
        WmsStocktakeItem b1 = inserted.get(0);
        assertEquals("B1", b1.getBatchNo());
        assertNull(b1.getActualQty());
        assertEquals(0, new BigDecimal("8").compareTo(b1.getBookQty()));
        // 批次行优先用该批次在库成本估价
        assertEquals(0, new BigDecimal("2.80").compareTo(b1.getUnitPrice()));
        assertEquals("B2", inserted.get(1).getBatchNo());
        assertEquals(0, new BigDecimal("4").compareTo(inserted.get(1).getBookQty()));
        // 无批次成本时退回最近合格入库价
        assertEquals(0, new BigDecimal("3.00").compareTo(inserted.get(1).getUnitPrice()));
        // 未分批库存行用空串标记，审核时按该桶精确改账
        assertEquals("", inserted.get(2).getBatchNo());
        assertEquals(0, new BigDecimal("5").compareTo(inserted.get(2).getBookQty()));
        // 没有合格入库价时退回商品参考成本
        assertEquals(0, new BigDecimal("4.00").compareTo(inserted.get(2).getUnitPrice()));
        verifyNoInteractions(notificationService);
    }

    @Test
    void createFullShouldRejectWhenStoreAlreadyHasActiveFullOrder() {
        WmsStocktakeServiceImpl service = newService();
        when(storeMapper.selectOne(any())).thenReturn(store());
        when(storeWarehouseSupport.ensureWarehouse(STORE_ID)).thenReturn(warehouse());
        when(stocktakeOrderMapper.selectCount(any())).thenReturn(1L);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> createWithLogin(service, fullSaveVO()));
        assertEquals("STOCKTAKE_DUPLICATE", exception.getErrorCode());
        verify(stocktakeOrderMapper, never()).insert(any(WmsStocktakeOrder.class));
        verifyNoInteractions(notificationService);
    }

    @Test
    void saveCountShouldUpdateExistingRowsAndAppendNewProduct() {
        WmsStocktakeServiceImpl service = newService();
        WmsStocktakeOrder order = countingOrder();
        // 第 1 行补录 9，第 2 行清空回未盘，另追加 23 号商品实盘 2（账面可用 1）
        List<WmsStocktakeItem> items = new ArrayList<>(List.of(
                nullActualItem(1L, 21L, "8", "3.00"),
                nullActualItem(2L, 22L, "5", "4.00")));
        WmsStocktakeCountVO countVO = new WmsStocktakeCountVO();
        countVO.setItems(List.of(
                countLine(1L, null, "9"),
                countLine(2L, null, null),
                countLine(null, 23L, "2")));

        when(stocktakeOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(stocktakeItemMapper.selectList(any())).thenReturn(items);
        when(productSupport.requireProducts(any(), any())).thenReturn(Map.of(23L, product(23L, "2.00")));
        when(inventoryMapper.selectList(any())).thenReturn(List.of(inventory(23L, "1")));
        when(productSupport.latestUnitPrice(WAREHOUSE_ID, 23L)).thenReturn(new BigDecimal("2.50"));
        when(stocktakeItemMapper.update(any(), any())).thenReturn(1);
        when(stocktakeOrderMapper.update(any(), any())).thenReturn(1);

        service.saveCount(ORDER_ID, countVO, STORE_ID);

        // 两条已有行都落库（含清空实盘的那条），追加行单独 insert
        verify(stocktakeItemMapper, times(2)).update(any(), any());
        ArgumentCaptor<WmsStocktakeItem> insertCaptor = ArgumentCaptor.forClass(WmsStocktakeItem.class);
        verify(stocktakeItemMapper).insert(insertCaptor.capture());
        WmsStocktakeItem appended = insertCaptor.getValue();
        assertEquals(23L, appended.getProductId());
        assertEquals(0, new BigDecimal("1").compareTo(appended.getBookQty()));
        assertEquals(0, new BigDecimal("2").compareTo(appended.getActualQty()));
        assertEquals(0, new BigDecimal("1").compareTo(appended.getDiffQty()));
        assertEquals(0, new BigDecimal("2.50").compareTo(appended.getDiffAmount()));

        assertEquals(Integer.valueOf(3), order.getTotalItems());
        assertEquals(Integer.valueOf(1), order.getMissedItems());
        assertEquals(Integer.valueOf(2), order.getDiffItems());
        assertEquals(0, new BigDecimal("5.50").compareTo(order.getProfitAmount()));
        assertEquals(0, BigDecimal.ZERO.compareTo(order.getLossAmount()));
    }

    @Test
    void submitShouldRequireConfirmWhenSomeRowsNotCounted() {
        WmsStocktakeServiceImpl service = newService();
        when(stocktakeOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(countingOrder());
        when(stocktakeItemMapper.selectList(any())).thenReturn(new ArrayList<>(List.of(
                item(1L, 21L, "9", "8", "3.00"),
                nullActualItem(2L, 22L, "5", "4.00"))));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.submit(ORDER_ID, new WmsStocktakeSubmitVO(), STORE_ID));
        assertEquals("STOCKTAKE_MISSED", exception.getErrorCode());
        verify(stocktakeOrderMapper, never()).update(any(), any());
    }

    @Test
    void submitShouldMoveToPendingAuditWhenMissedConfirmed() {
        WmsStocktakeServiceImpl service = newService();
        WmsStocktakeOrder order = countingOrder();
        LocalDate chosenDate = LocalDate.of(2026, 11, 30);
        order.setCheckDate(chosenDate);
        when(stocktakeOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(stocktakeItemMapper.selectList(any())).thenReturn(new ArrayList<>(List.of(
                item(1L, 21L, "9", "8", "3.00"),
                nullActualItem(2L, 22L, "5", "4.00"))));
        when(storeMapper.selectById(STORE_ID)).thenReturn(store());
        when(stocktakeOrderMapper.update(any(), any())).thenReturn(1);
        WmsStocktakeSubmitVO submitVO = new WmsStocktakeSubmitVO();
        submitVO.setConfirmMissed(true);

        service.submit(ORDER_ID, submitVO, STORE_ID);

        ArgumentCaptor<LambdaUpdateWrapper<WmsStocktakeOrder>> wrapper = wrapperCaptor();
        verify(stocktakeOrderMapper).update(any(), wrapper.capture());
        // 门店建单时选的清点日期就是这笔账的归属日，提交不能把它挪到提交当天
        assertTrue(wrapper.getValue().getParamNameValuePairs().containsValue(chosenDate));
        assertEquals(Integer.valueOf(2), order.getTotalItems());
        assertEquals(Integer.valueOf(1), order.getMissedItems());
        assertEquals(Integer.valueOf(1), order.getDiffItems());
        assertEquals(0, new BigDecimal("3.00").compareTo(order.getProfitAmount()));
        verify(notificationService).notifyStocktakeSubmitted(STORE_ID, "一号店", "PD-1", 2);
    }

    @Test
    void submitShouldDefaultCheckDateToTodayOnlyWhenMissing() {
        WmsStocktakeServiceImpl service = newService();
        WmsStocktakeOrder order = countingOrder();
        order.setCheckDate(null);
        when(stocktakeOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(stocktakeItemMapper.selectList(any())).thenReturn(new ArrayList<>(List.of(
                item(1L, 21L, "9", "8", "3.00"))));
        when(storeMapper.selectById(STORE_ID)).thenReturn(store());
        when(stocktakeOrderMapper.update(any(), any())).thenReturn(1);
        WmsStocktakeSubmitVO submitVO = new WmsStocktakeSubmitVO();
        submitVO.setConfirmMissed(true);

        service.submit(ORDER_ID, submitVO, STORE_ID);

        ArgumentCaptor<LambdaUpdateWrapper<WmsStocktakeOrder>> wrapper = wrapperCaptor();
        verify(stocktakeOrderMapper).update(any(), wrapper.capture());
        assertTrue(wrapper.getValue().getParamNameValuePairs().containsValue(LocalDate.now()),
                "建单时没带清点日期的旧单据，提交要补上当天而不是留空");
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<LambdaUpdateWrapper<WmsStocktakeOrder>> wrapperCaptor() {
        return ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
    }

    @Test
    void auditShouldKeepMissedRowAtBookAndOnlyWriteCountedDifference() {
        WmsStocktakeServiceImpl service = newService();
        WmsStocktakeOrder order = pendingFullOrder();
        List<WmsStocktakeItem> items = new ArrayList<>(List.of(
                item(1L, 21L, "9", "8", "3.00"),
                nullActualItem(2L, 22L, "5", "4.00")));
        when(stocktakeOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(stocktakeItemMapper.selectList(any())).thenReturn(items);
        when(inventoryMapper.selectCount(any())).thenReturn(1L);
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, 21L)).thenReturn(List.of(inventory(21L, "8")));
        when(inventoryMapper.selectList(any())).thenReturn(List.of(inventory(22L, "5")));
        when(stocktakeOrderMapper.update(any(), any())).thenReturn(1);

        auditWithLogin(service, passAudit());

        // 漏盘行不改账，只有已盘的 21 号商品写盘盈流水
        ArgumentCaptor<WmsInventoryMoveDTO> moveCaptor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport, times(1)).move(moveCaptor.capture());
        assertEquals(21L, moveCaptor.getValue().getProductId());
        assertEquals(0, new BigDecimal("1").compareTo(moveCaptor.getValue().getChangeQty()));

        ArgumentCaptor<WmsStocktakeItem> patchCaptor = ArgumentCaptor.forClass(WmsStocktakeItem.class);
        verify(stocktakeItemMapper, times(2)).updateById(patchCaptor.capture());
        WmsStocktakeItem missedPatch = patchCaptor.getAllValues().stream()
                .filter(patch -> patch.getId() == 2L).findFirst().orElseThrow();
        // 账面快照刷新为实时可用量，差异归零
        assertEquals(0, new BigDecimal("5").compareTo(missedPatch.getBookQty()));
        assertEquals(0, BigDecimal.ZERO.compareTo(missedPatch.getDiffQty()));
        assertEquals(0, BigDecimal.ZERO.compareTo(missedPatch.getDiffAmount()));

        assertEquals(Integer.valueOf(1), order.getDiffItems());
        assertEquals(0, new BigDecimal("3.00").compareTo(order.getProfitAmount()));
        assertEquals(0, BigDecimal.ZERO.compareTo(order.getLossAmount()));
        verify(notificationService).notifyStocktakeApproved(STORE_ID, "PD-1");
    }

    @Test
    void auditShouldComputeDifferencePerBatchAndForceMoveOnThatBatch() {
        WmsStocktakeServiceImpl service = newService();
        WmsStocktakeOrder order = pendingFullOrder();
        // B1 登记时快照 5，审核时 B1 仍是 5、B2 有 3，差异只能与本批次比
        WmsStocktakeItem b1 = item(1L, 21L, "4", "5", "3.00");
        b1.setBatchNo("B1");
        List<WmsStocktakeItem> items = new ArrayList<>(List.of(b1));

        when(stocktakeOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(stocktakeItemMapper.selectList(any())).thenReturn(items);
        when(inventoryMapper.selectCount(any())).thenReturn(1L);
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, 21L)).thenReturn(List.of(
                batchedInventory(21L, "B1", "5", null, null),
                batchedInventory(21L, "B2", "3", null, null)));
        when(stocktakeOrderMapper.update(any(), any())).thenReturn(1);

        auditWithLogin(service, passAudit());

        ArgumentCaptor<WmsInventoryMoveDTO> moveCaptor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport).move(moveCaptor.capture());
        WmsInventoryMoveDTO move = moveCaptor.getValue();
        // 盘亏只扣 B1，且严格按批次扣减，不能被先到期先出挪去 B2
        assertEquals("B1", move.getBatchNo());
        assertTrue(move.getForceBatch());
        assertEquals(0, new BigDecimal("-1").compareTo(move.getChangeQty()));

        ArgumentCaptor<WmsStocktakeItem> patchCaptor = ArgumentCaptor.forClass(WmsStocktakeItem.class);
        verify(stocktakeItemMapper).updateById(patchCaptor.capture());
        WmsStocktakeItem patch = patchCaptor.getValue();
        // 账面只取 B1 的可用量 5，不叠加同为 21 号的 B2
        assertEquals(0, new BigDecimal("5").compareTo(patch.getBookQty()));
        assertEquals(0, new BigDecimal("-1").compareTo(patch.getDiffQty()));
        assertEquals(0, new BigDecimal("3.00").compareTo(order.getLossAmount()));
        assertEquals(0, new BigDecimal("-3.00").compareTo(order.getDiffAmount()));
    }

    @Test
    void auditShouldForceMoveOnUnbatchedBucketForLegacyRow() {
        WmsStocktakeServiceImpl service = newService();
        WmsStocktakeOrder order = pendingFullOrder();
        WmsStocktakeItem legacy = item(1L, 21L, "3", "8", "3.00");
        legacy.setBatchNo("");
        List<WmsStocktakeItem> items = new ArrayList<>(List.of(legacy));

        when(stocktakeOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(stocktakeItemMapper.selectList(any())).thenReturn(items);
        when(inventoryMapper.selectCount(any())).thenReturn(1L);
        // 未分批历史行与同商品的批次行并存时，空桶只能与空桶比，不能被先到期先出扣到 B1
        when(inventoryMapper.selectAllForUpdate(WAREHOUSE_ID, 21L)).thenReturn(List.of(
                batchedInventory(21L, "B1", "10", null, null),
                inventory(21L, "8")));
        when(stocktakeOrderMapper.update(any(), any())).thenReturn(1);

        auditWithLogin(service, passAudit());

        ArgumentCaptor<WmsInventoryMoveDTO> moveCaptor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport).move(moveCaptor.capture());
        WmsInventoryMoveDTO move = moveCaptor.getValue();
        assertEquals("", move.getBatchNo());
        assertTrue(move.getForceBatch());
        assertEquals(0, new BigDecimal("-5").compareTo(move.getChangeQty()));

        ArgumentCaptor<WmsStocktakeItem> patchCaptor = ArgumentCaptor.forClass(WmsStocktakeItem.class);
        verify(stocktakeItemMapper).updateById(patchCaptor.capture());
        assertEquals(0, new BigDecimal("8").compareTo(patchCaptor.getValue().getBookQty()));
        assertEquals(0, new BigDecimal("-5").compareTo(patchCaptor.getValue().getDiffQty()));
        assertEquals(0, new BigDecimal("15.00").compareTo(order.getLossAmount()));
    }

    @Test
    void auditShouldRefreshMissedBatchRowWithOnlyThatBatchAvailable() {
        WmsStocktakeServiceImpl service = newService();
        WmsStocktakeOrder order = pendingFullOrder();
        WmsStocktakeItem missed = nullActualItem(2L, 21L, "9", "3.00");
        missed.setBatchNo("B1");
        List<WmsStocktakeItem> items = new ArrayList<>(List.of(missed));

        when(stocktakeOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(stocktakeItemMapper.selectList(any())).thenReturn(items);
        when(inventoryMapper.selectList(any())).thenReturn(List.of(
                batchedInventory(21L, "B1", "5", null, null),
                batchedInventory(21L, "B2", "3", null, null)));
        when(stocktakeOrderMapper.update(any(), any())).thenReturn(1);

        auditWithLogin(service, passAudit());

        // 漏盘批次行不改账，账面只刷新为该批次的实时可用量
        verifyNoInteractions(inventoryMovementSupport);
        ArgumentCaptor<WmsStocktakeItem> patchCaptor = ArgumentCaptor.forClass(WmsStocktakeItem.class);
        verify(stocktakeItemMapper).updateById(patchCaptor.capture());
        assertEquals(0, new BigDecimal("5").compareTo(patchCaptor.getValue().getBookQty()));
        assertEquals(0, BigDecimal.ZERO.compareTo(patchCaptor.getValue().getDiffQty()));
        assertEquals(Integer.valueOf(0), order.getDiffItems());
        verify(notificationService).notifyStocktakeApproved(STORE_ID, "PD-1");
    }

    @Test
    void detailShouldCarryBatchExpiryAndPerBatchLockedQty() {
        WmsStocktakeServiceImpl service = newService();
        WmsStocktakeItem b1 = nullActualItem(1L, 21L, "8", "3.00");
        b1.setBatchNo("B1");
        b1.setExpiryDate(LocalDate.of(2026, 12, 31));
        WmsStocktakeItem b2 = nullActualItem(2L, 21L, "4", "3.00");
        b2.setBatchNo("B2");
        b2.setExpiryDate(LocalDate.of(2027, 1, 15));

        when(stocktakeOrderMapper.selectById(ORDER_ID)).thenReturn(pendingFullOrder());
        when(stocktakeItemMapper.selectList(any())).thenReturn(List.of(b1, b2));
        when(storeNameSupport.loadStoreNames(any())).thenReturn(Map.of(STORE_ID, "一号店"));
        when(inventoryMapper.selectList(any())).thenReturn(List.of(
                batchedInventory(21L, "B1", "10", "2", null),
                batchedInventory(21L, "B2", "4", "1", null)));
        when(inventoryLogMapper.selectLastOutboundByProducts(any(), any())).thenReturn(List.of());

        WmsStocktakeOrderDTO detail = service.detail(ORDER_ID, null);

        WmsStocktakeItemDTO first = detail.getItems().get(0);
        assertEquals("B1", first.getBatchNo());
        assertEquals(LocalDate.of(2026, 12, 31), first.getExpiryDate());
        // 在途占用按行所属批次取，不能把另一批次的占用算到本行
        assertEquals(0, new BigDecimal("2").compareTo(first.getLockedQty()));
        WmsStocktakeItemDTO second = detail.getItems().get(1);
        assertEquals("B2", second.getBatchNo());
        assertEquals(LocalDate.of(2027, 1, 15), second.getExpiryDate());
        assertEquals(0, new BigDecimal("1").compareTo(second.getLockedQty()));
    }

    @Test
    void pageShouldFilterByCheckDateNotEffectiveTime() {
        WmsStocktakeServiceImpl service = newService();
        WmsStocktakeQueryVO query = new WmsStocktakeQueryVO();
        query.setStartTime(LocalDate.of(2026, 12, 1));
        query.setEndTime(LocalDate.of(2026, 12, 10));
        when(stocktakeOrderMapper.selectPage(any(), any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(storeNameSupport.loadStoreNames(any())).thenReturn(Map.of());

        service.pageStocktake(new PageParam(), query);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<WmsStocktakeOrder>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(stocktakeOrderMapper).selectPage(any(), captor.capture());
        Wrapper<WmsStocktakeOrder> wrapper = captor.getValue();
        // 列表展示的是清点日期，筛选也必须在同一列上，否则 12 月清点、1 月生效的单子会落错区间
        assertTrue(wrapper.getSqlSegment().contains("check_date"));
        assertFalse(wrapper.getSqlSegment().contains("effective_time"));
        assertTrue(((AbstractWrapper<?, ?, ?>) wrapper).getParamNameValuePairs()
                .containsValue(LocalDate.of(2026, 12, 1)));
        assertTrue(((AbstractWrapper<?, ?, ?>) wrapper).getParamNameValuePairs()
                .containsValue(LocalDate.of(2026, 12, 10)));
    }

    @Test
    void detailShouldCarryLastOutboundTimeForZeroMovementHint() {
        WmsStocktakeServiceImpl service = newService();
        when(stocktakeOrderMapper.selectById(ORDER_ID)).thenReturn(pendingOrder());
        when(stocktakeItemMapper.selectList(any())).thenReturn(List.of(item(1L, 21L, "10", "9", "3.00")));
        when(storeNameSupport.loadStoreNames(any())).thenReturn(Map.of(STORE_ID, "城东门店"));
        WmsProductLastOutboundDTO lastOutbound = new WmsProductLastOutboundDTO();
        lastOutbound.setProductId(21L);
        lastOutbound.setLastOutboundTime(LocalDateTime.of(2026, 11, 1, 8, 30));
        when(inventoryLogMapper.selectLastOutboundByProducts(any(), any())).thenReturn(List.of(lastOutbound));

        WmsStocktakeOrderDTO detail = service.detail(ORDER_ID, null);

        assertEquals(LocalDateTime.of(2026, 11, 1, 8, 30),
                detail.getItems().get(0).getLastOutboundTime());
    }

    private WmsStocktakeServiceImpl newService() {
        WmsStocktakeSupport stocktakeSupport = new WmsStocktakeSupport(inventoryMapper, stocktakeItemMapper,
                inventoryMovementSupport);
        return new WmsStocktakeServiceImpl(stocktakeOrderMapper, stocktakeItemMapper, inventoryLogMapper,
                storeMapper, storeWarehouseSupport, stocktakeSupport, storeNameSupport, productSupport,
                notificationService);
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

    /** 门店发起盘点依赖 Sa-Token 取操作人，未登录时操作人留空 */
    private Long createWithLogin(WmsStocktakeServiceImpl service, WmsStocktakeSaveVO saveVO) {
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::isLogin).thenReturn(false);
            return service.create(saveVO, STORE_ID);
        }
    }

    private WmsStocktakeSaveVO fullSaveVO() {
        WmsStocktakeSaveVO saveVO = new WmsStocktakeSaveVO();
        saveVO.setStocktakeType(StatusEnum.WmsStocktakeType.FULL.getValue());
        return saveVO;
    }

    private WmsStocktakeOrder countingOrder() {
        WmsStocktakeOrder order = pendingFullOrder();
        order.setStatus(StatusEnum.WmsStocktakeStatus.COUNTING.getValue());
        return order;
    }

    private WmsStocktakeOrder pendingFullOrder() {
        WmsStocktakeOrder order = new WmsStocktakeOrder();
        order.setId(ORDER_ID);
        order.setStocktakeNo("PD-1");
        order.setWarehouseId(WAREHOUSE_ID);
        order.setStoreId(STORE_ID);
        order.setStocktakeType(StatusEnum.WmsStocktakeType.FULL.getValue());
        order.setSourceType(WmsSourceType.STORE_SUBMIT);
        order.setStatus(StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue());
        return order;
    }

    private Store store() {
        Store store = new Store();
        store.setId(STORE_ID);
        store.setStoreName("一号店");
        return store;
    }

    private WmsWarehouse warehouse() {
        WmsWarehouse warehouse = new WmsWarehouse();
        warehouse.setId(WAREHOUSE_ID);
        return warehouse;
    }

    private Product product(Long id, String referencePrice) {
        Product product = new Product();
        product.setId(id);
        product.setProductCode("P" + id);
        product.setProductName("商品" + id);
        product.setUnit("KG");
        product.setReferencePrice(new BigDecimal(referencePrice));
        return product;
    }

    private WmsStocktakeCountVO.Line countLine(Long itemId, Long productId, String actualQty) {
        WmsStocktakeCountVO.Line line = new WmsStocktakeCountVO.Line();
        line.setItemId(itemId);
        line.setProductId(productId);
        line.setActualQty(actualQty == null ? null : new BigDecimal(actualQty));
        return line;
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
        item.setDiffQty(item.getActualQty().subtract(item.getBookQty()));
        item.setUnitPrice(new BigDecimal(unitPrice));
        item.setDiffAmount(item.getDiffQty().multiply(item.getUnitPrice()));
        return item;
    }

    private WmsStocktakeItem nullActualItem(Long id, Long productId, String bookQty, String unitPrice) {
        WmsStocktakeItem item = item(id, productId, "0", bookQty, unitPrice);
        item.setActualQty(null);
        item.setDiffQty(BigDecimal.ZERO);
        return item;
    }

    private WmsInventory inventory(Long productId, String quantity) {
        return inventory(productId, quantity, null);
    }

    private WmsInventory inventory(Long productId, String quantity, String lockedQty) {
        WmsInventory inventory = new WmsInventory();
        inventory.setWarehouseId(WAREHOUSE_ID);
        inventory.setStoreId(STORE_ID);
        inventory.setProductId(productId);
        inventory.setProductCode("P" + productId);
        inventory.setProductName("商品" + productId);
        inventory.setUnit("KG");
        inventory.setQuantity(new BigDecimal(quantity));
        if (lockedQty != null) {
            inventory.setLockedQty(new BigDecimal(lockedQty));
        }
        return inventory;
    }

    private WmsInventory batchedInventory(Long productId, String batchNo, String quantity,
                                          String lockedQty, String unitCost) {
        WmsInventory inventory = inventory(productId, quantity, lockedQty);
        inventory.setBatchNo(batchNo);
        if (unitCost != null) {
            inventory.setUnitCost(new BigDecimal(unitCost));
        }
        return inventory;
    }
}
