package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.purchase.dto.ManualPurchaseCandidateDTO;
import com.supplychain.module.purchase.entity.DemandAggregateItem;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.DemandAggregateItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.vo.ManualPurchaseOrderVO;
import com.supplychain.module.purchase.vo.PurchaseOrderAuditVO;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.system.service.SysNotificationService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 总部直接采购建单/改单/审核/作废主链的单元测试
 *
 * @author supply-chain
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
class ManualPurchaseSupportTest {

    /** SET 片段形如 status=#{ew.paramNameValuePairs.MPGENVAL3} */
    private static final Pattern SET_ENTRY =
            Pattern.compile("(\\w+)=#\\{ew\\.paramNameValuePairs\\.(\\w+)[^}]*}");

    private static final long SUPPLIER_ID = 30L;
    private static final long ORDER_ID = 900L;
    private static final String ORDER_NO = "PO-A1B2C3D4E5F6A7B8";
    private static final String OPERATOR = "总部管理员";

    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;
    @Mock
    private PurchaseOrderItemMapper purchaseOrderItemMapper;
    @Mock
    private DemandAggregateItemMapper demandAggregateItemMapper;
    @Mock
    private StoreMapper storeMapper;
    @Mock
    private SupplierMapper supplierMapper;
    @Mock
    private SysNotificationService sysNotificationService;
    @Mock
    private PurchaseOrderCreationSupport creationSupport;
    @Mock
    private LedgerSupport ledgerSupport;
    @Mock
    private DistributedLock distributedLock;
    @Mock
    private TransactionTemplate transactionTemplate;

    private ManualPurchaseSupport support;

    /**
     * 脱离 MyBatis-Plus 容器时 lambda 列缓存不会装填，
     * Wrapper 解析列名会直接抛「can not find lambda cache」
     */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, PurchaseOrder.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, PurchaseOrderItem.class));
    }

    @BeforeEach
    void setUp() {
        support = new ManualPurchaseSupport(purchaseOrderMapper, purchaseOrderItemMapper,
                demandAggregateItemMapper, storeMapper, supplierMapper, sysNotificationService,
                creationSupport, ledgerSupport, distributedLock, transactionTemplate);
    }

    @Test
    void createOccupiesDemandAndStopsAtPendingAudit() {
        lockRunsBody();
        transactionRunsCallback();
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(approvedSupplier());
        DemandAggregateItem potatoDemand = demand(501L, 1L, "土豆", "100", "0");
        // 要货时就冻结在需求行上的门店名，建单要沿用它而不是档案现名
        potatoDemand.setStoreName("门店A（旧）");
        // 已直采过 5，剩余只有 15，本次正好买满
        DemandAggregateItem cabbageDemand = demand(502L, 2L, "白菜", "20", "5");
        when(demandAggregateItemMapper.selectBatchIds(anyCollection()))
                .thenReturn(List.of(potatoDemand, cabbageDemand));
        when(storeMapper.selectBatchIds(anyCollection())).thenReturn(List.of(
                store(1L, "门店A", "A路1号"), store(2L, "门店B", "B路2号")));
        when(demandAggregateItemMapper.occupy(any(), any())).thenReturn(1);
        doAnswer(invocation -> {
            invocation.getArgument(0, PurchaseOrder.class).setId(ORDER_ID);
            return 1;
        }).when(purchaseOrderMapper).insert(any(PurchaseOrder.class));

        // 明细故意倒序填写：锁键要按需求行排序，否则同一批需求的重复点击会拿到不同的锁
        ManualPurchaseOrderVO vo = orderVO(row(502L, "15", "3.25"), row(501L, "40", "8.5"));
        vo.setRemark("按门店本周需求下单");
        vo.setDeliveryTime(LocalDateTime.of(2026, 12, 10, 8, 0));

        try (MockedStatic<LoginUserUtil> ignored = operatorSession()) {
            assertEquals(ORDER_ID, support.create(vo).longValue());
        }

        verify(distributedLock).executeWithLock(eq("purchase_order:manual_demand:501,502"),
                anyString(), ArgumentMatchers.<java.util.function.Supplier<Long>>any());
        verify(demandAggregateItemMapper).occupy(501L, new BigDecimal("40"));
        verify(demandAggregateItemMapper).occupy(502L, new BigDecimal("15"));

        ArgumentCaptor<PurchaseOrder> orderCaptor = ArgumentCaptor.forClass(PurchaseOrder.class);
        verify(purchaseOrderMapper).insert(orderCaptor.capture());
        PurchaseOrder created = orderCaptor.getValue();
        assertEquals(StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue(), created.getStatus());
        assertTrue(created.getOrderNo().startsWith("PO"));
        assertEquals(SUPPLIER_ID, created.getSupplierId());
        assertEquals("供应商A", created.getSupplierName());
        assertEquals(0, new BigDecimal("388.75").compareTo(created.getTotalAmount()));
        assertEquals(Integer.valueOf(0), created.getDeliveryMode());
        assertEquals(Integer.valueOf(0), created.getCrossDock());
        assertEquals(8L, created.getOperatorId());
        assertEquals(OPERATOR, created.getOperatorName());
        assertEquals("按门店本周需求下单", created.getRemark());
        assertEquals(LocalDateTime.of(2026, 12, 10, 8, 0), created.getDeliveryTime());

        List<PurchaseOrderItem> items = captureInsertedItems(2);
        PurchaseOrderItem potato = itemOf(items, 501L);
        assertEquals(ORDER_ID, potato.getOrderId());
        assertEquals(1L, potato.getStoreId());
        assertEquals("门店A（旧）", potato.getStoreName());
        assertEquals("A路1号", potato.getStoreAddress());
        assertEquals(0, new BigDecimal("40").compareTo(potato.getQuantity()));
        assertEquals(0, new BigDecimal("8.5").compareTo(potato.getUnitPrice()));
        assertEquals(0, new BigDecimal("340.00").compareTo(potato.getSubtotal()));
        assertEquals(StatusEnum.PickingStatus.UNPICKED.getValue(), potato.getPickingStatus());
        assertEquals(0, BigDecimal.ZERO.compareTo(potato.getPickedQuantity()));
        assertEquals("P501", potato.getProductCode());
        assertEquals("袋", potato.getUnit());

        PurchaseOrderItem cabbage = itemOf(items, 502L);
        assertEquals("门店B", cabbage.getStoreName());
        assertEquals(0, new BigDecimal("48.75").compareTo(cabbage.getSubtotal()));

        // 待审核的单还没生效：既不建履约记录，也不能让供应商看见
        verifyNoInteractions(creationSupport, sysNotificationService);
    }

    @Test
    void createRejectsSameDemandRowFilledTwice() {
        ManualPurchaseOrderVO vo = orderVO(row(501L, "10", "8.5"), row(501L, "5", "8.5"));

        BusinessException exception = assertThrows(BusinessException.class, () -> support.create(vo));

        assertEquals("PARAM_INVALID", exception.getErrorCode());
        verifyNoInteractions(distributedLock, transactionTemplate, purchaseOrderMapper,
                demandAggregateItemMapper);
    }

    @Test
    void createRejectsQuantityAboveRemainingDemand() {
        lockRunsBody();
        transactionRunsCallback();
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(approvedSupplier());
        when(demandAggregateItemMapper.selectBatchIds(anyCollection()))
                .thenReturn(List.of(demand(502L, 2L, "白菜", "20", "5")));
        when(storeMapper.selectBatchIds(anyCollection())).thenReturn(List.of(store(2L, "门店B", "B路2号")));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.create(orderVO(row(502L, "16", "3.25"))));

        assertEquals("REMAINING_DEMAND_NOT_ENOUGH", exception.getErrorCode());
        assertTrue(exception.getMessage().contains("15"));
        verify(demandAggregateItemMapper, never()).occupy(any(), any());
        verify(purchaseOrderMapper, never()).insert(any(PurchaseOrder.class));
    }

    @Test
    void createAbortsWholeOrderWhenOccupyLosesRace() {
        lockRunsBody();
        transactionRunsCallback();
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(approvedSupplier());
        when(demandAggregateItemMapper.selectBatchIds(anyCollection())).thenReturn(List.of(
                demand(501L, 1L, "土豆", "100", "0"), demand(502L, 2L, "白菜", "20", "0")));
        when(storeMapper.selectBatchIds(anyCollection())).thenReturn(List.of(
                store(1L, "门店A", "A路1号"), store(2L, "门店B", "B路2号")));
        when(demandAggregateItemMapper.occupy(any(), any())).thenReturn(1, 0);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.create(orderVO(row(501L, "40", "8.5"), row(502L, "20", "3.25"))));

        assertEquals("REMAINING_DEMAND_NOT_ENOUGH", exception.getErrorCode());
        verify(purchaseOrderMapper, never()).insert(any(PurchaseOrder.class));
        verify(purchaseOrderItemMapper, never()).insert(any(PurchaseOrderItem.class));
    }

    @Test
    void createRejectsDemandWithoutStore() {
        lockRunsBody();
        transactionRunsCallback();
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(approvedSupplier());
        when(demandAggregateItemMapper.selectBatchIds(anyCollection()))
                .thenReturn(List.of(demand(501L, null, "土豆", "100", "0")));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.create(orderVO(row(501L, "10", "8.5"))));

        assertEquals("AGG_ITEM_STORE_MISSING", exception.getErrorCode());
        verify(demandAggregateItemMapper, never()).occupy(any(), any());
    }

    @Test
    void createRejectsMissingDemandRow() {
        lockRunsBody();
        transactionRunsCallback();
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(approvedSupplier());
        when(demandAggregateItemMapper.selectBatchIds(anyCollection())).thenReturn(List.of());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.create(orderVO(row(501L, "10", "8.5"))));

        assertEquals("AGG_ITEM_NOT_FOUND", exception.getErrorCode());
    }

    @Test
    void createRejectsSupplierThatIsNotApproved() {
        lockRunsBody();
        transactionRunsCallback();
        Supplier pending = approvedSupplier();
        pending.setAuditStatus(StatusEnum.AuditStatus.PENDING_AUDIT.getValue());
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(pending);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.create(orderVO(row(501L, "10", "8.5"))));

        assertEquals("SUPPLIER_NOT_APPROVED", exception.getErrorCode());
        verifyNoInteractions(demandAggregateItemMapper, purchaseOrderMapper);
    }

    @Test
    void createRejectsDisabledSupplier() {
        lockRunsBody();
        transactionRunsCallback();
        Supplier disabled = approvedSupplier();
        disabled.setStatus(StatusEnum.CommontStatus.DISABLED.getValue());
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(disabled);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.create(orderVO(row(501L, "10", "8.5"))));

        assertEquals("SUPPLIER_DISABLED", exception.getErrorCode());
        verifyNoInteractions(demandAggregateItemMapper, purchaseOrderMapper);
    }

    @Test
    void createRejectsDemandAlreadyInInquiry() {
        lockRunsBody();
        transactionRunsCallback();
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(approvedSupplier());
        DemandAggregateItem inquired = demand(501L, 1L, "土豆", "100", "0");
        inquired.setInquiryStatus(StatusEnum.DemandAggregateStatus.INQUIRED.getValue());
        when(demandAggregateItemMapper.selectBatchIds(anyCollection())).thenReturn(List.of(inquired));
        when(storeMapper.selectBatchIds(anyCollection())).thenReturn(List.of(store(1L, "门店A", "A路1号")));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.create(orderVO(row(501L, "10", "8.5"))));

        // 同一批需求被询价单和直采单各买一次，到货就是双份库存
        assertEquals("AGG_ITEM_INQUIRED", exception.getErrorCode());
        verify(demandAggregateItemMapper, never()).occupy(any(), any());
        verify(purchaseOrderMapper, never()).insert(any(PurchaseOrder.class));
    }

    @Test
    void updateReturnsOldOccupationBeforeReoccupyingAndReplacesItems() {
        lockRunsBody();
        transactionRunsCallback();
        when(purchaseOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(auditableOrder());
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(approvedSupplier());
        // 原单占了 501 的 40 与 502 的 15
        when(purchaseOrderItemMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(occupiedItem(501L, "40"), occupiedItem(502L, "15")));
        // 退完占用读回来的余量：501 又是 100，502 又是 20
        when(demandAggregateItemMapper.selectBatchIds(anyCollection())).thenReturn(List.of(
                demand(501L, 1L, "土豆", "100", "0"), demand(502L, 2L, "白菜", "20", "0")));
        when(storeMapper.selectBatchIds(anyCollection())).thenReturn(List.of(
                store(1L, "门店A", "A路1号"), store(2L, "门店B", "B路2号")));
        when(demandAggregateItemMapper.occupy(any(), any())).thenReturn(1);
        when(purchaseOrderMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        // 改单只留 502 并加量到 18
        ManualPurchaseOrderVO vo = orderVO(row(502L, "18", "4.00"));
        vo.setRemark("改量后重下");
        try (MockedStatic<LoginUserUtil> ignored = operatorSession()) {
            support.update(ORDER_ID, vo);
        }

        // 锁键取旧行与新行的并集：同一批需求上的建单与改单要互斥
        verify(distributedLock).executeWithLock(eq("purchase_order:manual_demand:501,502"),
                anyString(), ArgumentMatchers.<java.util.function.Supplier<Long>>any());

        InOrder inOrder = inOrder(purchaseOrderItemMapper, demandAggregateItemMapper);
        inOrder.verify(demandAggregateItemMapper).release(501L, new BigDecimal("40"));
        inOrder.verify(demandAggregateItemMapper).release(502L, new BigDecimal("15"));
        inOrder.verify(purchaseOrderItemMapper).delete(any(LambdaQueryWrapper.class));
        inOrder.verify(demandAggregateItemMapper).selectBatchIds(anyCollection());
        inOrder.verify(demandAggregateItemMapper).occupy(502L, new BigDecimal("18"));
        // 先退后占反过来的话，本单自己占的 15 会被算成别人买走的，改小数量就报余量不足
        verify(demandAggregateItemMapper, never()).occupy(eq(501L), any());

        Map<String, Object> sets = setValues(captureOrderUpdate());
        assertEquals(SUPPLIER_ID, sets.get("supplier_id"));
        assertEquals(0, new BigDecimal("72.00").compareTo((BigDecimal) sets.get("total_amount")));
        assertEquals("改量后重下", sets.get("remark"));
        // 待审核改完仍停在待审核，不因为改单就被当成审核通过
        assertEquals(null, sets.get("status"));

        List<PurchaseOrderItem> items = captureInsertedItems(1);
        assertEquals(ORDER_ID, items.get(0).getOrderId());
        assertEquals(0, new BigDecimal("4.00").compareTo(items.get(0).getUnitPrice()));
        verifyNoInteractions(creationSupport, sysNotificationService);
    }

    @Test
    void updateRefusesOrderThatLeftPendingAudit() {
        lockRunsBody();
        transactionRunsCallback();
        PurchaseOrder shipped = auditableOrder();
        shipped.setStatus(StatusEnum.PurchaseOrderStatus.SHIPPED.getValue());
        when(purchaseOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(shipped);
        when(purchaseOrderItemMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(occupiedItem(501L, "40")));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.update(ORDER_ID, orderVO(row(501L, "10", "8.5"))));

        assertEquals("INVALID_STATUS", exception.getErrorCode());
        // 供应商已按原单发货，改一个字都会让单据和实际交付对不上
        verifyNoInteractions(supplierMapper, demandAggregateItemMapper);
        verify(purchaseOrderItemMapper, never()).delete(any(LambdaQueryWrapper.class));
        verify(purchaseOrderMapper, never()).update(any(), any());
    }

    @Test
    void updateAbortsWhenNewQuantityExceedsRemaining() {
        lockRunsBody();
        transactionRunsCallback();
        when(purchaseOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(auditableOrder());
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(approvedSupplier());
        when(purchaseOrderItemMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(occupiedItem(501L, "40")));
        // 502 在退本单占用之外又被别的单买走 12，这一行超了
        when(demandAggregateItemMapper.selectBatchIds(anyCollection()))
                .thenReturn(List.of(demand(502L, 2L, "白菜", "20", "12")));
        when(storeMapper.selectBatchIds(anyCollection())).thenReturn(List.of(store(2L, "门店B", "B路2号")));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.update(ORDER_ID, orderVO(row(502L, "9", "3.25"))));

        assertEquals("REMAINING_DEMAND_NOT_ENOUGH", exception.getErrorCode());
        assertTrue(exception.getMessage().contains("8"));
        verify(demandAggregateItemMapper, never()).occupy(any(), any());
        verify(purchaseOrderMapper, never()).update(any(), any());
        verify(purchaseOrderItemMapper, never()).insert(any(PurchaseOrderItem.class));
        // 前面已经退掉的 501 占用靠事务回滚带回，异常必须原样抛出事务模板
        verify(demandAggregateItemMapper).release(501L, new BigDecimal("40"));
    }

    @Test
    void updateRejectsSameDemandRowFilledTwice() {
        BusinessException exception = assertThrows(BusinessException.class, () -> support.update(
                ORDER_ID, orderVO(row(501L, "10", "8.5"), row(501L, "5", "8.5"))));

        assertEquals("PARAM_INVALID", exception.getErrorCode());
        verifyNoInteractions(distributedLock, transactionTemplate, purchaseOrderMapper,
                purchaseOrderItemMapper, demandAggregateItemMapper);
    }

    @Test
    void orderRowsScopesCandidatesToTheEditedOrder() {
        when(purchaseOrderMapper.selectById(ORDER_ID)).thenReturn(auditableOrder());
        when(purchaseOrderItemMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(occupiedItem(501L, "40"), occupiedItem(502L, "15")));
        DemandAggregateItem potato = demand(501L, 1L, "土豆", "100", "40");
        potato.setRequestId(7L);
        DemandAggregateItem cabbage = demand(502L, 2L, "白菜", "20", "15");
        cabbage.setRequestId(8L);
        when(demandAggregateItemMapper.selectBatchIds(anyCollection())).thenReturn(List.of(potato, cabbage));
        when(demandAggregateItemMapper.selectManualCandidates(List.of(7L, 8L), SUPPLIER_ID, ORDER_ID))
                .thenReturn(List.of(new ManualPurchaseCandidateDTO()));

        assertEquals(1, support.orderRows(ORDER_ID).size());
    }

    @Test
    void orderRowsWithoutDemandItemsSkipsQuery() {
        when(purchaseOrderMapper.selectById(ORDER_ID)).thenReturn(auditableOrder());
        when(purchaseOrderItemMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        assertTrue(support.orderRows(ORDER_ID).isEmpty());

        // 没有需求行还去查就会拼出 request_id IN () 这种非法 SQL
        verifyNoInteractions(demandAggregateItemMapper);
    }

    @Test
    void orderRowsRefusesOrderThatCannotBeEdited() {
        PurchaseOrder approved = auditableOrder();
        approved.setStatus(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue());
        when(purchaseOrderMapper.selectById(ORDER_ID)).thenReturn(approved);
        when(purchaseOrderMapper.selectById(ORDER_ID + 1)).thenReturn(null);

        assertEquals("INVALID_STATUS",
                assertThrows(BusinessException.class, () -> support.orderRows(ORDER_ID)).getErrorCode());
        assertEquals("PURCHASE_ORDER_NOT_FOUND",
                assertThrows(BusinessException.class, () -> support.orderRows(ORDER_ID + 1)).getErrorCode());

        verifyNoInteractions(purchaseOrderItemMapper, demandAggregateItemMapper);
    }

    @Test
    void auditPassEntersFulfillmentAndNotifiesSupplier() {
        when(purchaseOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(auditableOrder());
        when(purchaseOrderMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        PurchaseOrderAuditVO vo = new PurchaseOrderAuditVO();
        vo.setPass(true);
        try (MockedStatic<LoginUserUtil> ignored = operatorSession()) {
            support.audit(ORDER_ID, vo);
        }

        LambdaUpdateWrapper<PurchaseOrder> wrapper = captureOrderUpdate();
        Map<String, Object> sets = setValues(wrapper);
        assertEquals(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue(), sets.get("status"));
        assertEquals(8L, sets.get("audit_id"));
        assertEquals(OPERATOR, sets.get("audit_name"));
        // 通过时不强制填意见，但要写入空串，覆盖上一次驳回留下的话
        assertEquals("", sets.get("audit_remark"));
        // 条件更新必须钉住待审核，否则两个人同时点审核都会以为自己生效了
        wrapper.getSqlSegment();
        assertTrue(wrapper.getParamNameValuePairs()
                .containsValue(StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue()));

        verify(creationSupport).createFulfillmentRecord(ORDER_ID);
        verify(sysNotificationService).notifyPoCreated(SUPPLIER_ID, ORDER_NO);
        verifyNoInteractions(purchaseOrderItemMapper);
    }

    @Test
    void auditRejectReleasesOccupiedDemand() {
        when(purchaseOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(auditableOrder());
        when(purchaseOrderMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(purchaseOrderItemMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(
                occupiedItem(501L, "40"), occupiedItem(502L, "15")));

        PurchaseOrderAuditVO vo = new PurchaseOrderAuditVO();
        vo.setPass(false);
        vo.setAuditRemark("  单价高于上周询价，先走比价  ");
        try (MockedStatic<LoginUserUtil> ignored = operatorSession()) {
            support.audit(ORDER_ID, vo);
        }

        Map<String, Object> sets = setValues(captureOrderUpdate());
        assertEquals(StatusEnum.PurchaseOrderStatus.REJECTED.getValue(), sets.get("status"));
        assertEquals("单价高于上周询价，先走比价", sets.get("audit_remark"));

        verify(demandAggregateItemMapper).release(501L, new BigDecimal("40"));
        verify(demandAggregateItemMapper).release(502L, new BigDecimal("15"));
        verifyNoInteractions(creationSupport, sysNotificationService);
    }

    @Test
    void auditRejectWithoutRemarkIsRefused() {
        PurchaseOrderAuditVO blank = new PurchaseOrderAuditVO();
        blank.setPass(false);
        blank.setAuditRemark("   ");
        assertEquals("PARAM_INVALID",
                assertThrows(BusinessException.class, () -> support.audit(ORDER_ID, blank)).getErrorCode());

        assertEquals("PARAM_INVALID", assertThrows(BusinessException.class,
                () -> support.audit(ORDER_ID, new PurchaseOrderAuditVO())).getErrorCode());

        assertEquals("PARAM_INVALID", assertThrows(BusinessException.class,
                () -> support.audit(ORDER_ID, null)).getErrorCode());

        verifyNoInteractions(purchaseOrderMapper, demandAggregateItemMapper, creationSupport);
    }

    @Test
    void auditRefusesOrderThatIsNotPendingAudit() {
        PurchaseOrder shipped = auditableOrder();
        shipped.setStatus(StatusEnum.PurchaseOrderStatus.SHIPPED.getValue());
        when(purchaseOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(shipped);

        PurchaseOrderAuditVO vo = new PurchaseOrderAuditVO();
        vo.setPass(true);
        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.audit(ORDER_ID, vo));

        assertEquals("INVALID_STATUS", exception.getErrorCode());
        verify(purchaseOrderMapper, never()).update(any(), any());
        verifyNoInteractions(creationSupport, sysNotificationService);
    }

    @Test
    void auditRefusesMissingOrder() {
        when(purchaseOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(null);

        PurchaseOrderAuditVO vo = new PurchaseOrderAuditVO();
        vo.setPass(true);
        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.audit(ORDER_ID, vo));

        assertEquals("PURCHASE_ORDER_NOT_FOUND", exception.getErrorCode());
        verify(purchaseOrderMapper, never()).update(any(), any());
    }

    @Test
    void auditGivesUpWhenStatusChangedUnderneath() {
        when(purchaseOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(auditableOrder());
        when(purchaseOrderMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(0);

        PurchaseOrderAuditVO vo = new PurchaseOrderAuditVO();
        vo.setPass(true);
        try (MockedStatic<LoginUserUtil> ignored = operatorSession()) {
            BusinessException exception = assertThrows(BusinessException.class,
                    () -> support.audit(ORDER_ID, vo));
            assertEquals("INVALID_STATUS", exception.getErrorCode());
        }

        // 状态没落到库上，就不能凭空多出履约记录、供应商通知或需求退回
        verifyNoInteractions(creationSupport, sysNotificationService, demandAggregateItemMapper);
    }

    @Test
    void voidRefusesInquiryAwardedOrder() {
        PurchaseOrder fromInquiry = auditableOrder();
        fromInquiry.setInquiryId(10L);
        when(purchaseOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(fromInquiry);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.voidOrder(ORDER_ID));

        assertEquals("OPERATION_NOT_ALLOWED", exception.getErrorCode());
        verify(purchaseOrderMapper, never()).update(any(), any());
        verifyNoInteractions(demandAggregateItemMapper);
    }

    @Test
    void voidRefusesOrderAlreadyShipped() {
        PurchaseOrder shipped = auditableOrder();
        shipped.setStatus(StatusEnum.PurchaseOrderStatus.SHIPPED.getValue());
        when(purchaseOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(shipped);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> support.voidOrder(ORDER_ID));

        assertEquals("INVALID_STATUS", exception.getErrorCode());
        verify(purchaseOrderMapper, never()).update(any(), any());
    }

    @Test
    void voidPendingOrderReleasesOccupiedDemand() {
        when(purchaseOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(auditableOrder());
        when(purchaseOrderMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        when(purchaseOrderItemMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(
                occupiedItem(501L, "40"), occupiedItem(502L, "0")));

        try (MockedStatic<LoginUserUtil> ignored = operatorSession()) {
            support.voidOrder(ORDER_ID);
        }

        ArgumentCaptor<LambdaUpdateWrapper<PurchaseOrder>> captor = updateWrapper();
        verify(purchaseOrderMapper).update(isNull(), captor.capture());
        LambdaUpdateWrapper<PurchaseOrder> wrapper = captor.getValue();
        assertEquals(StatusEnum.PurchaseOrderStatus.VOIDED.getValue(), setValues(wrapper).get("status"));
        // 作废不能顺带把询价定标单也置掉
        wrapper.getSqlSegment();
        assertTrue(wrapper.getSqlSegment().contains("inquiry_id IS NULL"));
        for (String voidable : List.of(StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue(),
                StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue(),
                StatusEnum.PurchaseOrderStatus.PICKING.getValue())) {
            assertTrue(wrapper.getParamNameValuePairs().containsValue(voidable));
        }

        ArgumentCaptor<LambdaQueryWrapper<PurchaseOrderItem>> queryCaptor = itemQueryWrapper();
        verify(purchaseOrderItemMapper).selectList(queryCaptor.capture());
        assertTrue(queryCaptor.getValue().getSqlSegment().contains("agg_item_id IS NOT NULL"));

        verify(demandAggregateItemMapper).release(501L, new BigDecimal("40"));
        // 占用为 0 的行不退回，避免把已核销的需求改回有剩余
        verify(demandAggregateItemMapper, never()).release(eq(502L), any());
    }

    @Test
    void candidatesSkipQueryWhenInputIncomplete() {
        assertTrue(support.candidates(null, SUPPLIER_ID, null).isEmpty());
        assertTrue(support.candidates(List.of(), SUPPLIER_ID, null).isEmpty());
        assertTrue(support.candidates(List.of(1L), null, null).isEmpty());
        assertTrue(support.candidates(null, null, null).isEmpty());
        // 没有供应商就不知道带谁的货，编辑态也一样
        assertTrue(support.candidates(null, null, ORDER_ID).isEmpty());

        verifyNoInteractions(demandAggregateItemMapper);
    }

    @Test
    void candidatesQueryByOrderAloneWhenEditing() {
        when(demandAggregateItemMapper.selectManualCandidates(null, SUPPLIER_ID, ORDER_ID))
                .thenReturn(List.of(new ManualPurchaseCandidateDTO()));

        // 回显时范围由 orderId 界定，不传要货单也要出本单已占的行
        assertEquals(1, support.candidates(null, SUPPLIER_ID, ORDER_ID).size());
    }

    private void lockRunsBody() {
        when(distributedLock.executeWithLock(anyString(), anyString(),
                ArgumentMatchers.<java.util.function.Supplier<Long>>any()))
                .thenAnswer(invocation -> invocation.getArgument(2, java.util.function.Supplier.class).get());
    }

    private void transactionRunsCallback() {
        doAnswer(invocation -> invocation.getArgument(0, TransactionCallback.class).doInTransaction(null))
                .when(transactionTemplate).execute(any());
    }

    private MockedStatic<LoginUserUtil> operatorSession() {
        MockedStatic<LoginUserUtil> mock = mockStatic(LoginUserUtil.class);
        mock.when(LoginUserUtil::getOperatorId).thenReturn(8L);
        mock.when(LoginUserUtil::getOperatorName).thenReturn(OPERATOR);
        return mock;
    }

    private ManualPurchaseOrderVO orderVO(ManualPurchaseOrderVO.Item... rows) {
        ManualPurchaseOrderVO vo = new ManualPurchaseOrderVO();
        vo.setSupplierId(SUPPLIER_ID);
        vo.setItems(List.of(rows));
        return vo;
    }

    private ManualPurchaseOrderVO.Item row(Long aggItemId, String quantity, String unitPrice) {
        ManualPurchaseOrderVO.Item row = new ManualPurchaseOrderVO.Item();
        row.setAggItemId(aggItemId);
        row.setQuantity(new BigDecimal(quantity));
        row.setUnitPrice(new BigDecimal(unitPrice));
        return row;
    }

    private DemandAggregateItem demand(Long id, Long storeId, String productName,
                                       String totalQuantity, String purchasedQuantity) {
        DemandAggregateItem item = new DemandAggregateItem();
        item.setId(id);
        item.setStoreId(storeId);
        item.setProductId(id + 200);
        item.setProductName(productName);
        item.setProductCode("P" + id);
        item.setSpecification("500g/袋");
        item.setUnit("袋");
        item.setTotalQuantity(new BigDecimal(totalQuantity));
        item.setPurchasedQuantity(new BigDecimal(purchasedQuantity));
        item.setInquiryStatus("0");
        return item;
    }

    private Supplier approvedSupplier() {
        Supplier supplier = new Supplier();
        supplier.setId(SUPPLIER_ID);
        supplier.setSupplierName("供应商A");
        supplier.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
        supplier.setAuditStatus(StatusEnum.AuditStatus.APPROVED.getValue());
        return supplier;
    }

    private Store store(Long id, String name, String address) {
        Store store = new Store();
        store.setId(id);
        store.setStoreName(name);
        store.setAddress(address);
        return store;
    }

    private PurchaseOrder auditableOrder() {
        PurchaseOrder order = new PurchaseOrder();
        order.setId(ORDER_ID);
        order.setOrderNo(ORDER_NO);
        order.setSupplierId(SUPPLIER_ID);
        order.setSupplierName("供应商A");
        order.setStatus(StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue());
        return order;
    }

    private PurchaseOrderItem occupiedItem(Long aggItemId, String quantity) {
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setOrderId(ORDER_ID);
        item.setAggItemId(aggItemId);
        item.setQuantity(new BigDecimal(quantity));
        return item;
    }

    private List<PurchaseOrderItem> captureInsertedItems(int expected) {
        ArgumentCaptor<PurchaseOrderItem> captor = ArgumentCaptor.forClass(PurchaseOrderItem.class);
        verify(purchaseOrderItemMapper, times(expected)).insert(captor.capture());
        return captor.getAllValues();
    }

    private PurchaseOrderItem itemOf(List<PurchaseOrderItem> items, Long aggItemId) {
        return items.stream().filter(item -> aggItemId.equals(item.getAggItemId())).findFirst()
                .orElseThrow(() -> new AssertionError("缺少需求行 " + aggItemId + " 的采购明细"));
    }

    private LambdaUpdateWrapper<PurchaseOrder> captureOrderUpdate() {
        ArgumentCaptor<LambdaUpdateWrapper<PurchaseOrder>> captor = updateWrapper();
        verify(purchaseOrderMapper).update(isNull(), captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<LambdaUpdateWrapper<PurchaseOrder>> updateWrapper() {
        return ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<LambdaQueryWrapper<PurchaseOrderItem>> itemQueryWrapper() {
        return ArgumentCaptor.forClass(LambdaQueryWrapper.class);
    }

    private Map<String, Object> setValues(LambdaUpdateWrapper<PurchaseOrder> wrapper) {
        String sqlSet = wrapper.getSqlSet();
        Map<String, Object> values = new HashMap<>();
        Matcher matcher = SET_ENTRY.matcher(sqlSet == null ? "" : sqlSet);
        while (matcher.find()) {
            values.put(matcher.group(1), wrapper.getParamNameValuePairs().get(matcher.group(2)));
        }
        return values;
    }
}
