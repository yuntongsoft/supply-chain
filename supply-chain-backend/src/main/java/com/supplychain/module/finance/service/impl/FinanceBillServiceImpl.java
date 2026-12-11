package com.supplychain.module.finance.service.impl;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.finance.dto.FinanceBillDTO;
import com.supplychain.module.finance.dto.FinanceBillItemDTO;
import com.supplychain.module.finance.dto.LedgerMoveDTO;
import com.supplychain.module.finance.entity.FinanceBill;
import com.supplychain.module.finance.entity.FinanceBillItem;
import com.supplychain.module.finance.mapper.FinanceBillItemMapper;
import com.supplychain.module.finance.mapper.FinanceBillMapper;
import com.supplychain.module.finance.service.FinanceBillService;
import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.finance.vo.FinanceBillAuditVO;
import com.supplychain.module.finance.vo.FinanceBillQueryVO;
import com.supplychain.module.finance.vo.FinanceBillSaveVO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 结算单 Service 实现
 * 单据只登记与审批，金额一律经 LedgerSupport 转成分录，确认时逐行回写 ledger_id，
 * 作废据此定位原行写反向行，保证「结算单合计 = 台账该来源行的合计」
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FinanceBillServiceImpl implements FinanceBillService {

    /** 发票单号前缀 */
    private static final String INVOICE_NO_PREFIX = "FB";
    /** 付款单号前缀 */
    private static final String PAYMENT_NO_PREFIX = "PA";

    private final FinanceBillMapper financeBillMapper;
    private final FinanceBillItemMapper financeBillItemMapper;
    private final SupplierMapper supplierMapper;
    private final PurchaseOrderMapper purchaseOrderMapper;
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    private final LedgerSupport ledgerSupport;

    @Override
    public PageResult<FinanceBillDTO> pageBill(PageParam param, FinanceBillQueryVO query) {
        Page<FinanceBill> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<FinanceBill> wrapper = new LambdaQueryWrapper<FinanceBill>()
                .eq(hasText(query.getBillType()), FinanceBill::getBillType, query.getBillType())
                .eq(query.getSupplierId() != null, FinanceBill::getSupplierId, query.getSupplierId())
                .eq(hasText(query.getStatus()), FinanceBill::getStatus, query.getStatus())
                .ge(query.getStartDate() != null, FinanceBill::getBillDate, query.getStartDate())
                .le(query.getEndDate() != null, FinanceBill::getBillDate, query.getEndDate())
                .orderByDesc(FinanceBill::getBillDate)
                .orderByDesc(FinanceBill::getId);
        if (hasText(query.getKeyword())) {
            String keyword = query.getKeyword().trim();
            wrapper.and(q -> q.like(FinanceBill::getBillNo, keyword)
                    .or().like(FinanceBill::getInvoiceNo, keyword));
        }

        Page<FinanceBill> result = financeBillMapper.selectPage(page, wrapper);
        List<FinanceBillDTO> records = result.getRecords().stream()
                .map(bill -> toDTO(bill, Collections.emptyList(), Collections.emptyMap()))
                .collect(Collectors.toList());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public FinanceBillDTO detail(Long id) {
        FinanceBill bill = financeBillMapper.selectById(id);
        if (bill == null) {
            throw new BusinessException("BILL_NOT_FOUND", "结算单不存在");
        }
        List<FinanceBillItem> items = listItems(id);
        return toDTO(bill, items, orderMap(items));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(FinanceBillSaveVO saveVO) {
        if (saveVO == null) {
            throw new BusinessException("PARAM_INVALID", "结算单内容不能为空");
        }
        String billType = saveVO.getBillType();
        if (StatusEnum.FinanceBillType.toEntryType(billType) == null) {
            throw new BusinessException("BILL_TYPE_INVALID", "结算类型只能是发票登记或付款登记");
        }
        if (saveVO.getBillDate() == null) {
            throw new BusinessException("PARAM_INVALID", "请选择票据日期");
        }
        // 票据日期是台账行的归期依据，晚于今天会把这笔钱记进还没发生的期间
        if (saveVO.getBillDate().isAfter(LocalDate.now())) {
            throw new BusinessException("BILL_DATE_INVALID", "票据日期不能晚于今天");
        }
        boolean invoice = StatusEnum.FinanceBillType.INVOICE.getValue().equals(billType);
        if (invoice && !hasText(saveVO.getInvoiceNo())) {
            throw new BusinessException("PARAM_INVALID", "发票登记需填写发票号码");
        }
        String invoiceNo = nullToEmpty(saveVO.getInvoiceNo()).trim();
        if (invoice && hasActiveInvoice(invoiceNo)) {
            throw new BusinessException("BILL_INVOICE_DUPLICATED",
                    "发票 " + invoiceNo + " 已登记过，请刷新结算单列表后核对");
        }
        if (saveVO.getSupplierId() == null) {
            throw new BusinessException("PARAM_INVALID", "请选择供应商");
        }
        Supplier supplier = supplierMapper.selectById(saveVO.getSupplierId());
        if (supplier == null) {
            throw new BusinessException("SUPPLIER_NOT_FOUND", "供应商不存在");
        }
        if (saveVO.getItems() == null || saveVO.getItems().isEmpty()) {
            throw new BusinessException("PARAM_INVALID", "结算明细不能为空");
        }

        List<FinanceBillItem> items = buildItems(saveVO.getItems(), supplier.getId());
        BigDecimal total = BigDecimal.ZERO;
        for (FinanceBillItem item : items) {
            total = total.add(nvl(item.getAmount()));
        }
        if (total.signum() <= 0) {
            throw new BusinessException("PARAM_INVALID", "结算金额合计必须大于 0");
        }
        if (total.compareTo(DecimalScale.MAX_AMOUNT) > 0) {
            throw new BusinessException("AMOUNT_OVERFLOW", "结算金额超出可记账范围，请拆单登记");
        }

        FinanceBill bill = new FinanceBill();
        bill.setBillNo((invoice ? INVOICE_NO_PREFIX : PAYMENT_NO_PREFIX) + IdUtil.getSnowflakeNextIdStr());
        bill.setBillType(billType);
        bill.setSupplierId(supplier.getId());
        bill.setSupplierName(nullToEmpty(supplier.getSupplierName()));
        bill.setBillDate(saveVO.getBillDate());
        bill.setInvoiceNo(invoiceNo);
        // 主表金额取自明细合计，前端填的总额只用于展示，避免两个数不一致
        bill.setAmount(DecimalScale.amount(total));
        bill.setStatus(StatusEnum.FinanceBillStatus.PENDING_AUDIT.getValue());
        bill.setOperatorId(LoginUserUtil.getOperatorId());
        bill.setOperatorName(LoginUserUtil.getOperatorName());
        bill.setAttachmentFileIds(saveVO.getAttachmentFileIds());
        bill.setRemark(nullToEmpty(saveVO.getRemark()));
        try {
            financeBillMapper.insert(bill);
        } catch (DuplicateKeyException e) {
            // 两人同时提交同一张票时，上面的先查后插会双双放行，只能由唯一索引兜住
            if (e.getMessage() != null && e.getMessage().contains("uk_invoice_no")) {
                throw new BusinessException("BILL_INVOICE_DUPLICATED",
                        "发票 " + invoiceNo + " 刚被其他人登记，请刷新结算单列表后核对");
            }
            throw e;
        }

        for (FinanceBillItem item : items) {
            item.setBillId(bill.getId());
            financeBillItemMapper.insert(item);
        }
        log.info("[结算登记] billNo: {}, supplierId: {}, billType: {}, amount: {}, itemCount: {}",
                bill.getBillNo(), supplier.getId(), billType, bill.getAmount(), items.size());
        return bill.getId();
    }

    /**
     * 同一张发票在待审核或已确认状态只能存在一份：一张票对应一次债权凭证，
     * 双人各记一遍会把未开票金额冲成负数。驳回与作废的旧行不占位，允许改正后重录
     */
    private boolean hasActiveInvoice(String invoiceNo) {
        if (!hasText(invoiceNo)) {
            return false;
        }
        return financeBillMapper.selectCount(new LambdaQueryWrapper<FinanceBill>()
                .eq(FinanceBill::getBillType, StatusEnum.FinanceBillType.INVOICE.getValue())
                .eq(FinanceBill::getInvoiceNo, invoiceNo)
                .in(FinanceBill::getStatus, StatusEnum.FinanceBillStatus.PENDING_AUDIT.getValue(),
                        StatusEnum.FinanceBillStatus.CONFIRMED.getValue())) > 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void audit(Long id, FinanceBillAuditVO auditVO) {
        if (auditVO == null || auditVO.getPass() == null) {
            throw new BusinessException("PARAM_INVALID", "请选择审核结果");
        }
        boolean pass = Boolean.TRUE.equals(auditVO.getPass());
        String auditRemark = nullToEmpty(auditVO.getAuditRemark());
        if (!pass && auditRemark.isBlank()) {
            throw new BusinessException("PARAM_INVALID", "驳回时必须填写审核意见");
        }

        FinanceBill bill = financeBillMapper.selectByIdForUpdate(id);
        if (bill == null) {
            throw new BusinessException("BILL_NOT_FOUND", "结算单不存在");
        }
        if (!StatusEnum.FinanceBillStatus.PENDING_AUDIT.getValue().equals(bill.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "该结算单已不在待审核状态，请刷新后查看");
        }
        String entryType = StatusEnum.FinanceBillType.toEntryType(bill.getBillType());
        if (entryType == null) {
            throw new BusinessException("BILL_TYPE_INVALID", "结算单类型异常，无法入账");
        }

        LocalDateTime now = LocalDateTime.now();
        Long auditorId = LoginUserUtil.getOperatorId();
        String auditorName = LoginUserUtil.getOperatorName();
        if (pass) {
            List<FinanceBillItem> items = listItems(id);
            if (items.isEmpty()) {
                throw new BusinessException("BILL_ITEM_MISSING", "结算单没有明细，不能确认");
            }
            for (FinanceBillItem item : items) {
                Long ledgerId = ledgerSupport.record(
                        buildMove(bill, item, entryType, now, auditorId, auditorName));
                if (ledgerId != null) {
                    // 回写台账行ID：作废按它定位原行，不靠「按来源再查一次」的隐式匹配
                    FinanceBillItem update = new FinanceBillItem();
                    update.setId(item.getId());
                    update.setLedgerId(ledgerId);
                    financeBillItemMapper.updateById(update);
                }
            }
        }

        int rows = financeBillMapper.update(null, new LambdaUpdateWrapper<FinanceBill>()
                .eq(FinanceBill::getId, id)
                .eq(FinanceBill::getStatus, StatusEnum.FinanceBillStatus.PENDING_AUDIT.getValue())
                .set(FinanceBill::getStatus, pass
                        ? StatusEnum.FinanceBillStatus.CONFIRMED.getValue()
                        : StatusEnum.FinanceBillStatus.REJECTED.getValue())
                .set(FinanceBill::getAuditId, auditorId)
                .set(FinanceBill::getAuditName, auditorName)
                .set(FinanceBill::getAuditTime, now)
                .set(FinanceBill::getAuditRemark, auditRemark)
                .set(FinanceBill::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "结算单状态已变更，本次审核未生效");
        }
        log.info("[结算审核] billNo: {}, pass: {}, auditor: {}", bill.getBillNo(), pass, auditorName);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id) {
        FinanceBill bill = financeBillMapper.selectByIdForUpdate(id);
        if (bill == null) {
            throw new BusinessException("BILL_NOT_FOUND", "结算单不存在");
        }
        if (StatusEnum.FinanceBillStatus.VOIDED.getValue().equals(bill.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "该结算单已作废");
        }

        LocalDateTime now = LocalDateTime.now();
        Long operatorId = LoginUserUtil.getOperatorId();
        String operatorName = LoginUserUtil.getOperatorName();
        boolean confirmed = StatusEnum.FinanceBillStatus.CONFIRMED.getValue().equals(bill.getStatus());
        if (confirmed) {
            String reverseRemark = "结算单作废，冲回"
                    + StatusEnum.FinanceBillType.getLabel(bill.getBillType());
            for (FinanceBillItem item : listItems(id)) {
                // 未确认的行没有分录；金额为 0 的行不入账，ledger_id 为空即无冲
                if (item.getLedgerId() != null) {
                    ledgerSupport.reverse(item.getLedgerId(), operatorId, operatorName, reverseRemark);
                }
            }
        }

        int rows = financeBillMapper.update(null, new LambdaUpdateWrapper<FinanceBill>()
                .eq(FinanceBill::getId, id)
                .in(FinanceBill::getStatus,
                        StatusEnum.FinanceBillStatus.PENDING_AUDIT.getValue(),
                        StatusEnum.FinanceBillStatus.CONFIRMED.getValue(),
                        StatusEnum.FinanceBillStatus.REJECTED.getValue())
                .set(FinanceBill::getStatus, StatusEnum.FinanceBillStatus.VOIDED.getValue())
                .set(FinanceBill::getVoidTime, now)
                .set(FinanceBill::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "结算单状态已变更，请刷新后重试");
        }
        log.info("[结算作废] billNo: {}, reversed: {}, operator: {}",
                bill.getBillNo(), confirmed, operatorName);
    }

    /**
     * 确认时分录的来源行取结算明细自身：一张发票或一笔付款一行分录，作废据此精确冲回；
     * biz_date 取票据日、event_time 取审核时刻，与主表写的 audit_time 是同一个值
     */
    private LedgerMoveDTO buildMove(FinanceBill bill, FinanceBillItem item, String entryType,
                                    LocalDateTime eventTime, Long operatorId, String operatorName) {
        boolean invoice = StatusEnum.FinanceBillType.INVOICE.getValue().equals(bill.getBillType());
        return LedgerMoveDTO.builder()
                .entryType(entryType)
                .partyId(bill.getSupplierId())
                .partyName(bill.getSupplierName())
                .amount(item.getAmount())
                .bizDate(bill.getBillDate())
                .orderId(item.getOrderId())
                .orderItemId(item.getOrderItemId())
                .productId(item.getProductId())
                .sourceType(LedgerSupport.SRC_BILL_ITEM)
                .sourceId(item.getId())
                .sourceNo(bill.getBillNo())
                .eventTime(eventTime)
                .operatorId(operatorId)
                .operatorName(operatorName)
                .remark(invoice ? "发票登记，冲减未开票金额" : "付款登记，冲减未付金额")
                .build();
    }

    /**
     * 生成明细快照：金额与数量按列口径舍入，挂采购明细的行必须回到同一供应商且该单已生效，
     * 否则四投影在该供应商名下会把别的供应商的单算成本单的开票与付款
     */
    private List<FinanceBillItem> buildItems(List<FinanceBillSaveVO.Item> sourceItems, Long supplierId) {
        Map<Long, PurchaseOrderItem> orderItemMap = loadOrderItems(sourceItems);
        Map<Long, PurchaseOrder> orderMap = loadOrders(orderItemMap.values(), sourceItems);

        List<FinanceBillItem> items = new ArrayList<>(sourceItems.size());
        Set<Long> stagedOrderItems = new LinkedHashSet<>();
        for (FinanceBillSaveVO.Item source : sourceItems) {
            if (source.getAmount() == null || source.getAmount().signum() <= 0) {
                throw new BusinessException("PARAM_INVALID", "结算金额必须大于 0");
            }
            FinanceBillItem item = new FinanceBillItem();
            item.setAmount(DecimalScale.amount(source.getAmount()));
            item.setQuantity(DecimalScale.quantity(source.getQuantity()));
            item.setRemark(nullToEmpty(source.getRemark()));
            item.setOrderId(source.getOrderId());

            if (source.getOrderItemId() != null) {
                PurchaseOrderItem orderItem = orderItemMap.get(source.getOrderItemId());
                if (orderItem == null) {
                    throw new BusinessException("ORDER_ITEM_NOT_FOUND", "采购单明细不存在");
                }
                // 幂等键按结算明细行落，同一采购明细拆两行登记不会互相拦住；这里只挡一次提交内的重复行，
                // 跨单据的重复开票没有服务端硬拦，靠对账单按单并列的下单/收货/开票金额暴露超开
                if (!stagedOrderItems.add(orderItem.getId())) {
                    throw new BusinessException("BILL_ITEM_DUPLICATED", "同一采购单明细不能重复登记，请合并结算金额");
                }
                requireOrder(orderMap.get(orderItem.getOrderId()), supplierId);
                item.setOrderItemId(orderItem.getId());
                item.setOrderId(orderItem.getOrderId());
                item.setProductId(orderItem.getProductId());
                item.setProductName(nullToEmpty(orderItem.getProductName()));
            } else if (item.getOrderId() != null) {
                requireOrder(orderMap.get(item.getOrderId()), supplierId);
            }
            items.add(item);
        }
        return items;
    }

    /**
     * 挂单校验：单据必须存在、属于该供应商，且不在待审核/驳回/作废这三态
     */
    private void requireOrder(PurchaseOrder order, Long supplierId) {
        if (order == null) {
            throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
        }
        if (!supplierId.equals(order.getSupplierId())) {
            throw new BusinessException("BILL_SUPPLIER_MISMATCH",
                    String.format("采购单[%s]不属于所选供应商", order.getOrderNo()));
        }
        if (StatusEnum.PurchaseOrderStatus.isInactive(order.getStatus())) {
            throw new BusinessException("BILL_ORDER_INACTIVE", String.format("采购单[%s]%s，不能登记结算",
                    order.getOrderNo(), StatusEnum.PurchaseOrderStatus.getLabel(order.getStatus())));
        }
    }

    private Map<Long, PurchaseOrderItem> loadOrderItems(List<FinanceBillSaveVO.Item> sourceItems) {
        Set<Long> ids = new LinkedHashSet<>();
        for (FinanceBillSaveVO.Item source : sourceItems) {
            if (source.getOrderItemId() != null) {
                ids.add(source.getOrderItemId());
            }
        }
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, PurchaseOrderItem> map = new HashMap<>(ids.size());
        for (PurchaseOrderItem orderItem : purchaseOrderItemMapper.selectBatchIds(ids)) {
            map.put(orderItem.getId(), orderItem);
        }
        return map;
    }

    private Map<Long, PurchaseOrder> loadOrders(Iterable<PurchaseOrderItem> orderItems,
                                                List<FinanceBillSaveVO.Item> sourceItems) {
        Set<Long> ids = new LinkedHashSet<>();
        for (PurchaseOrderItem orderItem : orderItems) {
            if (orderItem.getOrderId() != null) {
                ids.add(orderItem.getOrderId());
            }
        }
        for (FinanceBillSaveVO.Item source : sourceItems) {
            if (source.getOrderId() != null) {
                ids.add(source.getOrderId());
            }
        }
        return loadOrderMap(ids);
    }

    private Map<Long, PurchaseOrder> loadOrderMap(Set<Long> orderIds) {
        if (orderIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, PurchaseOrder> map = new HashMap<>(orderIds.size());
        for (PurchaseOrder order : purchaseOrderMapper.selectBatchIds(orderIds)) {
            map.put(order.getId(), order);
        }
        return map;
    }

    private List<FinanceBillItem> listItems(Long billId) {
        return financeBillItemMapper.selectList(new LambdaQueryWrapper<FinanceBillItem>()
                .eq(FinanceBillItem::getBillId, billId)
                .orderByAsc(FinanceBillItem::getId));
    }

    /**
     * 详情里的关联单号：整单核销行只有采购单ID，同样按ID回显
     */
    private Map<Long, PurchaseOrder> orderMap(List<FinanceBillItem> items) {
        Set<Long> orderIds = new LinkedHashSet<>();
        for (FinanceBillItem item : items) {
            if (item.getOrderId() != null) {
                orderIds.add(item.getOrderId());
            }
        }
        return loadOrderMap(orderIds);
    }

    private FinanceBillDTO toDTO(FinanceBill bill, List<FinanceBillItem> items, Map<Long, PurchaseOrder> orders) {
        FinanceBillDTO dto = new FinanceBillDTO();
        dto.setId(bill.getId());
        dto.setBillNo(bill.getBillNo());
        dto.setBillType(bill.getBillType());
        dto.setSupplierId(bill.getSupplierId());
        dto.setSupplierName(bill.getSupplierName());
        dto.setBillDate(bill.getBillDate());
        dto.setInvoiceNo(bill.getInvoiceNo());
        dto.setAmount(bill.getAmount());
        dto.setStatus(bill.getStatus());
        dto.setOperatorName(bill.getOperatorName());
        dto.setAuditName(bill.getAuditName());
        dto.setAuditTime(bill.getAuditTime());
        dto.setAuditRemark(bill.getAuditRemark());
        dto.setVoidTime(bill.getVoidTime());
        dto.setCreateTime(bill.getCreateTime());
        dto.setAttachmentFileIds(bill.getAttachmentFileIds());
        dto.setRemark(bill.getRemark());
        dto.setItems(items.stream().map(item -> toItemDTO(item, orders)).collect(Collectors.toList()));
        return dto;
    }

    private FinanceBillItemDTO toItemDTO(FinanceBillItem source, Map<Long, PurchaseOrder> orders) {
        FinanceBillItemDTO dto = new FinanceBillItemDTO();
        dto.setId(source.getId());
        dto.setOrderId(source.getOrderId());
        dto.setOrderItemId(source.getOrderItemId());
        PurchaseOrder order = orders.get(source.getOrderId());
        dto.setOrderNo(order != null ? order.getOrderNo() : "");
        dto.setProductId(source.getProductId());
        dto.setProductName(source.getProductName());
        dto.setQuantity(source.getQuantity());
        dto.setAmount(source.getAmount());
        dto.setLedgerId(source.getLedgerId());
        dto.setRemark(source.getRemark());
        return dto;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
