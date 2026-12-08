package com.supplychain.module.store.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderFulfillmentMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.store.mapper.ReceivingRecordMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 门店端采购单详情的可见范围：还没生效或已终止的单据不能只靠列表 SQL 拦住
 *
 * @author supply-chain
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
class StorePurchaseOrderServiceImplTest {

    private static final long ORDER_ID = 900L;
    private static final long STORE_ID = 5L;

    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;
    @Mock
    private PurchaseOrderItemMapper purchaseOrderItemMapper;
    @Mock
    private PurchaseOrderFulfillmentMapper purchaseOrderFulfillmentMapper;
    @Mock
    private ReceivingRecordMapper receivingRecordMapper;

    private StorePurchaseOrderServiceImpl service;

    /**
     * 脱离 MyBatis-Plus 容器时 lambda 列缓存不会装填，
     * Wrapper 解析列名会直接抛「can not find lambda cache」
     */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, PurchaseOrderItem.class));
    }

    @BeforeEach
    void setUp() {
        service = new StorePurchaseOrderServiceImpl(purchaseOrderMapper, purchaseOrderItemMapper,
                purchaseOrderFulfillmentMapper, receivingRecordMapper);
    }

    @Test
    void detailHidesOrdersThatAreNotYetActiveOrAlreadyTerminated() {
        for (String status : StatusEnum.PurchaseOrderStatus.INACTIVE_VALUES) {
            PurchaseOrder order = new PurchaseOrder();
            order.setId(ORDER_ID);
            order.setStatus(status);
            when(purchaseOrderMapper.selectById(ORDER_ID)).thenReturn(order);

            BusinessException exception = assertThrows(BusinessException.class,
                    () -> service.getOrderDetail(ORDER_ID, STORE_ID));

            // 拿到单号就能看到总部还没批的采购内容，等于把审核挡在了形式上
            assertEquals("ORDER_NOT_FOUND", exception.getErrorCode());
        }
        verifyNoInteractions(purchaseOrderItemMapper, purchaseOrderFulfillmentMapper,
                receivingRecordMapper);
    }

    @Test
    void detailRequiresAStandardItemOfThisStore() {
        PurchaseOrder order = new PurchaseOrder();
        order.setId(ORDER_ID);
        order.setStatus(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue());
        when(purchaseOrderMapper.selectById(ORDER_ID)).thenReturn(order);
        when(purchaseOrderItemMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.getOrderDetail(ORDER_ID, STORE_ID));

        assertEquals("NO_PERMISSION", exception.getErrorCode());
        ArgumentCaptor<LambdaQueryWrapper<PurchaseOrderItem>> captor = itemQueryWrapper();
        verify(purchaseOrderItemMapper).selectList(captor.capture());
        assertTrue(captor.getValue().getSqlSegment().contains("store_id ="));
        verifyNoInteractions(purchaseOrderFulfillmentMapper, receivingRecordMapper);
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<LambdaQueryWrapper<PurchaseOrderItem>> itemQueryWrapper() {
        return ArgumentCaptor.forClass(LambdaQueryWrapper.class);
    }
}
