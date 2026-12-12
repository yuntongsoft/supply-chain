package com.supplychain.module.purchase.support;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.ai.AiAdoptionSupport;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.finance.dto.LedgerMoveDTO;
import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderAbnormalMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderFulfillmentMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.service.impl.PurchaseOrderAbnormalServiceImpl;
import com.supplychain.module.purchase.vo.AdminAbnormalHandleVO;
import com.supplychain.module.purchase.vo.SupplierAbnormalResponseVO;
import com.supplychain.module.store.entity.ReceivingItem;
import com.supplychain.module.store.entity.ReceivingRecord;
import com.supplychain.module.store.mapper.ReceivingItemMapper;
import com.supplychain.module.store.mapper.ReceivingRecordMapper;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.supplier.mapper.SupplierAccountMapper;
import com.supplychain.module.supplier.service.SupplierManagementService;
import com.supplychain.module.supplier.service.impl.SupplierFulfillmentServiceImpl;
import com.supplychain.module.supplier.vo.SupplierPickingVO;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.system.service.SysNotificationService;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 履约异常链：异常挂起后回到异常前阶段、兄弟异常参与收口、
 * 升级工单可响应，以及退款终态与多门店继续履约。
 */
@ExtendWith(MockitoExtension.class)
class AbnormalChainReproTest {

    @Mock
    private PurchaseOrderAbnormalMapper abnormalMapper;
    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;
    @Mock
    private PurchaseOrderItemMapper purchaseOrderItemMapper;
    @Mock
    private ReceivingRecordMapper receivingRecordMapper;
    @Mock
    private ReceivingItemMapper receivingItemMapper;
    @Mock
    private SupplierManagementService supplierManagementService;
    @Mock
    private AiAdoptionSupport aiAdoptionSupport;
    @Mock
    private SysNotificationService sysNotificationService;
    @Mock
    private PurchaseOrderFulfillmentMapper fulfillmentMapper;
    @Mock
    private SupplierAccountMapper supplierAccountMapper;
    @Mock
    private QuoteMapper quoteMapper;
    @Mock
    private LedgerSupport ledgerSupport;
    @Mock
    private PurchaseOrderCompletionSupport purchaseOrderCompletionSupport;

    /**
     * 脱离 MyBatis-Plus 容器时 lambda 列缓存不会装填，
     * LambdaUpdateWrapper.set 解析列名会直接抛「can not find lambda cache」
     */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, PurchaseOrder.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, PurchaseOrderAbnormal.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, PurchaseOrderItem.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, ReceivingRecord.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, ReceivingItem.class));
    }

    /**
     * 配货阶段异常以线上沟通结案后，订单回到配货中而不是部分收货，
     * 供应商配货入口重新可用，只差提交明细这一步。
     */
    @Test
    void resolvingPreReceiptAbnormalRestoresFulfillmentStage() {
        PurchaseOrder order = order(900L, StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue());
        order.setPreAbnormalStatus(StatusEnum.PurchaseOrderStatus.PICKING.getValue());
        PurchaseOrderAbnormal abnormal = abnormal(50L, 900L, 1L,
                StatusEnum.AbnormalStatus.PENDING.getCode());
        ReceivingRecord placeholder = placeholder(70L, 900L, 1L);
        PurchaseOrderItem item1 = item(1L, 900L, 1L, "10");
        PurchaseOrderItem item2 = item(2L, 900L, 1L, "5");

        when(abnormalMapper.selectOne(any())).thenReturn(abnormal);
        // 解除当前异常后没有其他未解除异常
        when(abnormalMapper.selectList(any())).thenReturn(List.of());
        when(abnormalMapper.selectCount(any())).thenReturn(0L);
        when(purchaseOrderMapper.selectByIdForUpdate(900L)).thenReturn(order);
        when(purchaseOrderMapper.selectById(900L)).thenReturn(order);
        when(receivingRecordMapper.selectList(any())).thenReturn(List.of(placeholder));
        when(receivingItemMapper.selectList(any())).thenReturn(List.of());
        when(purchaseOrderItemMapper.selectList(any())).thenReturn(List.of(item1, item2));

        AbnormalHandleSupport support = newHandleSupport();
        AdminAbnormalHandleVO vo = new AdminAbnormalHandleVO();
        vo.setHandleMethod(StatusEnum.AbnormalHandleMethod.ONLINE_COMMUNICATION.ordinal());

        support.adminHandleAbnormal(50L, vo);

        verify(receivingRecordMapper).deleteById(70L);
        ArgumentCaptor<PurchaseOrder> orderCaptor = ArgumentCaptor.forClass(PurchaseOrder.class);
        verify(purchaseOrderMapper).updateById(orderCaptor.capture());
        assertEquals(StatusEnum.PurchaseOrderStatus.PICKING.getValue(), orderCaptor.getValue().getStatus());
        verify(purchaseOrderMapper).update(isNull(), any());
        assertEquals(StatusEnum.AbnormalStatus.RESOLVED.getCode(), abnormal.getAbnormalStatus());

        // 回到配货中后供应商可继续配货，只差提交配货明细
        order.setStatus(StatusEnum.PurchaseOrderStatus.PICKING.getValue());
        SupplierAccount account = new SupplierAccount();
        account.setSupplierId(30L);
        SaSession session = mock(SaSession.class);
        when(session.get("account")).thenReturn(account);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::getTokenSession).thenReturn(session);
            SupplierFulfillmentServiceImpl fulfillmentService = new SupplierFulfillmentServiceImpl(
                    purchaseOrderMapper, purchaseOrderItemMapper, fulfillmentMapper,
                    supplierAccountMapper, quoteMapper, sysNotificationService, purchaseOrderCompletionSupport);

            BusinessException exception = assertThrows(BusinessException.class,
                    () -> fulfillmentService.picking(900L, new SupplierPickingVO()));

            assertEquals("PICKING_ITEMS_REQUIRED", exception.getErrorCode(),
                    "配货入口已恢复，不再被状态守卫拦截");
        }
    }

    /**
     * 同一门店还有未处理的兄弟异常时，结案其中一条不得清掉共享占位记录，
     * 采购单继续停留在履约异常，兄弟异常仍待处置。
     */
    @Test
    void handlingOneTicketKeepsSiblingStoreHold() {
        PurchaseOrder order = order(900L, StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue());
        order.setPreAbnormalStatus(StatusEnum.PurchaseOrderStatus.PICKING.getValue());
        PurchaseOrderAbnormal handling = abnormal(50L, 900L, 1L,
                StatusEnum.AbnormalStatus.PENDING.getCode());
        PurchaseOrderAbnormal sibling = abnormal(51L, 900L, 1L,
                StatusEnum.AbnormalStatus.PENDING.getCode());

        when(abnormalMapper.selectOne(any())).thenReturn(handling);
        when(abnormalMapper.selectList(any())).thenReturn(List.of(sibling));
        when(abnormalMapper.selectCount(any())).thenReturn(1L);
        when(purchaseOrderMapper.selectByIdForUpdate(900L)).thenReturn(order);
        when(purchaseOrderMapper.selectById(900L)).thenReturn(order);

        AbnormalHandleSupport support = newHandleSupport();
        AdminAbnormalHandleVO vo = new AdminAbnormalHandleVO();
        vo.setHandleMethod(StatusEnum.AbnormalHandleMethod.ONLINE_COMMUNICATION.ordinal());

        support.adminHandleAbnormal(50L, vo);

        ArgumentCaptor<PurchaseOrder> orderCaptor = ArgumentCaptor.forClass(PurchaseOrder.class);
        verify(purchaseOrderMapper).updateById(orderCaptor.capture());
        assertEquals(StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue(), orderCaptor.getValue().getStatus());
        assertEquals(StatusEnum.AbnormalStatus.PENDING.getCode(), sibling.getAbnormalStatus(),
                "兄弟异常未处理，采购单必须保持履约异常");
        verify(receivingRecordMapper, never()).selectList(any());
        verify(receivingItemMapper, never()).delete(any());
    }

    /**
     * 升级工单只是超时提醒，供应商仍可响应，响应后转为处理中并通知门店。
     */
    @Test
    void escalatedAbnormalCanBeResponded() {
        PurchaseOrderAbnormal abnormal = abnormal(50L, 900L, 1L,
                StatusEnum.AbnormalStatus.ESCALATED.getCode());
        PurchaseOrder order = order(900L, StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue());

        when(abnormalMapper.selectById(50L)).thenReturn(abnormal);
        when(purchaseOrderMapper.selectById(900L)).thenReturn(order);

        SupplierAccount account = new SupplierAccount();
        account.setSupplierId(30L);
        SaSession session = mock(SaSession.class);
        when(session.get("account")).thenReturn(account);

        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::getTokenSession).thenReturn(session);

            PurchaseOrderAbnormalServiceImpl service = new PurchaseOrderAbnormalServiceImpl(
                    abnormalMapper, purchaseOrderMapper, sysNotificationService, null, null, null, null, null,
                    aiAdoptionSupport);
            SupplierAbnormalResponseVO vo = new SupplierAbnormalResponseVO();
            vo.setResponse("已安排补发");

            service.supplierRespond(50L, vo);
        }

        assertEquals(StatusEnum.AbnormalStatus.PROCESSING.getCode(), abnormal.getAbnormalStatus());
        assertEquals("已安排补发", abnormal.getSupplierResponse());
        verify(abnormalMapper).updateById(abnormal);
        verify(sysNotificationService).notifyAbnormalResponded(1L, "PO-REPRO");
    }

    /**
     * 管理员会话把 SysUser 存在 user 键下、account 为空，代响应仍应按来源放行，
     * 否则后台「响应异常」按钮永远返回无权限。
     */
    @Test
    void adminProxyCanRespondEscalatedAbnormal() {
        PurchaseOrderAbnormal abnormal = abnormal(50L, 900L, 1L,
                StatusEnum.AbnormalStatus.ESCALATED.getCode());
        PurchaseOrder order = order(900L, StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue());

        when(abnormalMapper.selectById(50L)).thenReturn(abnormal);
        when(purchaseOrderMapper.selectById(900L)).thenReturn(order);

        SaSession session = mock(SaSession.class);
        // 管理员账号在 user 键、account 为空，来源由 source 标识
        lenient().when(session.get("source")).thenReturn("admin");
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::getTokenSession).thenReturn(session);

            PurchaseOrderAbnormalServiceImpl service = new PurchaseOrderAbnormalServiceImpl(
                    abnormalMapper, purchaseOrderMapper, sysNotificationService, null, null, null, null, null,
                    aiAdoptionSupport);
            SupplierAbnormalResponseVO vo = new SupplierAbnormalResponseVO();
            vo.setResponse("管理员代响应");

            service.supplierRespond(50L, vo);
        }

        assertEquals(StatusEnum.AbnormalStatus.PROCESSING.getCode(), abnormal.getAbnormalStatus());
        assertEquals("管理员代响应", abnormal.getSupplierResponse());
        verify(sysNotificationService).notifyAbnormalResponded(1L, "PO-REPRO");
    }

    /**
     * 单门店订单的门店级全额退款没有剩余门店，直接进入履约异常终态，
     * 退款说明带上门店号与订单总金额，不触发收货收口。
     */
    @Test
    void storeLevelFullRefundIsTerminalForSingleStoreOrder() {
        PurchaseOrder order = order(900L, StatusEnum.PurchaseOrderStatus.STORE_PENDING_RECEIVE.getValue());
        PurchaseOrderAbnormal abnormal = abnormal(50L, 900L, 1L,
                StatusEnum.AbnormalStatus.PENDING.getCode());

        when(abnormalMapper.selectOne(any())).thenReturn(abnormal);
        when(purchaseOrderMapper.selectByIdForUpdate(900L)).thenReturn(order);
        when(purchaseOrderItemMapper.selectCount(any())).thenReturn(0L);

        AbnormalHandleSupport support = newHandleSupport();
        AdminAbnormalHandleVO vo = new AdminAbnormalHandleVO();
        vo.setHandleMethod(StatusEnum.AbnormalHandleMethod.FULL_REFUND.ordinal());
        vo.setRefundAmount(new BigDecimal("100.00"));

        withAdminLogin(() -> support.adminHandleAbnormal(50L, vo));

        ArgumentCaptor<PurchaseOrder> orderCaptor = ArgumentCaptor.forClass(PurchaseOrder.class);
        verify(purchaseOrderMapper).updateById(orderCaptor.capture());
        PurchaseOrder terminalWrite = orderCaptor.getValue();
        assertEquals(StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue(), terminalWrite.getStatus());
        assertTrue(terminalWrite.getRemark().contains("门店1"));
        assertTrue(terminalWrite.getRemark().contains("100.00"));
        verify(purchaseOrderMapper).update(isNull(), any());
        assertEquals(StatusEnum.AbnormalStatus.RESOLVED.getCode(), abnormal.getAbnormalStatus());
        // 退款必须落到往来台账的折让分录上，否则破损已经排除在应付之外，赔的钱又在账面上消失
        ArgumentCaptor<LedgerMoveDTO> ledgerCaptor = ArgumentCaptor.forClass(LedgerMoveDTO.class);
        verify(ledgerSupport).record(ledgerCaptor.capture());
        LedgerMoveDTO allowance = ledgerCaptor.getValue();
        assertEquals(StatusEnum.LedgerEntryType.ALLOWANCE.getValue(), allowance.getEntryType());
        assertEquals(0, new BigDecimal("-100.00").compareTo(allowance.getAmount()));
        assertEquals(30L, allowance.getPartyId().longValue());
        assertEquals(LedgerSupport.SRC_ABNORMAL, allowance.getSourceType());
        assertEquals(50L, allowance.getSourceId().longValue());
        assertEquals(900L, allowance.getOrderId().longValue());
        // 终态退款不回算收货状态，占位记录保留
        verify(receivingRecordMapper, never()).selectList(any());
        verify(receivingRecordMapper, never()).deleteById(any(Long.class));
    }

    /**
     * 多门店订单只退其中一家时，解除该门店占位并回到异常前阶段，剩余门店继续履约。
     */
    @Test
    void multiStoreStoreLevelRefundReleasesHoldAndRestoresStage() {
        PurchaseOrder order = order(900L, StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue());
        order.setPreAbnormalStatus(StatusEnum.PurchaseOrderStatus.PICKING.getValue());
        PurchaseOrderAbnormal abnormal = abnormal(50L, 900L, 1L,
                StatusEnum.AbnormalStatus.PENDING.getCode());
        ReceivingRecord placeholder = placeholder(70L, 900L, 1L);

        when(abnormalMapper.selectOne(any())).thenReturn(abnormal);
        when(abnormalMapper.selectList(any())).thenReturn(List.of());
        when(abnormalMapper.selectCount(any())).thenReturn(0L);
        when(purchaseOrderMapper.selectByIdForUpdate(900L)).thenReturn(order);
        when(purchaseOrderMapper.selectById(900L)).thenReturn(order);
        when(purchaseOrderItemMapper.selectCount(any())).thenReturn(1L);
        when(receivingRecordMapper.selectOne(any())).thenReturn(placeholder);

        AbnormalHandleSupport support = newHandleSupport();
        AdminAbnormalHandleVO vo = new AdminAbnormalHandleVO();
        vo.setHandleMethod(StatusEnum.AbnormalHandleMethod.FULL_REFUND.ordinal());
        vo.setRefundAmount(new BigDecimal("100.00"));

        withAdminLogin(() -> support.adminHandleAbnormal(50L, vo));

        ArgumentCaptor<PurchaseOrder> orderCaptor = ArgumentCaptor.forClass(PurchaseOrder.class);
        verify(purchaseOrderMapper, times(2)).updateById(orderCaptor.capture());
        List<PurchaseOrder> writes = orderCaptor.getAllValues();
        assertTrue(writes.get(0).getRemark().contains("门店1"), "退款说明只写备注，不置终态");
        assertEquals(StatusEnum.PurchaseOrderStatus.PICKING.getValue(), writes.get(1).getStatus(),
                "解除退款门店占位后回到异常前阶段");
        verify(receivingItemMapper).delete(any());
        verify(receivingRecordMapper).deleteById(70L);
        assertEquals(StatusEnum.AbnormalStatus.RESOLVED.getCode(), abnormal.getAbnormalStatus());
    }

    /**
     * 整单级全额退款后订单保持履约异常终态，清理异常前阶段，不做收货收口。
     */
    @Test
    void orderLevelFullRefundStaysAbnormalWithoutSettle() {
        PurchaseOrder order = order(900L, StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue());
        order.setPreAbnormalStatus(StatusEnum.PurchaseOrderStatus.PICKING.getValue());
        PurchaseOrderAbnormal abnormal = abnormal(50L, 900L, null,
                StatusEnum.AbnormalStatus.PENDING.getCode());

        when(abnormalMapper.selectOne(any())).thenReturn(abnormal);
        when(purchaseOrderMapper.selectByIdForUpdate(900L)).thenReturn(order);

        AbnormalHandleSupport support = newHandleSupport();
        AdminAbnormalHandleVO vo = new AdminAbnormalHandleVO();
        vo.setHandleMethod(StatusEnum.AbnormalHandleMethod.FULL_REFUND.ordinal());
        vo.setRefundAmount(new BigDecimal("100.00"));

        withAdminLogin(() -> support.adminHandleAbnormal(50L, vo));

        ArgumentCaptor<PurchaseOrder> orderCaptor = ArgumentCaptor.forClass(PurchaseOrder.class);
        verify(purchaseOrderMapper).updateById(orderCaptor.capture());
        PurchaseOrder terminalWrite = orderCaptor.getValue();
        assertEquals(StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue(), terminalWrite.getStatus());
        assertTrue(terminalWrite.getRemark().contains("全额退款处理："));
        assertTrue(terminalWrite.getRemark().contains("100.00"));
        verify(purchaseOrderMapper).update(isNull(), any());
        assertEquals(StatusEnum.AbnormalStatus.RESOLVED.getCode(), abnormal.getAbnormalStatus());
        // 终态不做回算：状态推进器不会读取订单
        verify(purchaseOrderMapper, never()).selectById(any());
    }

    private AbnormalHandleSupport newHandleSupport() {
        PurchaseOrderReceivingStatusUpdater updater = new PurchaseOrderReceivingStatusUpdater(
                purchaseOrderMapper, purchaseOrderItemMapper, receivingRecordMapper, abnormalMapper);
        return new AbnormalHandleSupport(abnormalMapper, purchaseOrderMapper, purchaseOrderItemMapper,
                receivingRecordMapper, receivingItemMapper, supplierManagementService,
                sysNotificationService, updater, ledgerSupport);
    }

    private PurchaseOrder order(Long id, String status) {
        PurchaseOrder order = new PurchaseOrder();
        order.setId(id);
        order.setSupplierId(30L);
        order.setOrderNo("PO-REPRO");
        order.setTotalAmount(new BigDecimal("100.00"));
        order.setStatus(status);
        return order;
    }

    private PurchaseOrderAbnormal abnormal(Long id, Long orderId, Long storeId, String status) {
        PurchaseOrderAbnormal abnormal = new PurchaseOrderAbnormal();
        abnormal.setId(id);
        abnormal.setOrderId(orderId);
        abnormal.setStoreId(storeId);
        abnormal.setAbnormalStatus(status);
        abnormal.setAbnormalType(StatusEnum.AbnormalType.QUALITY_ISSUE.getCode());
        abnormal.setDescription("测试用异常");
        return abnormal;
    }

    private ReceivingRecord placeholder(Long id, Long orderId, Long storeId) {
        ReceivingRecord record = new ReceivingRecord();
        record.setId(id);
        record.setOrderId(orderId);
        record.setStoreId(storeId);
        record.setStatus(StatusEnum.ReceivingStatus.EXCEPTION.getValue());
        record.setAbnormalPlaceholder(1);
        return record;
    }

    private PurchaseOrderItem item(Long id, Long orderId, Long storeId, String quantity) {
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setId(id);
        item.setOrderId(orderId);
        item.setStoreId(storeId);
        item.setQuantity(new BigDecimal(quantity));
        return item;
    }

    /**
     * 结案是管理端动作，折让分录要记是谁操作的，脱离容器时要替 StpUtil 铺好登录态
     */
    private void withAdminLogin(Runnable action) {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setUsername("admin");
        user.setRealName("总部管理员");
        SaSession session = mock(SaSession.class);
        lenient().when(session.get("user")).thenReturn(user);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::isLogin).thenReturn(true);
            stpUtil.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            stpUtil.when(StpUtil::getTokenSession).thenReturn(session);
            action.run();
        }
    }
}
