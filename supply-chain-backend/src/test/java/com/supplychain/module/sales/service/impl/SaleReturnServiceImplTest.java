package com.supplychain.module.sales.service.impl;

import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.sales.dto.SaleItemReturnedDTO;
import com.supplychain.module.sales.entity.SaleOrder;
import com.supplychain.module.sales.entity.SaleOrderItem;
import com.supplychain.module.sales.entity.SaleReturnItem;
import com.supplychain.module.sales.entity.SaleReturnOrder;
import com.supplychain.module.sales.mapper.SaleOrderItemMapper;
import com.supplychain.module.sales.mapper.SaleOrderMapper;
import com.supplychain.module.sales.mapper.SaleReturnItemMapper;
import com.supplychain.module.sales.mapper.SaleReturnOrderMapper;
import com.supplychain.module.sales.support.SaleConstants;
import com.supplychain.module.sales.support.SalesSupport;
import com.supplychain.module.sales.vo.SaleReturnSaveVO;
import com.supplychain.module.wms.support.StoreWarehouseSupport;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 销售退货单元测试：累计退量不得超过原销量；整行退完时退款与成本用
 * 「原行金额 − 已退金额」收口，避免按单价乘数量产生的分位尾差。
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@ExtendWith(MockitoExtension.class)
class SaleReturnServiceImplTest {

    private static final Long STORE_ID = 5L;
    private static final Long WAREHOUSE_ID = 10L;
    private static final Long SALE_ORDER_ID = 900L;
    private static final Long SALE_ITEM_ID = 501L;
    private static final Long RETURN_ORDER_ID = 901L;
    private static final Long OPERATOR_ID = 7L;

    @Mock
    private SaleReturnOrderMapper saleReturnOrderMapper;
    @Mock
    private SaleReturnItemMapper saleReturnItemMapper;
    @Mock
    private SaleOrderMapper saleOrderMapper;
    @Mock
    private SaleOrderItemMapper saleOrderItemMapper;
    @Mock
    private StoreWarehouseSupport storeWarehouseSupport;
    @Mock
    private WmsStoreNameSupport storeNameSupport;
    @Mock
    private SalesSupport salesSupport;

    @Test
    void fullReturnShouldCloseRefundAndCostByRemainder() {
        SaleReturnServiceImpl service = newService();
        SaleOrder saleOrder = saleOrder();
        when(saleOrderMapper.selectByIdForUpdate(SALE_ORDER_ID)).thenReturn(saleOrder);
        when(saleOrderItemMapper.selectBatchIds(anyList())).thenReturn(List.of(originItem()));
        when(saleReturnItemMapper.selectReturnedQty(anyList())).thenReturn(List.of(returned()));
        when(saleReturnOrderMapper.insert(any(SaleReturnOrder.class))).thenAnswer(invocation -> {
            ((SaleReturnOrder) invocation.getArgument(0)).setId(RETURN_ORDER_ID);
            return 1;
        });
        when(saleReturnItemMapper.insert(any(SaleReturnItem.class))).thenReturn(1);

        Long id;
        try (MockedStatic<LoginUserUtil> login = operatorSession()) {
            id = service.create(returnVO("2"), null);
        }

        assertEquals(RETURN_ORDER_ID, id);
        ArgumentCaptor<SaleReturnOrder> orderCaptor = ArgumentCaptor.forClass(SaleReturnOrder.class);
        verify(saleReturnOrderMapper).insert(orderCaptor.capture());
        SaleReturnOrder order = orderCaptor.getValue();
        assertEquals(new BigDecimal("2.00"), order.getTotalQty());
        // 原行实收 10.00，已退 3.33，余数收口后本次退 6.67；成本 6.00 − 2.00 = 4.00
        assertEquals(new BigDecimal("6.67"), order.getRefundAmount());
        assertEquals(new BigDecimal("4.00"), order.getTotalCostAmount());

        ArgumentCaptor<SaleReturnItem> itemCaptor = ArgumentCaptor.forClass(SaleReturnItem.class);
        verify(saleReturnItemMapper).insert(itemCaptor.capture());
        SaleReturnItem item = itemCaptor.getValue();
        assertEquals(new BigDecimal("3.3333"), item.getRefundPrice());
        assertEquals(new BigDecimal("6.67"), item.getRefundAmount());
        assertEquals(new BigDecimal("4.00"), item.getCostAmount());

        verify(salesSupport).moveSaleReturn(eq(WAREHOUSE_ID), any(), any(), eq(OPERATOR_ID), eq("店员"));
    }

    @Test
    void returnShouldRejectQuantityBeyondRemaining() {
        SaleReturnServiceImpl service = newService();
        when(saleOrderMapper.selectByIdForUpdate(SALE_ORDER_ID)).thenReturn(saleOrder());
        when(saleOrderItemMapper.selectBatchIds(anyList())).thenReturn(List.of(originItem()));
        when(saleReturnItemMapper.selectReturnedQty(anyList())).thenReturn(List.of(returned()));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.create(returnVO("3"), null));

        assertEquals("RETURN_QUOTA_EXCEEDED", exception.getErrorCode());
        verifyNoInteractions(salesSupport);
        verify(saleReturnOrderMapper, never()).insert(any(SaleReturnOrder.class));
    }

    @Test
    void returnShouldRejectOtherStore() {
        SaleReturnServiceImpl service = newService();
        when(saleOrderMapper.selectByIdForUpdate(SALE_ORDER_ID)).thenReturn(saleOrder());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.create(returnVO("1"), 6L));

        assertEquals("FORBIDDEN", exception.getErrorCode());
        verifyNoInteractions(salesSupport);
    }

    private SaleReturnServiceImpl newService() {
        return new SaleReturnServiceImpl(saleReturnOrderMapper, saleReturnItemMapper, saleOrderMapper,
                saleOrderItemMapper, storeWarehouseSupport, storeNameSupport, salesSupport);
    }

    private MockedStatic<LoginUserUtil> operatorSession() {
        MockedStatic<LoginUserUtil> mock = mockStatic(LoginUserUtil.class);
        mock.when(LoginUserUtil::getOperatorId).thenReturn(OPERATOR_ID);
        mock.when(LoginUserUtil::getOperatorName).thenReturn("店员");
        return mock;
    }

    private SaleOrder saleOrder() {
        SaleOrder order = new SaleOrder();
        order.setId(SALE_ORDER_ID);
        order.setSaleNo("SO-1");
        order.setStoreId(STORE_ID);
        order.setWarehouseId(WAREHOUSE_ID);
        order.setStatus(SaleConstants.STATUS_EFFECTIVE);
        return order;
    }

    private SaleOrderItem originItem() {
        SaleOrderItem item = new SaleOrderItem();
        item.setId(SALE_ITEM_ID);
        item.setOrderId(SALE_ORDER_ID);
        item.setProductId(21L);
        item.setProductName("商品21");
        item.setQty(new BigDecimal("3"));
        item.setNetAmount(new BigDecimal("10.00"));
        item.setCostUnit(new BigDecimal("2.0000"));
        item.setCostAmount(new BigDecimal("6.00"));
        return item;
    }

    private SaleItemReturnedDTO returned() {
        SaleItemReturnedDTO dto = new SaleItemReturnedDTO();
        dto.setSaleItemId(SALE_ITEM_ID);
        dto.setQty(new BigDecimal("1"));
        dto.setRefundAmount(new BigDecimal("3.33"));
        dto.setCostAmount(new BigDecimal("2.00"));
        return dto;
    }

    private SaleReturnSaveVO returnVO(String qty) {
        SaleReturnSaveVO.Item item = new SaleReturnSaveVO.Item();
        item.setSaleItemId(SALE_ITEM_ID);
        item.setQty(new BigDecimal(qty));
        SaleReturnSaveVO vo = new SaleReturnSaveVO();
        vo.setSaleOrderId(SALE_ORDER_ID);
        vo.setReturnTime(LocalDateTime.now());
        vo.setReason("顾客退货");
        vo.setItems(List.of(item));
        return vo;
    }
}
