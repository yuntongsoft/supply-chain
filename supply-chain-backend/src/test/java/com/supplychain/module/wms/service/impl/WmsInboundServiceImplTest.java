package com.supplychain.module.wms.service.impl;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.entity.WmsInboundItem;
import com.supplychain.module.wms.entity.WmsInboundOrder;
import com.supplychain.module.wms.mapper.WmsInboundItemMapper;
import com.supplychain.module.wms.mapper.WmsInboundOrderMapper;
import com.supplychain.module.wms.support.InventoryMovementSupport;
import com.supplychain.module.wms.support.WmsInboundSupport;
import com.supplychain.module.wms.support.WmsSourceType;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 入库单作废单元测试：按合格入库数量写类型 13 反向流水，待收货与调拨凭证不在单据级作废。
 * 用真实的 WmsInboundSupport 走冲销规则，只 mock 库存变动入口。
 *
 * @author supply-chain
 * @since 2026-11-27
 */
@ExtendWith(MockitoExtension.class)
class WmsInboundServiceImplTest {

    private static final Long ORDER_ID = 800L;
    private static final Long WAREHOUSE_ID = 10L;
    private static final Long STORE_ID = 5L;
    private static final String INBOUND_NO = "IN-1";

    @Mock
    private WmsInboundOrderMapper inboundOrderMapper;
    @Mock
    private WmsInboundItemMapper inboundItemMapper;
    @Mock
    private WmsStoreNameSupport storeNameSupport;
    @Mock
    private InventoryMovementSupport inventoryMovementSupport;
    @Mock
    private LedgerSupport ledgerSupport;

    /**
     * 脱离 MyBatis-Plus 容器时 lambda 列缓存不会装填，
     * LambdaUpdateWrapper.set 解析列名会直接抛「can not find lambda cache」
     */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, WmsInboundOrder.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, WmsInboundItem.class));
    }

    @Test
    void cancelReceivedShouldReverseQualifiedQtyWithType13() {
        WmsInboundServiceImpl service = newService();
        WmsInboundOrder order = receivedOrder();
        // 故意乱序传入，冲销必须按商品 ID 升序加锁
        List<WmsInboundItem> items = List.of(item(22L, "2.00"), item(21L, "3.00"));
        when(inboundOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(inboundItemMapper.selectList(any())).thenReturn(items);
        when(inboundOrderMapper.update(any(), any())).thenReturn(1);

        withLogin(() -> service.cancel(ORDER_ID));

        ArgumentCaptor<WmsInventoryMoveDTO> moveCaptor = ArgumentCaptor.forClass(WmsInventoryMoveDTO.class);
        verify(inventoryMovementSupport, times(2)).move(moveCaptor.capture());
        List<WmsInventoryMoveDTO> moves = moveCaptor.getAllValues();
        assertMove(moves.get(0), 21L, "-3");
        assertMove(moves.get(1), 22L, "-2");
        for (WmsInventoryMoveDTO move : moves) {
            assertEquals(WmsInboundSupport.LOG_SOURCE_TYPE_INBOUND, move.getSourceType());
            assertEquals(ORDER_ID, move.getSourceId());
            assertEquals(INBOUND_NO, move.getSourceNo());
            assertEquals(7L, move.getOperatorId());
            assertEquals("总部管理员", move.getOperatorName());
            assertEquals("入库作废回滚", move.getRemark());
        }
        // 收货生成的入库单作废必须同步冲回收货应付，否则台账里的应付仍含着已退回的货
        verify(ledgerSupport).reverseByKey(StatusEnum.LedgerEntryType.PURCHASE_RECEIVING.getValue(),
                LedgerSupport.SRC_RECEIVING_ITEM, 921L, 7L, "总部管理员", "入库单作废，冲回收货应付");
        verify(ledgerSupport).reverseByKey(StatusEnum.LedgerEntryType.PURCHASE_RECEIVING.getValue(),
                LedgerSupport.SRC_RECEIVING_ITEM, 922L, 7L, "总部管理员", "入库单作废，冲回收货应付");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<WmsInboundOrder>> updateCaptor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(inboundOrderMapper).update(isNull(), updateCaptor.capture());
        assertTrue(updateCaptor.getValue().getSqlSet().contains("status="));
        assertTrue(updateCaptor.getValue().getParamNameValuePairs()
                .containsValue(StatusEnum.WmsInboundStatus.CANCELLED.getValue()));
    }

    @Test
    void cancelShouldRejectPendingReceiptInbound() {
        WmsInboundServiceImpl service = newService();
        WmsInboundOrder order = receivedOrder();
        order.setStatus(StatusEnum.WmsInboundStatus.PENDING_RECEIPT.getValue());
        when(inboundOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);

        BusinessException exception = assertThrows(BusinessException.class, () -> service.cancel(ORDER_ID));
        assertEquals("INVALID_STATUS", exception.getErrorCode());
        verifyNoInteractions(inventoryMovementSupport);
        verify(inboundOrderMapper, never()).update(any(), any());
    }

    @Test
    void cancelShouldRejectTransferInbound() {
        WmsInboundServiceImpl service = newService();
        WmsInboundOrder order = receivedOrder();
        order.setInboundType(StatusEnum.WmsInboundType.TRANSFER.getValue());
        order.setSourceType(WmsSourceType.TRANSFER);
        when(inboundOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);

        BusinessException exception = assertThrows(BusinessException.class, () -> service.cancel(ORDER_ID));
        assertEquals("INBOUND_TRANSFER_LOCKED", exception.getErrorCode());
        verifyNoInteractions(inventoryMovementSupport);
        verify(inboundOrderMapper, never()).update(any(), any());
    }

    /**
     * 盘盈、期初回补这类入库单没有收货明细，作废只回滚库存，台账本来就没有它的行
     */
    @Test
    void cancelShouldSkipLedgerWhenInboundHasNoReceivingItem() {
        WmsInboundServiceImpl service = newService();
        WmsInboundOrder order = receivedOrder();
        order.setSourceType("stocktake");
        WmsInboundItem item = item(21L, "3.00");
        item.setReceivingItemId(null);
        when(inboundOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(inboundItemMapper.selectList(any())).thenReturn(List.of(item));
        when(inboundOrderMapper.update(any(), any())).thenReturn(1);

        withLogin(() -> service.cancel(ORDER_ID));

        verify(inventoryMovementSupport).move(any());
        verifyNoInteractions(ledgerSupport);
    }

    @Test
    void cancelShouldRejectAlreadyCancelledInbound() {
        WmsInboundServiceImpl service = newService();
        WmsInboundOrder order = receivedOrder();
        order.setStatus(StatusEnum.WmsInboundStatus.CANCELLED.getValue());
        when(inboundOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);

        BusinessException exception = assertThrows(BusinessException.class, () -> service.cancel(ORDER_ID));
        assertEquals("INVALID_STATUS", exception.getErrorCode());
        verifyNoInteractions(inventoryMovementSupport);
    }

    private WmsInboundServiceImpl newService() {
        return new WmsInboundServiceImpl(inboundOrderMapper, inboundItemMapper,
                new WmsInboundSupport(inventoryMovementSupport, ledgerSupport), storeNameSupport);
    }

    private WmsInboundOrder receivedOrder() {
        WmsInboundOrder order = new WmsInboundOrder();
        order.setId(ORDER_ID);
        order.setInboundNo(INBOUND_NO);
        order.setWarehouseId(WAREHOUSE_ID);
        order.setStoreId(STORE_ID);
        order.setInboundType(StatusEnum.WmsInboundType.PURCHASE.getValue());
        order.setSourceType("receiving_record");
        order.setStatus(StatusEnum.WmsInboundStatus.RECEIVED.getValue());
        return order;
    }

    private WmsInboundItem item(Long productId, String qualifiedQty) {
        WmsInboundItem item = new WmsInboundItem();
        item.setInboundId(ORDER_ID);
        item.setProductId(productId);
        item.setProductCode("P" + productId);
        item.setProductName("商品" + productId);
        item.setSpecification("规格");
        item.setUnit("斤");
        item.setBatchNo("B" + productId);
        item.setQualifiedQty(new BigDecimal(qualifiedQty));
        item.setReceivingItemId(productId + 900);
        return item;
    }

    private void assertMove(WmsInventoryMoveDTO move, Long productId, String changeQty) {
        assertEquals(productId, move.getProductId());
        assertEquals(WAREHOUSE_ID, move.getWarehouseId());
        assertEquals(STORE_ID, move.getStoreId());
        assertEquals(StatusEnum.WmsChangeType.INBOUND_CANCEL_OUT.getValue(), move.getChangeType());
        assertEquals(0, new BigDecimal(changeQty).compareTo(move.getChangeQty()));
        // 作废只冲回原入库批次，不能按先到期先出扣别的批
        assertEquals("B" + productId, move.getBatchNo());
        assertEquals(Boolean.TRUE, move.getForceBatch());
    }

    private void withLogin(Runnable action) {
        try (MockedStatic<StpUtil> ignored = installLogin()) {
            action.run();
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
}
