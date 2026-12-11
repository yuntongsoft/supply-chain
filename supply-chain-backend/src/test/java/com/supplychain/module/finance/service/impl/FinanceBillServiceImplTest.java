package com.supplychain.module.finance.service.impl;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.finance.dto.LedgerMoveDTO;
import com.supplychain.module.finance.entity.FinanceBill;
import com.supplychain.module.finance.entity.FinanceBillItem;
import com.supplychain.module.finance.mapper.FinanceBillItemMapper;
import com.supplychain.module.finance.mapper.FinanceBillMapper;
import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.finance.vo.FinanceBillAuditVO;
import com.supplychain.module.finance.vo.FinanceBillSaveVO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.system.entity.SysUser;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 结算单链单元测试：登记只落单据不动台账，确认才逐行写分录并回写 ledger_id，
 * 作废按 ledger_id 反向冲回；挂采购明细的行必须回到同一供应商的已生效单。
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@ExtendWith(MockitoExtension.class)
class FinanceBillServiceImplTest {

    private static final Long BILL_ID = 800L;
    private static final Long SUPPLIER_ID = 30L;
    private static final Long ORDER_ID = 900L;
    private static final LocalDate BILL_DATE = LocalDate.of(2026, 12, 8);
    private static final String BILL_NO = "FB800";

    @Mock
    private FinanceBillMapper financeBillMapper;
    @Mock
    private FinanceBillItemMapper financeBillItemMapper;
    @Mock
    private SupplierMapper supplierMapper;
    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;
    @Mock
    private PurchaseOrderItemMapper purchaseOrderItemMapper;
    @Mock
    private LedgerSupport ledgerSupport;

    /**
     * 脱离 MyBatis-Plus 容器时 lambda 列缓存不会装填，
     * LambdaUpdateWrapper.set 解析列名会直接抛「can not find lambda cache」
     */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, FinanceBill.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, FinanceBillItem.class));
    }

    @Test
    void createShouldSumItemsIntoBillAmountAndKeepLedgerUntouched() {
        FinanceBillServiceImpl service = newService();
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(supplier());
        when(purchaseOrderItemMapper.selectBatchIds(any()))
                .thenReturn(List.of(orderItem(9001L, ORDER_ID, 21L, "商品甲")));
        when(purchaseOrderMapper.selectBatchIds(any())).thenReturn(List.of(order(ORDER_ID, SUPPLIER_ID)));
        when(financeBillMapper.insert(any(FinanceBill.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, FinanceBill.class).setId(BILL_ID);
            return 1;
        });

        FinanceBillSaveVO saveVO = saveVO(StatusEnum.FinanceBillType.INVOICE.getValue());
        saveVO.setInvoiceNo(" 04412345 ");
        saveVO.setItems(List.of(line(9001L, "1200.50"), line(null, "300")));
        withLogin(() -> service.create(saveVO));

        ArgumentCaptor<FinanceBill> billCaptor = ArgumentCaptor.forClass(FinanceBill.class);
        verify(financeBillMapper).insert(billCaptor.capture());
        FinanceBill bill = billCaptor.getValue();
        assertEquals(StatusEnum.FinanceBillStatus.PENDING_AUDIT.getValue(), bill.getStatus());
        assertEquals(SUPPLIER_ID, bill.getSupplierId());
        assertEquals(BILL_DATE, bill.getBillDate());
        // 前后空格会让同一张票被当成两张
        assertEquals("04412345", bill.getInvoiceNo());
        assertTrue(bill.getBillNo().startsWith("FB"));
        assertEquals(0, new BigDecimal("1500.50").compareTo(bill.getAmount()));

        ArgumentCaptor<FinanceBillItem> itemCaptor = ArgumentCaptor.forClass(FinanceBillItem.class);
        verify(financeBillItemMapper, times(2)).insert(itemCaptor.capture());
        FinanceBillItem bound = itemCaptor.getAllValues().get(0);
        assertEquals(BILL_ID, bound.getBillId());
        assertEquals(ORDER_ID, bound.getOrderId());
        assertEquals(21L, bound.getProductId().longValue());
        assertEquals("商品甲", bound.getProductName());
        // 整单核销行不挂采购明细，只留金额
        assertNull(itemCaptor.getAllValues().get(1).getOrderItemId());
        verifyNoInteractions(ledgerSupport);
    }

    @Test
    void createShouldRejectOrderItemOwnedByAnotherSupplier() {
        FinanceBillServiceImpl service = newService();
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(supplier());
        when(purchaseOrderItemMapper.selectBatchIds(any()))
                .thenReturn(List.of(orderItem(9001L, ORDER_ID, 21L, "商品甲")));
        when(purchaseOrderMapper.selectBatchIds(any())).thenReturn(List.of(order(ORDER_ID, 31L)));

        FinanceBillSaveVO saveVO = saveVO(StatusEnum.FinanceBillType.PAYMENT.getValue());
        saveVO.setItems(List.of(line(9001L, "100.00")));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.create(saveVO));
        assertEquals("BILL_SUPPLIER_MISMATCH", exception.getErrorCode());
        verify(financeBillMapper, never()).insert(any(FinanceBill.class));
    }

    @Test
    void createShouldRejectOrderItemOfVoidedOrder() {
        FinanceBillServiceImpl service = newService();
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(supplier());
        when(purchaseOrderItemMapper.selectBatchIds(any()))
                .thenReturn(List.of(orderItem(9001L, ORDER_ID, 21L, "商品甲")));
        PurchaseOrder voided = order(ORDER_ID, SUPPLIER_ID);
        voided.setStatus(StatusEnum.PurchaseOrderStatus.VOIDED.getValue());
        when(purchaseOrderMapper.selectBatchIds(any())).thenReturn(List.of(voided));

        FinanceBillSaveVO saveVO = saveVO(StatusEnum.FinanceBillType.PAYMENT.getValue());
        saveVO.setItems(List.of(line(9001L, "100.00")));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.create(saveVO));
        assertEquals("BILL_ORDER_INACTIVE", exception.getErrorCode());
    }

    @Test
    void createShouldRejectSameOrderItemTwiceInOneBill() {
        FinanceBillServiceImpl service = newService();
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(supplier());
        when(purchaseOrderItemMapper.selectBatchIds(any()))
                .thenReturn(List.of(orderItem(9001L, ORDER_ID, 21L, "商品甲")));
        when(purchaseOrderMapper.selectBatchIds(any())).thenReturn(List.of(order(ORDER_ID, SUPPLIER_ID)));

        FinanceBillSaveVO saveVO = saveVO(StatusEnum.FinanceBillType.INVOICE.getValue());
        saveVO.setInvoiceNo("INV-1");
        saveVO.setItems(List.of(line(9001L, "60.00"), line(9001L, "40.00")));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.create(saveVO));
        assertEquals("BILL_ITEM_DUPLICATED", exception.getErrorCode());
        verify(financeBillMapper, never()).insert(any(FinanceBill.class));
    }

    @Test
    void createShouldRejectNonPositiveLineAmount() {
        FinanceBillServiceImpl service = newService();
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(supplier());

        FinanceBillSaveVO saveVO = saveVO(StatusEnum.FinanceBillType.PAYMENT.getValue());
        saveVO.setItems(List.of(line(null, "0")));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.create(saveVO));
        assertEquals("PARAM_INVALID", exception.getErrorCode());
        verify(financeBillMapper, never()).insert(any(FinanceBill.class));
    }

    @Test
    void createShouldRequireInvoiceNoForInvoiceOnly() {
        FinanceBillServiceImpl service = newService();

        FinanceBillSaveVO saveVO = saveVO(StatusEnum.FinanceBillType.INVOICE.getValue());
        saveVO.setInvoiceNo("  ");
        saveVO.setItems(List.of(line(null, "100.00")));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.create(saveVO));
        assertEquals("PARAM_INVALID", exception.getErrorCode());
    }

    @Test
    void createShouldRejectInvoiceNoAlreadyRegistered() {
        FinanceBillServiceImpl service = newService();
        when(financeBillMapper.selectCount(any())).thenReturn(1L);

        FinanceBillSaveVO saveVO = saveVO(StatusEnum.FinanceBillType.INVOICE.getValue());
        saveVO.setInvoiceNo("04412345");
        saveVO.setItems(List.of(line(null, "100.00")));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.create(saveVO));
        assertEquals("BILL_INVOICE_DUPLICATED", exception.getErrorCode());
        verify(financeBillMapper, never()).insert(any(FinanceBill.class));
    }

    /**
     * 两人同时提交同一张票时先查后插会双双放行，只有唯一索引能兜住，
     * 但索引报错要落成人能看懂的一句，不能甩 SQL 细节
     */
    @Test
    void createShouldTranslateInvoiceUniqueIndexViolation() {
        FinanceBillServiceImpl service = newService();
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(supplier());
        when(financeBillMapper.selectCount(any())).thenReturn(0L);
        when(financeBillMapper.insert(any(FinanceBill.class))).thenThrow(
                new DuplicateKeyException("Duplicate entry '04412345-0' for key 'finance_bill.uk_invoice_no'"));

        FinanceBillSaveVO saveVO = saveVO(StatusEnum.FinanceBillType.INVOICE.getValue());
        saveVO.setInvoiceNo("04412345");
        saveVO.setItems(List.of(line(null, "100.00")));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> withLogin(() -> service.create(saveVO)));
        assertEquals("BILL_INVOICE_DUPLICATED", exception.getErrorCode());
    }

    @Test
    void createShouldNotSwallowOtherUniqueIndexViolations() {
        FinanceBillServiceImpl service = newService();
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(supplier());
        when(financeBillMapper.selectCount(any())).thenReturn(0L);
        when(financeBillMapper.insert(any(FinanceBill.class))).thenThrow(
                new DuplicateKeyException("Duplicate entry 'FB800-0' for key 'finance_bill.uk_bill_no'"));

        FinanceBillSaveVO saveVO = saveVO(StatusEnum.FinanceBillType.INVOICE.getValue());
        saveVO.setInvoiceNo("04412345");
        saveVO.setItems(List.of(line(null, "100.00")));

        assertThrows(DuplicateKeyException.class, () -> withLogin(() -> service.create(saveVO)));
    }

    @Test
    void createShouldRejectFutureBillDate() {
        FinanceBillServiceImpl service = newService();

        FinanceBillSaveVO saveVO = saveVO(StatusEnum.FinanceBillType.PAYMENT.getValue());
        saveVO.setBillDate(LocalDate.now().plusDays(1));
        saveVO.setItems(List.of(line(null, "100.00")));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.create(saveVO));
        assertEquals("BILL_DATE_INVALID", exception.getErrorCode());
    }

    @Test
    void auditPassShouldRecordInvoiceEntryPerItemAndWriteBackLedgerId() {
        FinanceBillServiceImpl service = newService();
        FinanceBill bill = bill(StatusEnum.FinanceBillType.INVOICE.getValue(),
                StatusEnum.FinanceBillStatus.PENDING_AUDIT.getValue());
        when(financeBillMapper.selectByIdForUpdate(BILL_ID)).thenReturn(bill);
        when(financeBillItemMapper.selectList(any())).thenReturn(List.of(
                billItem(7001L, null), billItem(7002L, null)));
        when(ledgerSupport.record(any())).thenReturn(6001L, 6002L);
        when(financeBillMapper.update(any(), any())).thenReturn(1);

        withLogin(() -> service.audit(BILL_ID, auditVO(true, "")));

        ArgumentCaptor<LedgerMoveDTO> moveCaptor = ArgumentCaptor.forClass(LedgerMoveDTO.class);
        verify(ledgerSupport, times(2)).record(moveCaptor.capture());
        LedgerMoveDTO first = moveCaptor.getAllValues().get(0);
        assertEquals(StatusEnum.LedgerEntryType.INVOICE.getValue(), first.getEntryType());
        assertEquals(LedgerSupport.SRC_BILL_ITEM, first.getSourceType());
        assertEquals(7001L, first.getSourceId().longValue());
        assertEquals(SUPPLIER_ID, first.getPartyId());
        assertEquals(BILL_DATE, first.getBizDate());
        assertEquals(0, new BigDecimal("1200.50").compareTo(first.getAmount()));
        assertEquals(BILL_NO, first.getSourceNo());

        ArgumentCaptor<FinanceBillItem> updateCaptor = ArgumentCaptor.forClass(FinanceBillItem.class);
        verify(financeBillItemMapper, times(2)).updateById(updateCaptor.capture());
        assertEquals(7001L, updateCaptor.getAllValues().get(0).getId().longValue());
        assertEquals(6001L, updateCaptor.getAllValues().get(0).getLedgerId().longValue());
        assertEquals(6002L, updateCaptor.getAllValues().get(1).getLedgerId().longValue());
        verify(financeBillMapper).update(any(), any());
    }

    @Test
    void auditPassShouldUsePaymentEntryForPaymentBill() {
        FinanceBillServiceImpl service = newService();
        FinanceBill bill = bill(StatusEnum.FinanceBillType.PAYMENT.getValue(),
                StatusEnum.FinanceBillStatus.PENDING_AUDIT.getValue());
        bill.setBillNo("PA800");
        when(financeBillMapper.selectByIdForUpdate(BILL_ID)).thenReturn(bill);
        when(financeBillItemMapper.selectList(any())).thenReturn(List.of(billItem(7001L, null)));
        when(ledgerSupport.record(any())).thenReturn(6001L);
        when(financeBillMapper.update(any(), any())).thenReturn(1);

        withLogin(() -> service.audit(BILL_ID, auditVO(true, "")));

        ArgumentCaptor<LedgerMoveDTO> moveCaptor = ArgumentCaptor.forClass(LedgerMoveDTO.class);
        verify(ledgerSupport).record(moveCaptor.capture());
        assertEquals(StatusEnum.LedgerEntryType.PAYMENT.getValue(), moveCaptor.getValue().getEntryType());
    }

    @Test
    void auditRejectShouldNotWriteLedger() {
        FinanceBillServiceImpl service = newService();
        when(financeBillMapper.selectByIdForUpdate(BILL_ID)).thenReturn(bill(
                StatusEnum.FinanceBillType.INVOICE.getValue(),
                StatusEnum.FinanceBillStatus.PENDING_AUDIT.getValue()));
        when(financeBillMapper.update(any(), any())).thenReturn(1);

        withLogin(() -> service.audit(BILL_ID, auditVO(false, "发票金额与到货不符")));

        verifyNoInteractions(ledgerSupport);
        verify(financeBillItemMapper, never()).selectList(any());
        verify(financeBillMapper).update(any(), any());
    }

    @Test
    void auditShouldRequireRemarkWhenRejecting() {
        FinanceBillServiceImpl service = newService();

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.audit(BILL_ID, auditVO(false, " ")));
        assertEquals("PARAM_INVALID", exception.getErrorCode());
        verifyNoInteractions(ledgerSupport);
    }

    @Test
    void auditShouldRejectBillAlreadyConfirmed() {
        FinanceBillServiceImpl service = newService();
        when(financeBillMapper.selectByIdForUpdate(BILL_ID)).thenReturn(bill(
                StatusEnum.FinanceBillType.INVOICE.getValue(),
                StatusEnum.FinanceBillStatus.CONFIRMED.getValue()));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.audit(BILL_ID, auditVO(true, "")));
        assertEquals("INVALID_STATUS", exception.getErrorCode());
        verifyNoInteractions(ledgerSupport);
    }

    @Test
    void cancelConfirmedShouldReverseEachLedgerRow() {
        FinanceBillServiceImpl service = newService();
        when(financeBillMapper.selectByIdForUpdate(BILL_ID)).thenReturn(bill(
                StatusEnum.FinanceBillType.PAYMENT.getValue(),
                StatusEnum.FinanceBillStatus.CONFIRMED.getValue()));
        when(financeBillItemMapper.selectList(any())).thenReturn(List.of(
                billItem(7001L, 6001L), billItem(7002L, null)));
        when(financeBillMapper.update(any(), any())).thenReturn(1);

        withLogin(() -> service.cancel(BILL_ID));

        verify(ledgerSupport, times(1))
                .reverse(6001L, 7L, "总部管理员", "结算单作废，冲回付款登记");
        verify(financeBillMapper).update(any(), any());
    }

    @Test
    void cancelPendingShouldNotTouchLedger() {
        FinanceBillServiceImpl service = newService();
        when(financeBillMapper.selectByIdForUpdate(BILL_ID)).thenReturn(bill(
                StatusEnum.FinanceBillType.INVOICE.getValue(),
                StatusEnum.FinanceBillStatus.PENDING_AUDIT.getValue()));
        when(financeBillMapper.update(any(), any())).thenReturn(1);

        withLogin(() -> service.cancel(BILL_ID));

        verifyNoInteractions(ledgerSupport);
        verify(financeBillMapper).update(any(), any());
    }

    @Test
    void cancelShouldRejectAlreadyVoidedBill() {
        FinanceBillServiceImpl service = newService();
        when(financeBillMapper.selectByIdForUpdate(BILL_ID)).thenReturn(bill(
                StatusEnum.FinanceBillType.INVOICE.getValue(),
                StatusEnum.FinanceBillStatus.VOIDED.getValue()));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.cancel(BILL_ID));
        assertEquals("INVALID_STATUS", exception.getErrorCode());
        verifyNoInteractions(ledgerSupport);
    }

    @Test
    void auditShouldFailWhenStatusChangedConcurrently() {
        FinanceBillServiceImpl service = newService();
        when(financeBillMapper.selectByIdForUpdate(BILL_ID)).thenReturn(bill(
                StatusEnum.FinanceBillType.INVOICE.getValue(),
                StatusEnum.FinanceBillStatus.PENDING_AUDIT.getValue()));
        when(financeBillItemMapper.selectList(any())).thenReturn(List.of(billItem(7001L, null)));
        when(ledgerSupport.record(any())).thenReturn(6001L);
        when(financeBillMapper.update(any(), any())).thenReturn(0);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> withLogin(() -> service.audit(BILL_ID, auditVO(true, ""))));
        assertEquals("INVALID_STATUS", exception.getErrorCode());
        // 条件更新落空必须连同本次写的分录一起回滚，由 @Transactional 保证，这里只断言抛错
        verify(ledgerSupport).record(any());
    }

    private FinanceBillServiceImpl newService() {
        return new FinanceBillServiceImpl(financeBillMapper, financeBillItemMapper, supplierMapper,
                purchaseOrderMapper, purchaseOrderItemMapper, ledgerSupport);
    }

    private FinanceBillSaveVO saveVO(String billType) {
        FinanceBillSaveVO saveVO = new FinanceBillSaveVO();
        saveVO.setBillType(billType);
        saveVO.setSupplierId(SUPPLIER_ID);
        saveVO.setBillDate(BILL_DATE);
        return saveVO;
    }

    private FinanceBillSaveVO.Item line(Long orderItemId, String amount) {
        FinanceBillSaveVO.Item item = new FinanceBillSaveVO.Item();
        item.setOrderItemId(orderItemId);
        item.setAmount(new BigDecimal(amount));
        return item;
    }

    private FinanceBillAuditVO auditVO(boolean pass, String auditRemark) {
        FinanceBillAuditVO vo = new FinanceBillAuditVO();
        vo.setPass(pass);
        vo.setAuditRemark(auditRemark);
        return vo;
    }

    private FinanceBill bill(String billType, String status) {
        FinanceBill bill = new FinanceBill();
        bill.setId(BILL_ID);
        bill.setBillNo(BILL_NO);
        bill.setBillType(billType);
        bill.setSupplierId(SUPPLIER_ID);
        bill.setSupplierName("供应商甲");
        bill.setBillDate(BILL_DATE);
        bill.setAmount(new BigDecimal("1500.50"));
        bill.setStatus(status);
        return bill;
    }

    private FinanceBillItem billItem(Long id, Long ledgerId) {
        FinanceBillItem item = new FinanceBillItem();
        item.setId(id);
        item.setBillId(BILL_ID);
        item.setOrderId(ORDER_ID);
        item.setOrderItemId(9001L);
        item.setProductId(21L);
        item.setProductName("商品甲");
        item.setAmount(new BigDecimal("1200.50"));
        item.setLedgerId(ledgerId);
        return item;
    }

    private Supplier supplier() {
        Supplier supplier = new Supplier();
        supplier.setId(SUPPLIER_ID);
        supplier.setSupplierName("供应商甲");
        return supplier;
    }

    private PurchaseOrder order(Long id, Long supplierId) {
        PurchaseOrder order = new PurchaseOrder();
        order.setId(id);
        order.setOrderNo("PO" + id);
        order.setSupplierId(supplierId);
        order.setStatus(StatusEnum.PurchaseOrderStatus.RECEIVED.getValue());
        return order;
    }

    private PurchaseOrderItem orderItem(Long id, Long orderId, Long productId, String productName) {
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setId(id);
        item.setOrderId(orderId);
        item.setProductId(productId);
        item.setProductName(productName);
        return item;
    }

    private void withLogin(Runnable action) {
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
            action.run();
        }
    }
}
