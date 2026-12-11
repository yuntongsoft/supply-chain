package com.supplychain.module.purchase.support;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.purchase.dto.ManualPurchaseCandidateDTO;
import com.supplychain.module.purchase.dto.ManualPurchaseRequestDTO;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 总部直接采购：从已审核要货单带出需求建单，经审核后才进入现有履约链
 *
 * @author supply-chain
 * @since 2026-12-08
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ManualPurchaseSupport {

    /**
     * 可直接作废的状态：待审核相当于制单人撤回自己刚提交的单，待配送与待配货都还没有发货
     */
    private static final List<String> VOIDABLE_STATUS = List.of(
            StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue(),
            StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue(),
            StatusEnum.PurchaseOrderStatus.PICKING.getValue());

    private final PurchaseOrderMapper purchaseOrderMapper;
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    private final DemandAggregateItemMapper demandAggregateItemMapper;
    private final StoreMapper storeMapper;
    private final SupplierMapper supplierMapper;
    private final SysNotificationService sysNotificationService;
    private final PurchaseOrderCreationSupport creationSupport;
    private final LedgerSupport ledgerSupport;
    private final DistributedLock distributedLock;
    private final TransactionTemplate transactionTemplate;

    /**
     * 可直接采购的要货单：整单需求都已买满或已进询价流程的单不在返回列表里
     *
     * @return 要货单下拉项
     */
    public List<ManualPurchaseRequestDTO> requestOptions() {
        return demandAggregateItemMapper.selectManualRequests();
    }

    /**
     * 直接采购候选行：所选要货单里该供应商可供、仍有剩余的需求
     *
     * @param requestIds 要货单ID列表，建单时必传
     * @param supplierId 供应商ID
     * @param orderId    编辑中的采购单ID，建单传 null
     * @return 候选明细，入参不足以界定范围时返回空列表
     */
    public List<ManualPurchaseCandidateDTO> candidates(List<Long> requestIds, Long supplierId, Long orderId) {
        if (supplierId == null || (orderId == null && (requestIds == null || requestIds.isEmpty()))) {
            return Collections.emptyList();
        }
        return demandAggregateItemMapper.selectManualCandidates(requestIds, supplierId, orderId);
    }

    /**
     * 待审核单的编辑回显：本单已占的行连同自己占掉的余量一起返回，再附上同批要货单里尚可采购的需求
     *
     * @param orderId 采购单ID
     * @return 明细行
     */
    public List<ManualPurchaseCandidateDTO> orderRows(Long orderId) {
        PurchaseOrder order = editableOrder(orderId);
        List<Long> aggItemIds = orderItems(orderId).stream()
                .map(PurchaseOrderItem::getAggItemId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (aggItemIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> requestIds = demandAggregateItemMapper.selectBatchIds(aggItemIds).stream()
                .map(DemandAggregateItem::getRequestId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        return demandAggregateItemMapper.selectManualCandidates(requestIds, order.getSupplierId(), orderId);
    }

    /**
     * 新建采购单：先占住需求数量再落单，任一行剩余需求不足整笔回滚，单据停在待审核
     * <p>
     * 锁按本次涉及的需求行组合取，同一批重复点击互斥，不同批互不影响；
     * 建单时不写履约记录也不通知供应商，供应商只能看到审核通过的单
     * </p>
     *
     * @param vo 建单入参
     * @return 新建采购单ID
     */
    public Long create(ManualPurchaseOrderVO vo) {
        List<Long> aggItemIds = demandIdsOf(vo);
        return distributedLock.executeWithLock(demandLockKey(aggItemIds), "采购单正在创建，请稍后重试",
                () -> transactionTemplate.execute(status -> doCreate(vo, aggItemIds)));
    }

    /**
     * 编辑待审核单：先退回本单旧占用，再按新行重新占用，最后整单换明细
     * <p>
     * 退旧占新不能反：改小数量或删行都要先把量还给需求，否则校验会把自己占的那部分当成别人买走的；
     * 锁键取旧行与新行的并集，让同一批需求上的建单与改单互斥
     * </p>
     *
     * @param id 采购单ID
     * @param vo 与建单同形制的入参
     */
    public void update(Long id, ManualPurchaseOrderVO vo) {
        List<Long> aggItemIds = demandIdsOf(vo);
        List<Long> lockedIds = new ArrayList<>(aggItemIds);
        orderItems(id).stream()
                .map(PurchaseOrderItem::getAggItemId)
                .filter(Objects::nonNull)
                .forEach(lockedIds::add);
        distributedLock.executeWithLock(demandLockKey(lockedIds), "采购单需求正在调整，请稍后重试",
                () -> transactionTemplate.execute(status -> {
                    doUpdate(id, vo, aggItemIds);
                    return null;
                }));
    }

    private Long doCreate(ManualPurchaseOrderVO vo, List<Long> aggItemIds) {
        Supplier supplier = validateSupplier(vo.getSupplierId());
        Map<Long, DemandAggregateItem> aggItemMap = loadAggItems(aggItemIds);
        Map<Long, Store> storeMap = loadStores(aggItemMap);
        Map<Long, BigDecimal> subtotalByAggItem = new HashMap<>();
        BigDecimal totalAmount = occupyRows(vo.getItems(), aggItemMap, storeMap, subtotalByAggItem);

        PurchaseOrder order = new PurchaseOrder();
        order.setOrderNo("PO" + IdUtil.fastSimpleUUID().substring(0, 16).toUpperCase());
        order.setSupplierId(supplier.getId());
        order.setSupplierName(supplier.getSupplierName());
        order.setStatus(StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue());
        order.setTotalAmount(totalAmount);
        order.setDeliveryTime(vo.getDeliveryTime());
        order.setRemark(vo.getRemark());
        order.setDeliveryMode(0);
        order.setCrossDock(0);
        order.setOperatorId(LoginUserUtil.getOperatorId());
        order.setOperatorName(LoginUserUtil.getOperatorName());
        purchaseOrderMapper.insert(order);

        insertItems(order.getId(), vo.getItems(), aggItemMap, storeMap, subtotalByAggItem);

        log.info("[直接采购建单] orderNo: {}, 供应商: {}, 明细数: {}, 总金额: {}, 制单人: {}",
                order.getOrderNo(), order.getSupplierName(), vo.getItems().size(), totalAmount,
                order.getOperatorName());
        return order.getId();
    }

    private void doUpdate(Long id, ManualPurchaseOrderVO vo, List<Long> aggItemIds) {
        PurchaseOrder order = purchaseOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("PURCHASE_ORDER_NOT_FOUND", "采购单不存在");
        }
        // 待审核只有人工新建的直采单会落：询价定标生成的单直接进待配送，改价走询价那条链路
        if (!StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "只有待审核的采购单可以编辑，该单已进入履约或已终止");
        }

        Supplier supplier = validateSupplier(vo.getSupplierId());
        releaseOccupation(id);
        purchaseOrderItemMapper.delete(new LambdaQueryWrapper<PurchaseOrderItem>()
                .eq(PurchaseOrderItem::getOrderId, id));

        Map<Long, DemandAggregateItem> aggItemMap = loadAggItems(aggItemIds);
        Map<Long, Store> storeMap = loadStores(aggItemMap);
        Map<Long, BigDecimal> subtotalByAggItem = new HashMap<>();
        BigDecimal totalAmount = occupyRows(vo.getItems(), aggItemMap, storeMap, subtotalByAggItem);

        LocalDateTime now = LocalDateTime.now();
        purchaseOrderMapper.update(null, new LambdaUpdateWrapper<PurchaseOrder>()
                .eq(PurchaseOrder::getId, id)
                .set(PurchaseOrder::getSupplierId, supplier.getId())
                .set(PurchaseOrder::getSupplierName, supplier.getSupplierName())
                .set(PurchaseOrder::getTotalAmount, totalAmount)
                .set(PurchaseOrder::getDeliveryTime, vo.getDeliveryTime())
                .set(PurchaseOrder::getRemark, vo.getRemark())
                .set(PurchaseOrder::getUpdateTime, now));

        insertItems(id, vo.getItems(), aggItemMap, storeMap, subtotalByAggItem);

        log.info("[直接采购改单] orderNo: {}, 供应商: {} → {}, 明细数: {}, 总金额: {}", order.getOrderNo(),
                order.getSupplierName(), supplier.getSupplierName(), vo.getItems().size(), totalAmount);
    }

    /**
     * 审核采购单：通过才补上履约记录并通知供应商配货，驳回则把占用的需求退回
     *
     * @param id 采购单ID
     * @param vo 审核入参
     */
    @Transactional(rollbackFor = Exception.class)
    public void audit(Long id, PurchaseOrderAuditVO vo) {
        if (vo == null || vo.getPass() == null) {
            throw new BusinessException("PARAM_INVALID", "请选择审核结果");
        }
        boolean pass = Boolean.TRUE.equals(vo.getPass());
        String auditRemark = vo.getAuditRemark() == null ? "" : vo.getAuditRemark().trim();
        if (!pass && auditRemark.isEmpty()) {
            throw new BusinessException("PARAM_INVALID", "驳回时必须填写审核意见");
        }

        PurchaseOrder order = purchaseOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("PURCHASE_ORDER_NOT_FOUND", "采购单不存在");
        }
        if (!StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "该采购单已不在待审核状态，请刷新后查看");
        }

        LocalDateTime now = LocalDateTime.now();
        int rows = purchaseOrderMapper.update(null, new LambdaUpdateWrapper<PurchaseOrder>()
                .eq(PurchaseOrder::getId, id)
                .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue())
                .set(PurchaseOrder::getStatus, pass
                        ? StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue()
                        : StatusEnum.PurchaseOrderStatus.REJECTED.getValue())
                .set(PurchaseOrder::getAuditId, LoginUserUtil.getOperatorId())
                .set(PurchaseOrder::getAuditName, LoginUserUtil.getOperatorName())
                .set(PurchaseOrder::getAuditTime, now)
                .set(PurchaseOrder::getAuditRemark, auditRemark)
                .set(PurchaseOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "采购单状态已变更，本次审核未生效");
        }

        if (pass) {
            creationSupport.createFulfillmentRecord(id);
            sysNotificationService.notifyPoCreated(order.getSupplierId(), order.getOrderNo());
        } else {
            releaseOccupation(id);
        }

        log.info("[直接采购审核] orderNo: {}, pass: {}, 审核人: {}", order.getOrderNo(), pass,
                LoginUserUtil.getOperatorName());
    }

    /**
     * 作废采购单：仅限人工新建、尚未发货的单据，作废后释放它占用的需求数量
     * <p>
     * 询价定标生成的采购单不在这里作废：它那侧的报价状态、询价状态与已分配量要一起回退，
     * 属于另一条链路，本期不提供
     * </p>
     *
     * @param id 采购单ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void voidOrder(Long id) {
        PurchaseOrder order = purchaseOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("PURCHASE_ORDER_NOT_FOUND", "采购单不存在");
        }
        if (order.getInquiryId() != null) {
            throw new BusinessException("OPERATION_NOT_ALLOWED",
                    "询价定标生成的采购单不支持作废，请改用异常处理登记履约问题");
        }
        if (!VOIDABLE_STATUS.contains(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS",
                    "只有待审核、待配送、待配货的采购单可以作废，供应商已发货请先走异常处理");
        }

        LocalDateTime now = LocalDateTime.now();
        int rows = purchaseOrderMapper.update(null, new LambdaUpdateWrapper<PurchaseOrder>()
                .in(PurchaseOrder::getStatus, VOIDABLE_STATUS)
                .isNull(PurchaseOrder::getInquiryId)
                .eq(PurchaseOrder::getId, id)
                .set(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.VOIDED.getValue())
                .set(PurchaseOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "采购单状态已变更，本次作废未生效");
        }

        releaseOccupation(id);
        // 审核通过的单已经登过下单承诺，作废要按行写反向分录，否则台账里的承诺额永远含着这张废单
        ledgerSupport.listForwardByOrder(id, StatusEnum.LedgerEntryType.PURCHASE_ORDER.getValue())
                .forEach(entry -> ledgerSupport.reverse(entry.getId(), LoginUserUtil.getOperatorId(),
                        LoginUserUtil.getOperatorName(), "采购单作废，冲回下单承诺"));
        log.info("[直接采购作废] orderNo: {}, 操作人: {}", order.getOrderNo(), LoginUserUtil.getOperatorName());
    }

    /**
     * 逐行校验剩余需求并占用，同时算好小计；占不动或需求已进询价都整笔回滚，不留下半张单
     *
     * @return 明细合计金额
     */
    private BigDecimal occupyRows(List<ManualPurchaseOrderVO.Item> rows,
                                 Map<Long, DemandAggregateItem> aggItemMap,
                                 Map<Long, Store> storeMap,
                                 Map<Long, BigDecimal> subtotalByAggItem) {
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (ManualPurchaseOrderVO.Item row : rows) {
            DemandAggregateItem agg = aggItemMap.get(row.getAggItemId());
            if (agg == null) {
                throw new BusinessException("AGG_ITEM_NOT_FOUND", "需求明细不存在或已被删除，请刷新后重试");
            }
            if (agg.getStoreId() == null || !storeMap.containsKey(agg.getStoreId())) {
                throw new BusinessException("AGG_ITEM_STORE_MISSING",
                        "商品「" + agg.getProductName() + "」的需求没有关联门店，无法直接采购");
            }
            if (StatusEnum.DemandAggregateStatus.INQUIRED.getValue().equals(agg.getInquiryStatus())) {
                throw new BusinessException("AGG_ITEM_INQUIRED",
                        "商品「" + agg.getProductName() + "」的需求已进入询价流程，请删掉该行再保存");
            }
            BigDecimal remaining = agg.remainingQuantity();
            if (row.getQuantity().compareTo(remaining) > 0) {
                throw new BusinessException("REMAINING_DEMAND_NOT_ENOUGH",
                        "商品「" + agg.getProductName() + "」剩余需求 " + remaining.toPlainString()
                                + "，本次填写 " + row.getQuantity().toPlainString() + " 超出");
            }
            if (demandAggregateItemMapper.occupy(agg.getId(), row.getQuantity()) == 0) {
                throw new BusinessException("REMAINING_DEMAND_NOT_ENOUGH",
                        "商品「" + agg.getProductName() + "」的剩余需求刚被占用，请刷新后重试");
            }

            BigDecimal subtotal = DecimalScale.subtotal(row.getUnitPrice(), row.getQuantity());
            subtotalByAggItem.put(agg.getId(), subtotal);
            totalAmount = totalAmount.add(subtotal);
        }
        return totalAmount;
    }

    private void insertItems(Long orderId, List<ManualPurchaseOrderVO.Item> rows,
                             Map<Long, DemandAggregateItem> aggItemMap,
                             Map<Long, Store> storeMap,
                             Map<Long, BigDecimal> subtotalByAggItem) {
        for (ManualPurchaseOrderVO.Item row : rows) {
            DemandAggregateItem agg = aggItemMap.get(row.getAggItemId());
            Store store = storeMap.get(agg.getStoreId());
            PurchaseOrderItem item = new PurchaseOrderItem();
            item.setOrderId(orderId);
            item.setAggItemId(agg.getId());
            item.setStoreId(agg.getStoreId());
            item.setStoreName(PurchaseOrderCreationSupport.preferText(agg.getStoreName(), store.getStoreName()));
            item.setStoreAddress(store.getAddress());
            item.setProductId(agg.getProductId());
            item.setProductName(agg.getProductName());
            item.setProductCode(agg.getProductCode());
            item.setSpecification(agg.getSpecification());
            item.setUnit(agg.getUnit());
            item.setQuantity(row.getQuantity());
            item.setUnitPrice(DecimalScale.price(row.getUnitPrice()));
            item.setSubtotal(subtotalByAggItem.get(row.getAggItemId()));
            item.setPickingStatus(StatusEnum.PickingStatus.UNPICKED.getValue());
            item.setPickedQuantity(BigDecimal.ZERO);
            purchaseOrderItemMapper.insert(item);
        }
    }

    private Map<Long, DemandAggregateItem> loadAggItems(List<Long> aggItemIds) {
        return demandAggregateItemMapper.selectBatchIds(aggItemIds).stream()
                .collect(Collectors.toMap(DemandAggregateItem::getId, item -> item, (a, b) -> a));
    }

    private Map<Long, Store> loadStores(Map<Long, DemandAggregateItem> aggItemMap) {
        Set<Long> storeIds = aggItemMap.values().stream()
                .map(DemandAggregateItem::getStoreId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return storeIds.isEmpty() ? Collections.emptyMap()
                : storeMapper.selectBatchIds(storeIds).stream()
                        .collect(Collectors.toMap(Store::getId, store -> store, (a, b) -> a));
    }

    private List<Long> demandIdsOf(ManualPurchaseOrderVO vo) {
        List<Long> aggItemIds = vo.getItems().stream()
                .map(ManualPurchaseOrderVO.Item::getAggItemId)
                .distinct()
                .collect(Collectors.toList());
        if (aggItemIds.size() != vo.getItems().size()) {
            throw new BusinessException("PARAM_INVALID", "同一条需求不能重复填写");
        }
        return aggItemIds;
    }

    /**
     * 锁键是这批需求的集合形式：先排重再排序，否则改单时旧行与新行重叠会拼出 501,502,502，
     * 和建单时同一批需求的 501,502 变成两把锁，互斥就失效了
     */
    private static String demandLockKey(Collection<Long> aggItemIds) {
        return "purchase_order:manual_demand:" + aggItemIds.stream().distinct().sorted()
                .map(String::valueOf).collect(Collectors.joining(","));
    }

    private PurchaseOrder editableOrder(Long orderId) {
        PurchaseOrder order = purchaseOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException("PURCHASE_ORDER_NOT_FOUND", "采购单不存在");
        }
        if (!StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "只有待审核的采购单可以编辑");
        }
        return order;
    }

    /**
     * 退回该单占用的需求数量，只处理带 agg_item_id 的明细，询价链路生成的明细没有这个引用
     */
    private void releaseOccupation(Long orderId) {
        List<PurchaseOrderItem> items = orderItems(orderId);
        for (PurchaseOrderItem item : items) {
            if (nz(item.getQuantity()).signum() > 0 && item.getAggItemId() != null) {
                demandAggregateItemMapper.release(item.getAggItemId(), item.getQuantity());
            }
        }
        log.info("[直接采购] 释放需求占用 {} 行，采购单ID: {}", items.size(), orderId);
    }

    private List<PurchaseOrderItem> orderItems(Long orderId) {
        return purchaseOrderItemMapper.selectList(new LambdaQueryWrapper<PurchaseOrderItem>()
                .eq(PurchaseOrderItem::getOrderId, orderId)
                .isNotNull(PurchaseOrderItem::getAggItemId));
    }

    private Supplier validateSupplier(Long supplierId) {
        Supplier supplier = supplierMapper.selectById(supplierId);
        if (supplier == null) {
            throw new BusinessException("SUPPLIER_NOT_FOUND", "供应商不存在");
        }
        if (StatusEnum.CommontStatus.DISABLED.getValue().equals(supplier.getStatus())) {
            throw new BusinessException("SUPPLIER_DISABLED", "供应商「" + supplier.getSupplierName() + "」已停用，不能采购");
        }
        if (!StatusEnum.AuditStatus.APPROVED.getValue().equals(supplier.getAuditStatus())) {
            throw new BusinessException("SUPPLIER_NOT_APPROVED",
                    "供应商「" + supplier.getSupplierName() + "」尚未审核通过，不能采购");
        }
        return supplier;
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
