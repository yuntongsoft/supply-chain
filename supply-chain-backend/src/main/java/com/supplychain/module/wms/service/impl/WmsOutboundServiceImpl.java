package com.supplychain.module.wms.service.impl;

import cn.hutool.core.util.IdUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.wms.vo.WmsOutboundAuditVO;
import com.supplychain.module.wms.dto.WmsOutboundItemDTO;
import com.supplychain.module.wms.dto.WmsOutboundOrderDTO;
import com.supplychain.module.wms.vo.WmsOutboundSaveVO;
import com.supplychain.module.wms.entity.WmsOutboundItem;
import com.supplychain.module.wms.entity.WmsOutboundOrder;
import com.supplychain.module.wms.entity.WmsWarehouse;
import com.supplychain.module.wms.mapper.WmsOutboundItemMapper;
import com.supplychain.module.wms.mapper.WmsOutboundOrderMapper;
import com.supplychain.module.wms.service.WmsOutboundService;
import com.supplychain.module.wms.support.StoreWarehouseSupport;
import com.supplychain.module.wms.support.WmsOutboundSupport;
import com.supplychain.module.wms.support.WmsProductSupport;
import com.supplychain.module.wms.support.WmsSourceType;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import com.supplychain.module.wms.vo.WmsOutboundQueryVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 出库单 Service 实现
 * 出库单只负责单据与审批，库存数量一律经 WmsOutboundSupport 转成变动指令，保证流水与账存同源
 *
 * @author supply-chain
 * @since 2026-11-19
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WmsOutboundServiceImpl implements WmsOutboundService {

    /** 出库单号前缀 */
    private static final String OUTBOUND_NO_PREFIX = "OB";

    private final WmsOutboundOrderMapper outboundOrderMapper;
    private final WmsOutboundItemMapper outboundItemMapper;
    private final StoreMapper storeMapper;
    private final PurchaseOrderMapper purchaseOrderMapper;
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    private final StoreWarehouseSupport storeWarehouseSupport;
    private final WmsOutboundSupport outboundSupport;
    private final WmsStoreNameSupport storeNameSupport;
    private final WmsProductSupport productSupport;
    private final SysNotificationService notificationService;

    @Override
    public PageResult<WmsOutboundOrderDTO> pageOutbound(PageParam param, WmsOutboundQueryVO query) {
        Page<WmsOutboundOrder> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<WmsOutboundOrder> wrapper = new LambdaQueryWrapper<WmsOutboundOrder>()
                .eq(query.getStoreId() != null, WmsOutboundOrder::getStoreId, query.getStoreId())
                .eq(hasText(query.getOutboundType()), WmsOutboundOrder::getOutboundType, query.getOutboundType())
                .eq(hasText(query.getStatus()), WmsOutboundOrder::getStatus, query.getStatus())
                // 待审核与驳回的单据没有出库时间，时间筛选落到创建时间，否则这些单子在任何时间区间里都查不出来
                .apply(query.getStartTime() != null, "IFNULL(outbound_time, create_time) >= {0}", query.getStartTime())
                .apply(query.getEndTime() != null, "IFNULL(outbound_time, create_time) <= {0}", query.getEndTime())
                .orderByDesc(WmsOutboundOrder::getCreateTime)
                .orderByDesc(WmsOutboundOrder::getId);
        if (hasText(query.getKeyword())) {
            String keyword = query.getKeyword().trim();
            wrapper.and(q -> q.like(WmsOutboundOrder::getOutboundNo, keyword)
                    .or().like(WmsOutboundOrder::getSourceNo, keyword));
        }

        Page<WmsOutboundOrder> result = outboundOrderMapper.selectPage(page, wrapper);
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(result.getRecords().stream()
                .map(WmsOutboundOrder::getStoreId).distinct().collect(Collectors.toList()));
        List<WmsOutboundOrderDTO> records = result.getRecords().stream()
                .map(order -> toDTO(order, storeNames, Collections.emptyList()))
                .collect(Collectors.toList());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public WmsOutboundOrderDTO detail(Long id, Long storeId) {
        WmsOutboundOrder order = outboundOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("OUTBOUND_NOT_FOUND", "出库单不存在");
        }
        if (storeId != null && !storeId.equals(order.getStoreId())) {
            throw new BusinessException("FORBIDDEN", "无权查看该出库单");
        }
        List<WmsOutboundItem> items = outboundItemMapper.selectList(new LambdaQueryWrapper<WmsOutboundItem>()
                .eq(WmsOutboundItem::getOutboundId, id)
                // 拆分出的批次行是新插入的主键，按 id 排会被其他商品隔开，按商品分组才能让同一明细的批次相邻
                .orderByAsc(WmsOutboundItem::getProductId)
                .orderByAsc(WmsOutboundItem::getId));
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(Collections.singletonList(order.getStoreId()));
        return toDTO(order, storeNames, items);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(WmsOutboundSaveVO saveVO, Long storeId) {
        if (saveVO == null || saveVO.getItems() == null || saveVO.getItems().isEmpty()) {
            throw new BusinessException("PARAM_INVALID", "出库明细不能为空");
        }
        String outboundType = saveVO.getOutboundType();
        outboundSupport.requireInitiable(outboundType);

        Long targetStoreId = storeId != null ? storeId : saveVO.getStoreId();
        if (targetStoreId == null) {
            throw new BusinessException("PARAM_INVALID", "请选择出库门店");
        }
        Store store = storeMapper.selectById(targetStoreId);
        if (store == null) {
            throw new BusinessException("STORE_NOT_FOUND", "门店不存在");
        }

        boolean purchaseReturn = StatusEnum.WmsOutboundType.PURCHASE_RETURN.getValue().equals(outboundType);
        if (purchaseReturn && storeId != null) {
            // 采购退货要按采购明细核对可退量，只允许总部登记；门店端发起会丢掉采购单这条主线
            throw new BusinessException("OUTBOUND_TYPE_INVALID", "采购退货由总部登记，门店请选报损、领用或其他出库");
        }
        PurchaseOrder purchaseOrder = null;
        if (purchaseReturn) {
            if (saveVO.getOrderId() == null) {
                throw new BusinessException("PARAM_INVALID", "采购退货必须关联采购单");
            }
            purchaseOrder = purchaseOrderMapper.selectById(saveVO.getOrderId());
            if (purchaseOrder == null) {
                throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
            }
        }

        WmsWarehouse warehouse = storeWarehouseSupport.ensureWarehouse(targetStoreId);
        List<WmsOutboundItem> items = buildItems(saveVO.getItems(), purchaseReturn, purchaseOrder, warehouse, targetStoreId);
        if (purchaseReturn) {
            // 登记时不排除任何单，把在途的待审核退供一并计入占用，避免多条申请叠加超退
            outboundSupport.requireWithinReturnQuota(0L, items);
        }

        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (WmsOutboundItem item : items) {
            totalQty = totalQty.add(nvl(item.getOutboundQty()));
            totalAmount = totalAmount.add(nvl(item.getAmount()));
        }

        boolean fromStore = storeId != null;
        WmsOutboundOrder order = new WmsOutboundOrder();
        order.setOutboundNo(OUTBOUND_NO_PREFIX + IdUtil.getSnowflakeNextIdStr());
        order.setWarehouseId(warehouse.getId());
        order.setStoreId(targetStoreId);
        order.setOutboundType(outboundType);
        order.setSourceType(fromStore ? WmsSourceType.STORE_SUBMIT : WmsSourceType.MANUAL);
        order.setSourceNo(purchaseOrder != null ? purchaseOrder.getOrderNo() : "");
        order.setOrderId(purchaseOrder != null ? purchaseOrder.getId() : null);
        order.setSupplierId(purchaseOrder != null ? purchaseOrder.getSupplierId() : null);
        order.setSupplierName(purchaseOrder != null ? nullToEmpty(purchaseOrder.getSupplierName()) : "");
        order.setTotalQty(totalQty);
        order.setTotalAmount(totalAmount);
        order.setStatus(StatusEnum.WmsOutboundStatus.PENDING_AUDIT.getValue());
        order.setOperatorId(LoginUserUtil.getOperatorId());
        order.setOperatorName(LoginUserUtil.getOperatorName());
        order.setEvidenceImages(nullToEmpty(saveVO.getEvidenceImages()));
        order.setRemark(nullToEmpty(saveVO.getRemark()));
        outboundOrderMapper.insert(order);

        for (WmsOutboundItem item : items) {
            item.setOutboundId(order.getId());
            outboundItemMapper.insert(item);
        }

        if (fromStore) {
            notificationService.notifyOutboundSubmitted(targetStoreId, store.getStoreName(),
                    order.getOutboundNo(), items.size());
        }
        log.info("[出库登记] outboundNo: {}, storeId: {}, outboundType: {}, itemCount: {}",
                order.getOutboundNo(), targetStoreId, outboundType, items.size());
        return order.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void audit(Long id, WmsOutboundAuditVO auditVO) {
        if (auditVO == null || auditVO.getPass() == null) {
            throw new BusinessException("PARAM_INVALID", "请选择审核结果");
        }
        boolean pass = Boolean.TRUE.equals(auditVO.getPass());
        String auditRemark = nullToEmpty(auditVO.getAuditRemark());
        if (!pass && auditRemark.isBlank()) {
            throw new BusinessException("PARAM_INVALID", "驳回时必须填写审核意见");
        }

        WmsOutboundOrder order = outboundOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("OUTBOUND_NOT_FOUND", "出库单不存在");
        }
        if (!StatusEnum.WmsOutboundStatus.PENDING_AUDIT.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "该出库单已不在待审核状态，请刷新后查看");
        }

        LocalDateTime now = LocalDateTime.now();
        Long auditorId = LoginUserUtil.getOperatorId();
        String auditorName = LoginUserUtil.getOperatorName();
        if (pass) {
            List<WmsOutboundItem> items = outboundItemMapper.selectList(new LambdaQueryWrapper<WmsOutboundItem>()
                    .eq(WmsOutboundItem::getOutboundId, id)
                    .orderByAsc(WmsOutboundItem::getProductId));
            if (items.isEmpty()) {
                throw new BusinessException("OUTBOUND_ITEM_MISSING", "出库单没有明细，不能出库");
            }
            if (StatusEnum.WmsOutboundType.PURCHASE_RETURN.getValue().equals(order.getOutboundType())) {
                // 审核放行前重算额度：排除本单后仍有余量才允许出库，防止多张在途申请叠加超退
                outboundSupport.requireWithinReturnQuota(id, items);
            }
            order.setOutboundTime(now);
            // 扣减与状态推进同事务，任一行库存不足整笔回滚，单据留在待审核
            outboundSupport.deduct(order, items, auditorId, auditorName);
        }

        int rows = outboundOrderMapper.update(null, new LambdaUpdateWrapper<WmsOutboundOrder>()
                .eq(WmsOutboundOrder::getId, id)
                .eq(WmsOutboundOrder::getStatus, StatusEnum.WmsOutboundStatus.PENDING_AUDIT.getValue())
                .set(WmsOutboundOrder::getStatus, pass
                        ? StatusEnum.WmsOutboundStatus.OUTBOUND.getValue()
                        : StatusEnum.WmsOutboundStatus.REJECTED.getValue())
                .set(pass, WmsOutboundOrder::getOutboundTime, now)
                .set(WmsOutboundOrder::getAuditId, auditorId)
                .set(WmsOutboundOrder::getAuditName, auditorName)
                .set(WmsOutboundOrder::getAuditTime, now)
                .set(WmsOutboundOrder::getAuditRemark, auditRemark)
                .set(WmsOutboundOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "出库单状态已变更，本次审核未生效");
        }

        if (order.getStoreId() != null && WmsSourceType.STORE_SUBMIT.equals(order.getSourceType())) {
            if (pass) {
                notificationService.notifyOutboundApproved(order.getStoreId(), order.getOutboundNo());
            } else {
                notificationService.notifyOutboundRejected(order.getStoreId(), order.getOutboundNo(), auditRemark);
            }
        }
        log.info("[出库审核] outboundNo: {}, pass: {}, auditor: {}", order.getOutboundNo(), pass, auditorName);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id, Long storeId) {
        WmsOutboundOrder order = outboundOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("OUTBOUND_NOT_FOUND", "出库单不存在");
        }
        if (storeId != null && !storeId.equals(order.getStoreId())) {
            throw new BusinessException("FORBIDDEN", "无权操作该出库单");
        }
        // 调拨凭证的状态跟着调拨单走，任何状态都不接受单据级作废
        if (WmsSourceType.TRANSFER.equals(order.getSourceType())) {
            throw new BusinessException("OUTBOUND_TRANSFER_LOCKED", "调拨出库随调拨单入账，不支持单据作废，差异走盘点处理");
        }
        boolean pendingAudit = StatusEnum.WmsOutboundStatus.PENDING_AUDIT.getValue().equals(order.getStatus());
        boolean outbound = StatusEnum.WmsOutboundStatus.OUTBOUND.getValue().equals(order.getStatus());
        if (!pendingAudit && !outbound) {
            throw new BusinessException("INVALID_STATUS", "只有待审核或已出库的出库单可以作废，已驳回或已作废单据请刷新后查看");
        }

        LocalDateTime now = LocalDateTime.now();
        Long operatorId = LoginUserUtil.getOperatorId();
        String operatorName = LoginUserUtil.getOperatorName();
        if (outbound) {
            if (storeId != null) {
                throw new BusinessException("FORBIDDEN", "已出库单据需由总部作废，门店仅可撤回待审核申请");
            }
            List<WmsOutboundItem> items = outboundItemMapper.selectList(new LambdaQueryWrapper<WmsOutboundItem>()
                    .eq(WmsOutboundItem::getOutboundId, id)
                    .orderByAsc(WmsOutboundItem::getProductId));
            if (items.isEmpty()) {
                throw new BusinessException("OUTBOUND_ITEM_MISSING", "出库单没有明细，不能作废冲销");
            }
            outboundSupport.reverse(order, items, operatorId, operatorName, now);
        }

        int rows = outboundOrderMapper.update(null, new LambdaUpdateWrapper<WmsOutboundOrder>()
                .eq(WmsOutboundOrder::getId, id)
                .in(WmsOutboundOrder::getStatus,
                        StatusEnum.WmsOutboundStatus.PENDING_AUDIT.getValue(),
                        StatusEnum.WmsOutboundStatus.OUTBOUND.getValue())
                .set(WmsOutboundOrder::getStatus, StatusEnum.WmsOutboundStatus.CANCELLED.getValue())
                .set(WmsOutboundOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "出库单状态已变更，请刷新后重试");
        }

        // 门店自己撤回无需通知，总部代作废才告知门店结果
        if (storeId == null && WmsSourceType.STORE_SUBMIT.equals(order.getSourceType())) {
            notificationService.notifyOutboundCancelled(order.getStoreId(), order.getOutboundNo());
        }
        log.info("[出库作废] outboundNo: {}, status: {}, reversed: {}, operator: {}",
                order.getOutboundNo(), order.getStatus(), outbound, operatorName);
    }

    @Override
    public boolean canAccessEvidence(Long orderId, Long fileId, Long storeId) {
        if (orderId == null || fileId == null || storeId == null) {
            return false;
        }
        WmsOutboundOrder order = outboundOrderMapper.selectOne(new LambdaQueryWrapper<WmsOutboundOrder>()
                .select(WmsOutboundOrder::getEvidenceImages)
                .eq(WmsOutboundOrder::getId, orderId)
                .eq(WmsOutboundOrder::getStoreId, storeId));
        return order != null && containsFileId(order.getEvidenceImages(), String.valueOf(fileId));
    }

    /**
     * 凭证字段是文件ID的JSON数组，LIKE 命中还要按元素精确比对，防止 12 匹配到 112
     */
    private boolean containsFileId(String json, String target) {
        if (!hasText(json)) {
            return false;
        }
        try {
            for (Object value : JSONUtil.parseArray(json)) {
                if (target.equals(String.valueOf(value))) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            return json.trim().equals(target);
        }
    }

    /**
     * 按商品资料与采购明细生成出库明细快照，单价按「采购单价 → 入参单价 → 最近入库价 → 参考成本」取值
     */
    private List<WmsOutboundItem> buildItems(List<WmsOutboundSaveVO.Item> sourceItems, boolean purchaseReturn,
                                             PurchaseOrder purchaseOrder, WmsWarehouse warehouse, Long storeId) {
        List<Long> productIds = new ArrayList<>(sourceItems.size());
        for (WmsOutboundSaveVO.Item source : sourceItems) {
            if (source.getProductId() == null) {
                throw new BusinessException("OUTBOUND_ITEM_MISSING", "出库明细缺少商品");
            }
            if (nvl(source.getOutboundQty()).signum() <= 0) {
                throw new BusinessException("PARAM_INVALID", "出库数量必须大于 0");
            }
            productIds.add(source.getProductId());
        }
        // 退供额度按行核对，同商品拆成多行会各自与额度比对，合计就能超退
        Map<Long, Product> productMap = productSupport.requireProducts(productIds, "同一商品不能重复登记，请合并出库数量");

        List<WmsOutboundItem> items = new ArrayList<>(sourceItems.size());
        for (WmsOutboundSaveVO.Item source : sourceItems) {
            Product product = productMap.get(source.getProductId());
            WmsOutboundItem item = new WmsOutboundItem();
            item.setProductId(product.getId());
            item.setProductCode(nullToEmpty(product.getProductCode()));
            item.setProductName(nullToEmpty(product.getProductName()));
            item.setSpecification(nullToEmpty(product.getSpecification()));
            item.setUnit(nullToEmpty(product.getUnit()));
            item.setOutboundQty(DecimalScale.quantity(source.getOutboundQty()));
            item.setRemark(nullToEmpty(source.getRemark()));

            BigDecimal orderItemPrice = null;
            if (purchaseReturn) {
                PurchaseOrderItem orderItem = requireOrderItem(source.getOrderItemId(), purchaseOrder, storeId);
                item.setOrderItemId(orderItem.getId());
                orderItemPrice = orderItem.getUnitPrice();
            }
            BigDecimal unitPrice = orderItemPrice != null ? orderItemPrice : source.getUnitPrice();
            if (unitPrice == null) {
                unitPrice = productSupport.latestUnitPrice(warehouse.getId(), product.getId());
            }
            if (unitPrice == null) {
                unitPrice = product.getReferencePrice();
            }
            item.setUnitPrice(DecimalScale.price(unitPrice));
            item.setAmount(unitPrice == null ? BigDecimal.ZERO
                    : DecimalScale.subtotal(unitPrice, item.getOutboundQty()));
            items.add(item);
        }
        return items;
    }

    /**
     * 退供明细必须落在所选采购单与本门店的采购明细上
     */
    private PurchaseOrderItem requireOrderItem(Long orderItemId, PurchaseOrder purchaseOrder, Long storeId) {
        if (orderItemId == null) {
            throw new BusinessException("ORDER_ITEM_MISSING", "采购退货必须关联采购单明细");
        }
        PurchaseOrderItem orderItem = purchaseOrderItemMapper.selectById(orderItemId);
        if (orderItem == null || !Objects.equals(orderItem.getOrderId(), purchaseOrder.getId())) {
            throw new BusinessException("ORDER_ITEM_INVALID", "采购单明细与所选采购单不匹配");
        }
        if (!Objects.equals(orderItem.getStoreId(), storeId)) {
            throw new BusinessException("ORDER_ITEM_INVALID",
                    String.format("采购单明细不属于门店[%s]，请核对退货门店", storeId));
        }
        return orderItem;
    }

    private WmsOutboundOrderDTO toDTO(WmsOutboundOrder order, Map<Long, String> storeNames, List<WmsOutboundItem> items) {
        WmsOutboundOrderDTO dto = new WmsOutboundOrderDTO();
        dto.setId(order.getId());
        dto.setOutboundNo(order.getOutboundNo());
        dto.setWarehouseId(order.getWarehouseId());
        dto.setStoreId(order.getStoreId());
        dto.setStoreName(storeNames.get(order.getStoreId()));
        dto.setOutboundType(order.getOutboundType());
        dto.setSourceType(order.getSourceType());
        dto.setSourceNo(order.getSourceNo());
        dto.setOrderId(order.getOrderId());
        dto.setSupplierId(order.getSupplierId());
        dto.setSupplierName(order.getSupplierName());
        dto.setTotalQty(order.getTotalQty());
        dto.setTotalAmount(order.getTotalAmount());
        dto.setOutboundTime(order.getOutboundTime());
        dto.setStatus(order.getStatus());
        dto.setCreateTime(order.getCreateTime());
        dto.setOperatorName(order.getOperatorName());
        dto.setAuditName(order.getAuditName());
        dto.setAuditTime(order.getAuditTime());
        dto.setAuditRemark(order.getAuditRemark());
        dto.setEvidenceImages(order.getEvidenceImages());
        dto.setRemark(order.getRemark());
        dto.setItems(items.stream().map(this::toItemDTO).collect(Collectors.toList()));
        return dto;
    }

    private WmsOutboundItemDTO toItemDTO(WmsOutboundItem source) {
        WmsOutboundItemDTO dto = new WmsOutboundItemDTO();
        dto.setId(source.getId());
        dto.setOrderItemId(source.getOrderItemId());
        dto.setProductId(source.getProductId());
        dto.setProductCode(source.getProductCode());
        dto.setProductName(source.getProductName());
        dto.setSpecification(source.getSpecification());
        dto.setUnit(source.getUnit());
        dto.setBatchNo(source.getBatchNo());
        dto.setExpiryDate(source.getExpiryDate());
        dto.setOutboundQty(source.getOutboundQty());
        dto.setUnitPrice(source.getUnitPrice());
        dto.setAmount(source.getAmount());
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
