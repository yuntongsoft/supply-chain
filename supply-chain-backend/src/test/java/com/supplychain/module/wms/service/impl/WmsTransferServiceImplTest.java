package com.supplychain.module.wms.service.impl;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.wms.dto.InventoryMoveLine;
import com.supplychain.module.wms.dto.InventoryMoveResult;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.entity.WmsInboundItem;
import com.supplychain.module.wms.entity.WmsInboundOrder;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.entity.WmsOutboundItem;
import com.supplychain.module.wms.entity.WmsOutboundOrder;
import com.supplychain.module.wms.entity.WmsTransferItem;
import com.supplychain.module.wms.entity.WmsTransferOrder;
import com.supplychain.module.wms.entity.WmsWarehouse;
import com.supplychain.module.wms.mapper.WmsInboundItemMapper;
import com.supplychain.module.wms.mapper.WmsInboundOrderMapper;
import com.supplychain.module.wms.mapper.WmsInventoryMapper;
import com.supplychain.module.wms.mapper.WmsOutboundItemMapper;
import com.supplychain.module.wms.mapper.WmsOutboundOrderMapper;
import com.supplychain.module.wms.mapper.WmsTransferItemMapper;
import com.supplychain.module.wms.mapper.WmsTransferOrderMapper;
import com.supplychain.module.wms.support.InventoryMovementSupport;
import com.supplychain.module.wms.support.StoreWarehouseSupport;
import com.supplychain.module.wms.support.WmsProductSupport;
import com.supplychain.module.wms.support.WmsSourceType;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import com.supplychain.module.wms.support.WmsTransferSupport;
import com.supplychain.module.wms.vo.WmsTransferAuditVO;
import com.supplychain.module.wms.vo.WmsTransferReceiveVO;
import com.supplychain.module.wms.vo.WmsTransferSaveVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 调拨审核/收货链单元测试：审核成对写 9/4 流水并锁在途、成对生成凭证，
 * 收货只解锁不改数量，状态被并发推进或非调入店收货时不落库。
 * 用真实的 WmsTransferSupport 走规则，只 mock 库存移动入口与凭证 Mapper。
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@ExtendWith(MockitoExtension.class)
class WmsTransferServiceImplTest {

    private static final Long ORDER_ID = 900L;
    private static final Long FROM_STORE_ID = 5L;
    private static final Long TO_STORE_ID = 6L;
    private static final Long FROM_WAREHOUSE_ID = 10L;
    private static final Long TO_WAREHOUSE_ID = 20L;
    private static final String TRANSFER_NO = "TR-1";

    @Mock
    private WmsTransferOrderMapper transferOrderMapper;
    @Mock
    private WmsTransferItemMapper transferItemMapper;
    @Mock
    private WmsInboundOrderMapper inboundOrderMapper;
    @Mock
    private StoreMapper storeMapper;
    @Mock
    private StoreWarehouseSupport storeWarehouseSupport;
    @Mock
    private WmsStoreNameSupport storeNameSupport;
    @Mock
    private WmsProductSupport productSupport;
    @Mock
    private SysNotificationService notificationService;
    @Mock
    private WmsInventoryMapper inventoryMapper;
    @Mock
    private WmsOutboundOrderMapper outboundOrderMapper;
    @Mock
    private WmsOutboundItemMapper outboundItemMapper;
    @Mock
    private WmsInboundItemMapper inboundItemMapper;
    @Mock
    private InventoryMovementSupport inventoryMovementSupport;

    /**
     * 脱离 MyBatis-Plus 容器时 lambda 列缓存不会装填，
     * LambdaUpdateWrapper.set 解析列名会直接抛「can not find lambda cache」
     */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, WmsTransferOrder.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, WmsTransferItem.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, WmsInboundOrder.class));
    }

    @Test
    void auditShouldPairLogsLockInTransitAndCreateVouchers() {
        WmsTransferServiceImpl service = newService();
        WmsTransferOrder order = pendingOrder();
        // 故意乱序传入，审核必须按商品 ID 升序加锁
        List<WmsTransferItem> items = new ArrayList<>(List.of(
                item(22L, "2", "2.00"),
                item(21L, "3", "3.00")));

        when(transferOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(transferItemMapper.selectList(any())).thenReturn(items);
        when(transferOrderMapper.update(any(), any())).thenReturn(1);
        when(outboundOrderMapper.insert(any(WmsOutboundOrder.class))).thenAnswer(invocation -> {
            WmsOutboundOrder voucher = invocation.getArgument(0);
            voucher.setId(501L);
            return 1;
        });
        when(inboundOrderMapper.insert(any(WmsInboundOrder.class))).thenAnswer(invocation -> {
            WmsInboundOrder voucher = invocation.getArgument(0);
            voucher.setId(601L);
            return 1;
        });
        when(storeNameSupport.loadStoreNames(any()))
                .thenReturn(Map.of(FROM_STORE_ID, "调出门店", TO_STORE_ID, "调入门店"));
        when(inventoryMovementSupport.moveWithCost(any(WmsInventoryMoveDTO.class))).thenAnswer(invocation -> {
            WmsInventoryMoveDTO cmd = invocation.getArgument(0);
            return moveResult("B" + cmd.getProductId(), cmd.getChangeQty(), "3.0000", null, null, null);
        });

        withLogin(() -> service.audit(ORDER_ID, passAudit()));

        ArgumentCaptor<WmsInventoryMoveDTO> outCaptor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport, times(2)).moveWithCost(outCaptor.capture());
        List<WmsInventoryMoveDTO> outMoves = outCaptor.getAllValues();
        assertMove(outMoves.get(0), 21L, FROM_WAREHOUSE_ID, FROM_STORE_ID,
                StatusEnum.WmsChangeType.TRANSFER_OUT.getValue(), "-3");
        assertMove(outMoves.get(1), 22L, FROM_WAREHOUSE_ID, FROM_STORE_ID,
                StatusEnum.WmsChangeType.TRANSFER_OUT.getValue(), "-2");
        for (WmsInventoryMoveDTO move : outMoves) {
            assertNotNull(move.getOperateTime());
            assertEquals(order.getTransferTime(), move.getOperateTime());
        }

        // 调入逐批次单独落账，批次号随扣减结果带回
        ArgumentCaptor<WmsInventoryMoveDTO> inCaptor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport, times(2)).move(inCaptor.capture());
        List<WmsInventoryMoveDTO> inMoves = inCaptor.getAllValues();
        assertMove(inMoves.get(0), 21L, TO_WAREHOUSE_ID, TO_STORE_ID,
                StatusEnum.WmsChangeType.TRANSFER_IN.getValue(), "3");
        assertEquals("B21", inMoves.get(0).getBatchNo());
        assertMove(inMoves.get(1), 22L, TO_WAREHOUSE_ID, TO_STORE_ID,
                StatusEnum.WmsChangeType.TRANSFER_IN.getValue(), "2");
        assertEquals("B22", inMoves.get(1).getBatchNo());

        verify(inventoryMovementSupport).lockInTransit(TO_WAREHOUSE_ID, 21L, "商品21",
                new BigDecimal("3"), "B21");
        verify(inventoryMovementSupport).lockInTransit(TO_WAREHOUSE_ID, 22L, "商品22",
                new BigDecimal("2"), "B22");
        // 单批次商品不拆行：原地回写首行，没有子行
        verify(transferItemMapper, times(2)).updateById(any(WmsTransferItem.class));
        verify(transferItemMapper, never()).insert(any(WmsTransferItem.class));

        ArgumentCaptor<WmsOutboundOrder> outboundCaptor = ArgumentCaptor.forClass(WmsOutboundOrder.class);
        verify(outboundOrderMapper).insert(outboundCaptor.capture());
        WmsOutboundOrder outbound = outboundCaptor.getValue();
        assertEquals(order.getTransferType(), outbound.getOutboundType());
        assertEquals(WmsTransferSupport.LOG_SOURCE_TYPE_TRANSFER, outbound.getSourceType());
        assertEquals(TRANSFER_NO, outbound.getSourceNo());
        assertEquals(StatusEnum.WmsOutboundStatus.OUTBOUND.getValue(), outbound.getStatus());
        assertNotNull(outbound.getOutboundTime());
        verify(outboundItemMapper, times(2)).insert(any(WmsOutboundItem.class));

        ArgumentCaptor<WmsInboundOrder> inboundCaptor = ArgumentCaptor.forClass(WmsInboundOrder.class);
        verify(inboundOrderMapper).insert(inboundCaptor.capture());
        WmsInboundOrder inbound = inboundCaptor.getValue();
        assertEquals(StatusEnum.WmsInboundType.TRANSFER.getValue(), inbound.getInboundType());
        assertEquals(StatusEnum.WmsInboundStatus.PENDING_RECEIPT.getValue(), inbound.getStatus());
        assertEquals(TO_STORE_ID, inbound.getStoreId());
        assertEquals(ORDER_ID, inbound.getSourceId());
        assertNullInboundTime(inbound);
        ArgumentCaptor<WmsInboundItem> inboundItemCaptor = ArgumentCaptor.forClass(WmsInboundItem.class);
        verify(inboundItemMapper, times(2)).insert(inboundItemCaptor.capture());
        for (WmsInboundItem voucherItem : inboundItemCaptor.getAllValues()) {
            // 数量已随流水入账，凭证预填满额，收货只转状态不再改数量
            assertEquals(0, voucherItem.getExpectedQty().compareTo(voucherItem.getReceivedQty()));
            assertEquals(0, voucherItem.getExpectedQty().compareTo(voucherItem.getQualifiedQty()));
        }

        assertTrue(order.getOutboundNo().startsWith("OB"));
        assertTrue(order.getInboundNo().startsWith("IN"));
        verify(notificationService).notifyTransferApproved(TO_STORE_ID, "调出门店", TRANSFER_NO);
    }

    @Test
    void auditShouldSplitAcrossBatchesAndCarryBatchCostToTarget() {
        WmsTransferServiceImpl service = newService();
        WmsTransferOrder order = pendingOrder();
        order.setTotalItems(1);
        order.setTotalQty(new BigDecimal("3"));
        order.setTotalAmount(new BigDecimal("6.00"));
        WmsTransferItem origin = item(21L, "3", "2.00");
        origin.setId(301L);
        List<WmsTransferItem> items = new ArrayList<>(List.of(origin));

        when(transferOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(transferItemMapper.selectList(any())).thenReturn(items);
        when(transferOrderMapper.update(any(), any())).thenReturn(1);
        when(outboundOrderMapper.insert(any(WmsOutboundOrder.class))).thenAnswer(invocation -> {
            ((WmsOutboundOrder) invocation.getArgument(0)).setId(501L);
            return 1;
        });
        when(inboundOrderMapper.insert(any(WmsInboundOrder.class))).thenAnswer(invocation -> {
            ((WmsInboundOrder) invocation.getArgument(0)).setId(601L);
            return 1;
        });
        when(storeNameSupport.loadStoreNames(any()))
                .thenReturn(Map.of(FROM_STORE_ID, "调出门店", TO_STORE_ID, "调入门店"));
        LocalDate production = LocalDate.of(2026, 9, 1);
        LocalDate earlyExpiry = LocalDate.of(2027, 3, 1);
        LocalDate lateExpiry = LocalDate.of(2027, 9, 1);
        when(inventoryMovementSupport.moveWithCost(any(WmsInventoryMoveDTO.class))).thenReturn(
                moveResult(
                        moveLine("B-EARLY", "-2.00", "2.0000", production, earlyExpiry, 88L),
                        moveLine("B-LATE", "-1.00", "2.5000", production, lateExpiry, 88L)));

        withLogin(() -> service.audit(ORDER_ID, passAudit()));

        // 拆行后单据项数随明细行数回写，列表与详情不再显示登记时的商品数
        assertEquals(Integer.valueOf(2), order.getTotalItems());
        // 首行沿用原明细，第二个批次插入子行；金额按登记单价分摊，末行承接差额后合计仍是 6.00
        ArgumentCaptor<WmsTransferItem> updatedCaptor = ArgumentCaptor.forClass(WmsTransferItem.class);
        verify(transferItemMapper).updateById(updatedCaptor.capture());
        WmsTransferItem first = updatedCaptor.getValue();
        assertEquals(301L, first.getId());
        assertEquals("B-EARLY", first.getBatchNo());
        assertEquals(earlyExpiry, first.getExpiryDate());
        assertEquals(88L, first.getSupplierId());
        assertEquals(0, new BigDecimal("2.00").compareTo(first.getTransferQty()));
        assertEquals(0, new BigDecimal("4.00").compareTo(first.getAmount()));

        ArgumentCaptor<WmsTransferItem> insertedCaptor = ArgumentCaptor.forClass(WmsTransferItem.class);
        verify(transferItemMapper).insert(insertedCaptor.capture());
        WmsTransferItem second = insertedCaptor.getValue();
        assertNull(second.getId());
        assertEquals(ORDER_ID, second.getTransferId());
        assertEquals("B-LATE", second.getBatchNo());
        assertEquals(lateExpiry, second.getExpiryDate());
        assertEquals(88L, second.getSupplierId());
        assertEquals(0, new BigDecimal("1.00").compareTo(second.getTransferQty()));
        assertEquals(0, new BigDecimal("2.00").compareTo(second.getAmount()));

        // 调入按批次实际成本各落一笔，在途占用也锚定同一批次
        ArgumentCaptor<WmsInventoryMoveDTO> inCaptor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport, times(2)).move(inCaptor.capture());
        List<WmsInventoryMoveDTO> inMoves = inCaptor.getAllValues();
        assertMove(inMoves.get(0), 21L, TO_WAREHOUSE_ID, TO_STORE_ID,
                StatusEnum.WmsChangeType.TRANSFER_IN.getValue(), "2");
        assertEquals("B-EARLY", inMoves.get(0).getBatchNo());
        assertEquals(0, new BigDecimal("2.0000").compareTo(inMoves.get(0).getUnitCost()));
        assertEquals(earlyExpiry, inMoves.get(0).getExpiryDate());
        assertEquals(88L, inMoves.get(0).getSupplierId());
        assertMove(inMoves.get(1), 21L, TO_WAREHOUSE_ID, TO_STORE_ID,
                StatusEnum.WmsChangeType.TRANSFER_IN.getValue(), "1");
        assertEquals("B-LATE", inMoves.get(1).getBatchNo());
        assertEquals(0, new BigDecimal("2.5000").compareTo(inMoves.get(1).getUnitCost()));
        verify(inventoryMovementSupport).lockInTransit(TO_WAREHOUSE_ID, 21L, "商品21",
                new BigDecimal("2.00"), "B-EARLY");
        verify(inventoryMovementSupport).lockInTransit(TO_WAREHOUSE_ID, 21L, "商品21",
                new BigDecimal("1.00"), "B-LATE");

        // 成对凭证明细逐批次留痕，入库凭证同时携带生产日期
        ArgumentCaptor<WmsOutboundItem> outItemCaptor = ArgumentCaptor.forClass(WmsOutboundItem.class);
        verify(outboundItemMapper, times(2)).insert(outItemCaptor.capture());
        List<WmsOutboundItem> outboundItems = outItemCaptor.getAllValues();
        assertEquals("B-EARLY", outboundItems.get(0).getBatchNo());
        assertEquals(earlyExpiry, outboundItems.get(0).getExpiryDate());
        assertEquals("B-LATE", outboundItems.get(1).getBatchNo());
        assertEquals(lateExpiry, outboundItems.get(1).getExpiryDate());

        ArgumentCaptor<WmsInboundItem> inItemCaptor = ArgumentCaptor.forClass(WmsInboundItem.class);
        verify(inboundItemMapper, times(2)).insert(inItemCaptor.capture());
        List<WmsInboundItem> inboundItems = inItemCaptor.getAllValues();
        assertEquals("B-EARLY", inboundItems.get(0).getBatchNo());
        assertEquals(production, inboundItems.get(0).getProductionDate());
        assertEquals(earlyExpiry, inboundItems.get(0).getExpiryDate());
        assertEquals(0, new BigDecimal("2.00").compareTo(inboundItems.get(0).getExpectedQty()));
        assertEquals("B-LATE", inboundItems.get(1).getBatchNo());
        assertEquals(0, new BigDecimal("1.00").compareTo(inboundItems.get(1).getExpectedQty()));
    }

    @Test
    void auditShouldPlanFefoWhenFromWarehouseLocksSecond() {
        WmsTransferServiceImpl service = newService();
        Long highWarehouseId = 40L;
        Long lowWarehouseId = 30L;
        WmsTransferOrder order = pendingOrder();
        order.setFromWarehouseId(highWarehouseId);
        order.setToWarehouseId(lowWarehouseId);
        order.setTotalItems(1);
        order.setTotalQty(new BigDecimal("3"));
        order.setTotalAmount(new BigDecimal("6.00"));
        List<WmsTransferItem> items = new ArrayList<>(List.of(item(21L, "3", "2.00")));

        when(transferOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(transferItemMapper.selectList(any())).thenReturn(items);
        when(transferOrderMapper.update(any(), any())).thenReturn(1);
        when(outboundOrderMapper.insert(any(WmsOutboundOrder.class))).thenAnswer(invocation -> {
            ((WmsOutboundOrder) invocation.getArgument(0)).setId(501L);
            return 1;
        });
        when(inboundOrderMapper.insert(any(WmsInboundOrder.class))).thenAnswer(invocation -> {
            ((WmsInboundOrder) invocation.getArgument(0)).setId(601L);
            return 1;
        });
        when(storeNameSupport.loadStoreNames(any()))
                .thenReturn(Map.of(FROM_STORE_ID, "调出门店", TO_STORE_ID, "调入门店"));
        when(inventoryMovementSupport.planFefo(highWarehouseId, 21L, "商品21", new BigDecimal("3")))
                .thenReturn(List.of(
                        moveLine("B-EARLY", "-2", "2.0000", null, null, null),
                        moveLine("B-LATE", "-1", "2.5000", null, null, null)));

        withLogin(() -> service.audit(ORDER_ID, passAudit()));

        verify(inventoryMovementSupport).planFefo(highWarehouseId, 21L, "商品21", new BigDecimal("3"));
        // 调出仓 ID 更大时必须先锁调入仓：先把预排的批次搬进调入仓，再逐批从调出仓扣减
        ArgumentCaptor<WmsInventoryMoveDTO> moveCaptor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport, times(4)).move(moveCaptor.capture());
        List<WmsInventoryMoveDTO> moves = moveCaptor.getAllValues();
        assertMove(moves.get(0), 21L, lowWarehouseId, TO_STORE_ID,
                StatusEnum.WmsChangeType.TRANSFER_IN.getValue(), "2");
        assertEquals("B-EARLY", moves.get(0).getBatchNo());
        assertMove(moves.get(1), 21L, lowWarehouseId, TO_STORE_ID,
                StatusEnum.WmsChangeType.TRANSFER_IN.getValue(), "1");
        assertEquals("B-LATE", moves.get(1).getBatchNo());
        assertMove(moves.get(2), 21L, highWarehouseId, FROM_STORE_ID,
                StatusEnum.WmsChangeType.TRANSFER_OUT.getValue(), "-2");
        assertEquals("B-EARLY", moves.get(2).getBatchNo());
        assertTrue(moves.get(2).getForceBatch());
        assertMove(moves.get(3), 21L, highWarehouseId, FROM_STORE_ID,
                StatusEnum.WmsChangeType.TRANSFER_OUT.getValue(), "-1");
        assertEquals("B-LATE", moves.get(3).getBatchNo());
        assertTrue(moves.get(3).getForceBatch());
        verify(inventoryMovementSupport, never()).moveWithCost(any(WmsInventoryMoveDTO.class));
    }

    @Test
    void auditShouldRollbackWhenAvailableStockNotEnough() {
        WmsTransferServiceImpl service = newService();
        WmsTransferOrder order = pendingOrder();
        List<WmsTransferItem> items = new ArrayList<>(List.of(item(21L, "5", "3.00")));

        when(transferOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(transferItemMapper.selectList(any())).thenReturn(items);
        doThrow(new BusinessException("INSUFFICIENT_STOCK", "商品[商品21]可用库存不足"))
                .when(inventoryMovementSupport).moveWithCost(any(WmsInventoryMoveDTO.class));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> withLogin(() -> service.audit(ORDER_ID, passAudit())));
        assertEquals("INSUFFICIENT_STOCK", exception.getErrorCode());
        // 入账失败时状态与凭证关联都不能落库，单据留在待审核
        verify(transferOrderMapper, never()).update(any(), any());
        verifyNoInteractions(outboundOrderMapper, inboundOrderMapper, notificationService);
    }

    @Test
    void auditShouldNotNotifyWhenStatusAdvancedByAnotherAuditor() {
        WmsTransferServiceImpl service = newService();
        WmsTransferOrder order = pendingOrder();
        List<WmsTransferItem> items = new ArrayList<>(List.of(item(21L, "1", "3.00")));

        when(transferOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(transferItemMapper.selectList(any())).thenReturn(items);
        when(transferOrderMapper.update(any(), any())).thenReturn(0);
        when(inventoryMovementSupport.moveWithCost(any(WmsInventoryMoveDTO.class))).thenAnswer(invocation -> {
            WmsInventoryMoveDTO cmd = invocation.getArgument(0);
            return moveResult("B" + cmd.getProductId(), cmd.getChangeQty(), "3.0000", null, null, null);
        });

        BusinessException exception = assertThrows(BusinessException.class,
                () -> withLogin(() -> service.audit(ORDER_ID, passAudit())));
        assertEquals("INVALID_STATUS", exception.getErrorCode());
        verifyNoInteractions(notificationService);
    }

    @Test
    void receiveShouldUnlockInTransitWithoutChangingQuantity() {
        WmsTransferServiceImpl service = newService();
        WmsTransferOrder order = pendingReceiptOrder();
        List<WmsTransferItem> items = new ArrayList<>(List.of(
                item(22L, "2", "2.00"),
                item(21L, "3", "3.00")));

        when(transferOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(transferItemMapper.selectList(any())).thenReturn(items);
        when(transferOrderMapper.update(any(), any())).thenReturn(1);
        when(inboundOrderMapper.update(any(), any())).thenReturn(1);

        WmsTransferReceiveVO receiveVO = new WmsTransferReceiveVO();
        receiveVO.setRemark("已清点无误");
        withLogin(() -> service.receive(ORDER_ID, receiveVO, TO_STORE_ID));

        // 商品 ID 升序逐行解锁，数量不再走流水；历史明细批次为空时按先到期先出释放
        verify(inventoryMovementSupport).unlockInTransit(TO_WAREHOUSE_ID, 21L, "商品21",
                new BigDecimal("3"), null);
        verify(inventoryMovementSupport).unlockInTransit(TO_WAREHOUSE_ID, 22L, "商品22",
                new BigDecimal("2"), null);
        verify(inventoryMovementSupport, never()).move(any(WmsInventoryMoveDTO.class));
        verify(inboundOrderMapper).update(any(), any());
        verifyNoInteractions(notificationService);
    }

    @Test
    void receiveShouldRejectWhenStoreIsNotTheReceiver() {
        WmsTransferServiceImpl service = newService();
        WmsTransferOrder order = pendingReceiptOrder();

        when(transferOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);

        // 越权校验发生在取操作人之前，不需要登录态
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.receive(ORDER_ID, null, FROM_STORE_ID));
        assertEquals("FORBIDDEN", exception.getErrorCode());
        verifyNoInteractions(inventoryMovementSupport, transferItemMapper, inboundOrderMapper);
    }

    @Test
    void createShouldSnapshotAvailableQtyAndNotifyAdmins() {
        WmsTransferServiceImpl service = newService();
        WmsTransferSaveVO saveVO = saveVO("5");

        when(storeMapper.selectById(FROM_STORE_ID)).thenReturn(enabledStore(FROM_STORE_ID, "调出门店"));
        when(storeMapper.selectById(TO_STORE_ID)).thenReturn(enabledStore(TO_STORE_ID, "调入门店"));
        when(storeWarehouseSupport.ensureWarehouse(FROM_STORE_ID)).thenReturn(warehouse(FROM_WAREHOUSE_ID));
        when(storeWarehouseSupport.ensureWarehouse(TO_STORE_ID)).thenReturn(warehouse(TO_WAREHOUSE_ID));
        when(productSupport.requireProducts(anyList(), anyString())).thenReturn(Map.of(21L, product(21L)));
        when(inventoryMapper.selectList(any())).thenReturn(List.of(inventory(21L, "10", "2")));
        when(productSupport.latestUnitPrice(FROM_WAREHOUSE_ID, 21L)).thenReturn(new BigDecimal("3.00"));
        when(transferOrderMapper.insert(any(WmsTransferOrder.class))).thenAnswer(invocation -> {
            WmsTransferOrder inserted = invocation.getArgument(0);
            inserted.setId(ORDER_ID);
            return 1;
        });

        // 门店端登录的门店覆盖入参，防止前端伪造调出门店
        Long id = withLoginResult(() -> service.create(saveVO, FROM_STORE_ID));

        assertEquals(ORDER_ID, id);
        ArgumentCaptor<WmsTransferOrder> orderCaptor = ArgumentCaptor.forClass(WmsTransferOrder.class);
        verify(transferOrderMapper).insert(orderCaptor.capture());
        WmsTransferOrder order = orderCaptor.getValue();
        assertTrue(order.getTransferNo().startsWith("TR"));
        assertEquals(WmsSourceType.STORE_SUBMIT, order.getSourceType());
        assertEquals(FROM_STORE_ID, order.getFromStoreId());
        assertEquals(TO_STORE_ID, order.getToStoreId());
        assertEquals(StatusEnum.WmsTransferStatus.PENDING_AUDIT.getValue(), order.getStatus());
        assertEquals(Integer.valueOf(1), order.getTotalItems());
        assertEquals(0, new BigDecimal("15.00").compareTo(order.getTotalAmount()));

        ArgumentCaptor<WmsTransferItem> itemCaptor = ArgumentCaptor.forClass(WmsTransferItem.class);
        verify(transferItemMapper).insert(itemCaptor.capture());
        WmsTransferItem item = itemCaptor.getValue();
        assertEquals(ORDER_ID, item.getTransferId());
        // 账面快照取可用量（10 在库 - 2 在途），与审核扣减口径一致
        assertEquals(0, new BigDecimal("8").compareTo(item.getBookQty()));
        assertEquals(0, new BigDecimal("15.00").compareTo(item.getAmount()));

        verify(notificationService).notifyTransferSubmitted(FROM_STORE_ID, "调出门店", order.getTransferNo(), 1);
    }

    @Test
    void createShouldRejectWhenQuantityExceedsAvailable() {
        WmsTransferServiceImpl service = newService();
        WmsTransferSaveVO saveVO = saveVO("9");

        when(storeMapper.selectById(FROM_STORE_ID)).thenReturn(enabledStore(FROM_STORE_ID, "调出门店"));
        when(storeMapper.selectById(TO_STORE_ID)).thenReturn(enabledStore(TO_STORE_ID, "调入门店"));
        when(storeWarehouseSupport.ensureWarehouse(FROM_STORE_ID)).thenReturn(warehouse(FROM_WAREHOUSE_ID));
        when(storeWarehouseSupport.ensureWarehouse(TO_STORE_ID)).thenReturn(warehouse(TO_WAREHOUSE_ID));
        when(productSupport.requireProducts(anyList(), anyString())).thenReturn(Map.of(21L, product(21L)));
        when(inventoryMapper.selectList(any())).thenReturn(List.of(inventory(21L, "10", "2")));

        // 可用量校验发生在取操作人之前，不需要登录态
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.create(saveVO, FROM_STORE_ID));
        assertEquals("INSUFFICIENT_STOCK", exception.getErrorCode());
        verify(transferOrderMapper, never()).insert(any(WmsTransferOrder.class));
        verifyNoInteractions(notificationService);
    }

    private WmsTransferServiceImpl newService() {
        WmsTransferSupport transferSupport = new WmsTransferSupport(inventoryMapper, outboundOrderMapper,
                outboundItemMapper, inboundOrderMapper, inboundItemMapper, transferItemMapper,
                inventoryMovementSupport);
        return new WmsTransferServiceImpl(transferOrderMapper, transferItemMapper, inboundOrderMapper, storeMapper,
                storeWarehouseSupport, transferSupport, storeNameSupport, productSupport, notificationService);
    }

    /** 审核/收货/登记都依赖 Sa-Token 取操作人，统一在一处装登录态 */
    private void withLogin(Runnable action) {
        try (MockedStatic<StpUtil> ignored = installLogin()) {
            action.run();
        }
    }

    private Long withLoginResult(java.util.function.Supplier<Long> action) {
        try (MockedStatic<StpUtil> ignored = installLogin()) {
            return action.get();
        }
    }

    private MockedStatic<StpUtil> installLogin() {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setUsername("admin");
        user.setRealName("总部管理员");
        SaSession session = mock(SaSession.class);
        when(session.get("user")).thenReturn(user);
        MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class);
        stpUtil.when(StpUtil::isLogin).thenReturn(true);
        stpUtil.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
        stpUtil.when(StpUtil::getTokenSession).thenReturn(session);
        return stpUtil;
    }

    private void assertMove(WmsInventoryMoveDTO move, Long productId, Long warehouseId, Long storeId,
                            String changeType, String qty) {
        assertEquals(productId, move.getProductId());
        assertEquals(warehouseId, move.getWarehouseId());
        assertEquals(storeId, move.getStoreId());
        assertEquals(changeType, move.getChangeType());
        assertEquals(0, new BigDecimal(qty).compareTo(move.getChangeQty()));
        assertEquals(WmsTransferSupport.LOG_SOURCE_TYPE_TRANSFER, move.getSourceType());
        assertEquals(ORDER_ID, move.getSourceId());
        assertEquals(TRANSFER_NO, move.getSourceNo());
        assertEquals(7L, move.getOperatorId());
        assertEquals("总部管理员", move.getOperatorName());
    }

    private void assertNullInboundTime(WmsInboundOrder inbound) {
        assertNull(inbound.getInboundTime());
    }

    private InventoryMoveLine moveLine(String batchNo, String changeQty, String unitCost,
                                       LocalDate productionDate, LocalDate expiryDate, Long supplierId) {
        return InventoryMoveLine.builder()
                .batchNo(batchNo)
                .changeQty(new BigDecimal(changeQty))
                .productionDate(productionDate)
                .expiryDate(expiryDate)
                .supplierId(supplierId)
                .unitCost(unitCost == null ? null : new BigDecimal(unitCost))
                .build();
    }

    private InventoryMoveResult moveResult(String batchNo, BigDecimal changeQty, String unitCost,
                                           LocalDate productionDate, LocalDate expiryDate, Long supplierId) {
        return moveResult(moveLine(batchNo, changeQty.toPlainString(), unitCost,
                productionDate, expiryDate, supplierId));
    }

    private InventoryMoveResult moveResult(InventoryMoveLine... lines) {
        return InventoryMoveResult.builder()
                .afterQty(BigDecimal.ZERO)
                .unitCost(BigDecimal.ZERO)
                .costAmount(BigDecimal.ZERO)
                .lines(List.of(lines))
                .build();
    }

    private WmsTransferAuditVO passAudit() {
        WmsTransferAuditVO auditVO = new WmsTransferAuditVO();
        auditVO.setPass(true);
        return auditVO;
    }

    private WmsTransferOrder pendingOrder() {
        WmsTransferOrder order = new WmsTransferOrder();
        order.setId(ORDER_ID);
        order.setTransferNo(TRANSFER_NO);
        order.setTransferType(StatusEnum.WmsTransferType.TRANSFER.getValue());
        order.setSourceType(WmsSourceType.MANUAL);
        order.setFromStoreId(FROM_STORE_ID);
        order.setFromWarehouseId(FROM_WAREHOUSE_ID);
        order.setToStoreId(TO_STORE_ID);
        order.setToWarehouseId(TO_WAREHOUSE_ID);
        order.setTotalItems(2);
        order.setTotalQty(new BigDecimal("5"));
        order.setTotalAmount(new BigDecimal("13.00"));
        order.setStatus(StatusEnum.WmsTransferStatus.PENDING_AUDIT.getValue());
        return order;
    }

    private WmsTransferOrder pendingReceiptOrder() {
        WmsTransferOrder order = pendingOrder();
        order.setStatus(StatusEnum.WmsTransferStatus.PENDING_RECEIPT.getValue());
        order.setInboundId(601L);
        order.setInboundNo("IN-1");
        order.setOutboundId(501L);
        order.setOutboundNo("OB-1");
        order.setRemark("门店间调货");
        return order;
    }

    private WmsTransferItem item(Long productId, String transferQty, String unitPrice) {
        WmsTransferItem item = new WmsTransferItem();
        item.setTransferId(ORDER_ID);
        item.setProductId(productId);
        item.setProductCode("P" + productId);
        item.setProductName("商品" + productId);
        item.setUnit("KG");
        item.setTransferQty(new BigDecimal(transferQty));
        item.setUnitPrice(new BigDecimal(unitPrice));
        item.setAmount(new BigDecimal(transferQty).multiply(new BigDecimal(unitPrice)));
        return item;
    }

    private WmsTransferSaveVO saveVO(String transferQty) {
        WmsTransferSaveVO saveVO = new WmsTransferSaveVO();
        // 门店端入参里的调出门店应被登录态覆盖
        saveVO.setFromStoreId(99L);
        saveVO.setToStoreId(TO_STORE_ID);
        saveVO.setTransferType(StatusEnum.WmsTransferType.TRANSFER.getValue());
        WmsTransferSaveVO.Item item = new WmsTransferSaveVO.Item();
        item.setProductId(21L);
        item.setTransferQty(new BigDecimal(transferQty));
        saveVO.setItems(List.of(item));
        return saveVO;
    }

    private Store enabledStore(Long id, String name) {
        Store store = new Store();
        store.setId(id);
        store.setStoreName(name);
        store.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
        return store;
    }

    private Product product(Long id) {
        Product product = new Product();
        product.setId(id);
        product.setProductCode("P" + id);
        product.setProductName("商品" + id);
        product.setUnit("KG");
        product.setReferencePrice(new BigDecimal("3.00"));
        return product;
    }

    private WmsWarehouse warehouse(Long id) {
        WmsWarehouse warehouse = new WmsWarehouse();
        warehouse.setId(id);
        return warehouse;
    }

    private WmsInventory inventory(Long productId, String quantity, String lockedQty) {
        WmsInventory inventory = new WmsInventory();
        inventory.setWarehouseId(FROM_WAREHOUSE_ID);
        inventory.setProductId(productId);
        inventory.setQuantity(new BigDecimal(quantity));
        inventory.setLockedQty(new BigDecimal(lockedQty));
        return inventory;
    }
}
