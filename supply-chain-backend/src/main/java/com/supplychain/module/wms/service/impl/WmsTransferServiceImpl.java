package com.supplychain.module.wms.service.impl;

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
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.wms.dto.WmsTransferItemDTO;
import com.supplychain.module.wms.dto.WmsTransferOrderDTO;
import com.supplychain.module.wms.dto.WmsTransferStoreOptionDTO;
import com.supplychain.module.wms.entity.WmsInboundOrder;
import com.supplychain.module.wms.entity.WmsTransferItem;
import com.supplychain.module.wms.entity.WmsTransferOrder;
import com.supplychain.module.wms.entity.WmsWarehouse;
import com.supplychain.module.wms.mapper.WmsInboundOrderMapper;
import com.supplychain.module.wms.mapper.WmsTransferItemMapper;
import com.supplychain.module.wms.mapper.WmsTransferOrderMapper;
import com.supplychain.module.wms.service.WmsTransferService;
import com.supplychain.module.wms.support.StoreWarehouseSupport;
import com.supplychain.module.wms.support.WmsProductSupport;
import com.supplychain.module.wms.support.WmsSourceType;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import com.supplychain.module.wms.support.WmsTransferSupport;
import com.supplychain.module.wms.vo.WmsTransferAuditVO;
import com.supplychain.module.wms.vo.WmsTransferQueryVO;
import com.supplychain.module.wms.vo.WmsTransferReceiveVO;
import com.supplychain.module.wms.vo.WmsTransferSaveVO;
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
import java.util.stream.Collectors;

/**
 * 门店调拨 Service 实现
 * 调拨单负责单据与审批，两侧库存变动与凭证生成一律经 WmsTransferSupport 收口
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WmsTransferServiceImpl implements WmsTransferService {

    private final WmsTransferOrderMapper transferOrderMapper;
    private final WmsTransferItemMapper transferItemMapper;
    private final WmsInboundOrderMapper inboundOrderMapper;
    private final StoreMapper storeMapper;
    private final StoreWarehouseSupport storeWarehouseSupport;
    private final WmsTransferSupport transferSupport;
    private final WmsStoreNameSupport storeNameSupport;
    private final WmsProductSupport productSupport;
    private final SysNotificationService notificationService;

    @Override
    public PageResult<WmsTransferOrderDTO> pageTransfer(PageParam param, WmsTransferQueryVO query,
                                                        Long scopeStoreId) {
        Page<WmsTransferOrder> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<WmsTransferOrder> wrapper = new LambdaQueryWrapper<WmsTransferOrder>()
                .eq(query.getFromStoreId() != null, WmsTransferOrder::getFromStoreId, query.getFromStoreId())
                .eq(query.getToStoreId() != null, WmsTransferOrder::getToStoreId, query.getToStoreId())
                .eq(hasText(query.getTransferType()), WmsTransferOrder::getTransferType, query.getTransferType())
                .eq(hasText(query.getStatus()), WmsTransferOrder::getStatus, query.getStatus())
                // 待审核与驳回的单据没有审核时间，时间筛选落到创建时间，否则这些单子在任何时间区间里都查不出来
                .apply(query.getStartTime() != null, "IFNULL(transfer_time, create_time) >= {0}", query.getStartTime())
                .apply(query.getEndTime() != null, "IFNULL(transfer_time, create_time) <= {0}", query.getEndTime())
                .orderByDesc(WmsTransferOrder::getCreateTime)
                .orderByDesc(WmsTransferOrder::getId);
        if (scopeStoreId != null) {
            // 门店既可能是调出方也可能是调入方，两侧都要能看到
            wrapper.and(q -> q.eq(WmsTransferOrder::getFromStoreId, scopeStoreId)
                    .or().eq(WmsTransferOrder::getToStoreId, scopeStoreId));
        }
        if (hasText(query.getKeyword())) {
            wrapper.like(WmsTransferOrder::getTransferNo, query.getKeyword().trim());
        }

        Page<WmsTransferOrder> result = transferOrderMapper.selectPage(page, wrapper);
        List<Long> storeIds = new ArrayList<>();
        result.getRecords().forEach(order -> {
            storeIds.add(order.getFromStoreId());
            storeIds.add(order.getToStoreId());
        });
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(storeIds);
        List<WmsTransferOrderDTO> records = result.getRecords().stream()
                .map(order -> toDTO(order, storeNames, Collections.emptyList()))
                .collect(Collectors.toList());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public WmsTransferOrderDTO detail(Long id, Long storeId) {
        WmsTransferOrder order = transferOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("TRANSFER_NOT_FOUND", "调拨单不存在");
        }
        if (storeId != null && !storeId.equals(order.getFromStoreId()) && !storeId.equals(order.getToStoreId())) {
            throw new BusinessException("FORBIDDEN", "无权查看该调拨单");
        }
        List<WmsTransferItem> items = transferItemMapper.selectList(new LambdaQueryWrapper<WmsTransferItem>()
                .eq(WmsTransferItem::getTransferId, id)
                .orderByAsc(WmsTransferItem::getId));
        Map<Long, String> storeNames =
                storeNameSupport.loadStoreNames(List.of(order.getFromStoreId(), order.getToStoreId()));
        return toDTO(order, storeNames, items);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(WmsTransferSaveVO saveVO, Long fromStoreId) {
        if (saveVO == null || saveVO.getItems() == null || saveVO.getItems().isEmpty()) {
            throw new BusinessException("PARAM_INVALID", "调拨明细不能为空");
        }
        transferSupport.requireInitiable(saveVO.getTransferType());

        Long targetFromStoreId = fromStoreId != null ? fromStoreId : saveVO.getFromStoreId();
        Long targetToStoreId = saveVO.getToStoreId();
        if (targetFromStoreId == null) {
            throw new BusinessException("PARAM_INVALID", "请选择调出门店");
        }
        if (targetToStoreId == null) {
            throw new BusinessException("PARAM_INVALID", "请选择调入门店");
        }
        if (targetFromStoreId.equals(targetToStoreId)) {
            throw new BusinessException("PARAM_INVALID", "调入与调出门店不能相同");
        }
        Store fromStore = requireEnabledStore(targetFromStoreId, "调出门店");
        Store toStore = requireEnabledStore(targetToStoreId, "调入门店");

        WmsWarehouse fromWarehouse = storeWarehouseSupport.ensureWarehouse(targetFromStoreId);
        WmsWarehouse toWarehouse = storeWarehouseSupport.ensureWarehouse(targetToStoreId);
        List<WmsTransferItem> items = buildItems(saveVO.getItems(), fromWarehouse);

        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (WmsTransferItem item : items) {
            totalQty = totalQty.add(nvl(item.getTransferQty()));
            totalAmount = totalAmount.add(nvl(item.getAmount()));
        }

        boolean fromStoreSubmit = fromStoreId != null;
        WmsTransferOrder order = new WmsTransferOrder();
        order.setTransferNo(transferSupport.nextTransferNo());
        order.setTransferType(saveVO.getTransferType());
        order.setSourceType(fromStoreSubmit ? WmsSourceType.STORE_SUBMIT : WmsSourceType.MANUAL);
        order.setFromStoreId(targetFromStoreId);
        order.setFromWarehouseId(fromWarehouse.getId());
        order.setToStoreId(targetToStoreId);
        order.setToWarehouseId(toWarehouse.getId());
        order.setTotalItems(items.size());
        order.setTotalQty(totalQty);
        order.setTotalAmount(totalAmount);
        order.setStatus(StatusEnum.WmsTransferStatus.PENDING_AUDIT.getValue());
        order.setOperatorId(LoginUserUtil.getOperatorId());
        order.setOperatorName(LoginUserUtil.getOperatorName());
        order.setRemark(nullToEmpty(saveVO.getRemark()));
        transferOrderMapper.insert(order);

        for (WmsTransferItem item : items) {
            item.setTransferId(order.getId());
            transferItemMapper.insert(item);
        }

        if (fromStoreSubmit) {
            notificationService.notifyTransferSubmitted(targetFromStoreId, fromStore.getStoreName(),
                    order.getTransferNo(), items.size());
        }
        log.info("[调拨登记] transferNo: {}, fromStoreId: {}, toStoreId: {}, itemCount: {}",
                order.getTransferNo(), targetFromStoreId, targetToStoreId, items.size());
        return order.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void audit(Long id, WmsTransferAuditVO auditVO) {
        if (auditVO == null || auditVO.getPass() == null) {
            throw new BusinessException("PARAM_INVALID", "请选择审核结果");
        }
        boolean pass = Boolean.TRUE.equals(auditVO.getPass());
        String auditRemark = nullToEmpty(auditVO.getAuditRemark());
        if (!pass && auditRemark.isBlank()) {
            throw new BusinessException("PARAM_INVALID", "驳回时必须填写审核意见");
        }

        WmsTransferOrder order = transferOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("TRANSFER_NOT_FOUND", "调拨单不存在");
        }
        if (!StatusEnum.WmsTransferStatus.PENDING_AUDIT.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "该调拨单已不在待审核状态，请刷新后查看");
        }

        LocalDateTime now = LocalDateTime.now();
        Long auditorId = LoginUserUtil.getOperatorId();
        String auditorName = LoginUserUtil.getOperatorName();
        if (pass) {
            List<WmsTransferItem> items = transferItemMapper.selectList(new LambdaQueryWrapper<WmsTransferItem>()
                    .eq(WmsTransferItem::getTransferId, id));
            // 两侧入账与状态推进同事务，任一行失败整笔回滚，单据留在待审核
            order.setTransferTime(now);
            transferSupport.applyTransfer(order, items, auditorId, auditorName, now);
        }

        int rows = transferOrderMapper.update(null, new LambdaUpdateWrapper<WmsTransferOrder>()
                .eq(WmsTransferOrder::getId, id)
                .eq(WmsTransferOrder::getStatus, StatusEnum.WmsTransferStatus.PENDING_AUDIT.getValue())
                .set(WmsTransferOrder::getStatus, pass
                        ? StatusEnum.WmsTransferStatus.PENDING_RECEIPT.getValue()
                        : StatusEnum.WmsTransferStatus.REJECTED.getValue())
                .set(pass, WmsTransferOrder::getTransferTime, order.getTransferTime())
                .set(pass, WmsTransferOrder::getTotalItems, order.getTotalItems())
                .set(pass, WmsTransferOrder::getOutboundId, order.getOutboundId())
                .set(pass, WmsTransferOrder::getOutboundNo, order.getOutboundNo())
                .set(pass, WmsTransferOrder::getInboundId, order.getInboundId())
                .set(pass, WmsTransferOrder::getInboundNo, order.getInboundNo())
                .set(WmsTransferOrder::getAuditId, auditorId)
                .set(WmsTransferOrder::getAuditName, auditorName)
                .set(WmsTransferOrder::getAuditTime, now)
                .set(WmsTransferOrder::getAuditRemark, auditRemark)
                .set(WmsTransferOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "调拨单状态已变更，本次审核未生效");
        }

        if (pass) {
            String fromStoreName = storeNameSupport
                    .loadStoreNames(Collections.singletonList(order.getFromStoreId()))
                    .get(order.getFromStoreId());
            notificationService.notifyTransferApproved(order.getToStoreId(), fromStoreName, order.getTransferNo());
        } else if (WmsSourceType.STORE_SUBMIT.equals(order.getSourceType())) {
            notificationService.notifyTransferRejected(order.getFromStoreId(), order.getTransferNo(), auditRemark);
        }
        log.info("[调拨审核] transferNo: {}, pass: {}, auditor: {}", order.getTransferNo(), pass, auditorName);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void receive(Long id, WmsTransferReceiveVO receiveVO, Long storeId) {
        if (storeId == null) {
            throw new BusinessException("FORBIDDEN", "请由调入门店确认收货");
        }
        WmsTransferOrder order = transferOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("TRANSFER_NOT_FOUND", "调拨单不存在");
        }
        if (!storeId.equals(order.getToStoreId())) {
            throw new BusinessException("FORBIDDEN", "只有调入门店可以确认收货");
        }
        if (!StatusEnum.WmsTransferStatus.PENDING_RECEIPT.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "该调拨单不在待收货状态，请刷新后查看");
        }

        List<WmsTransferItem> items = transferItemMapper.selectList(new LambdaQueryWrapper<WmsTransferItem>()
                .eq(WmsTransferItem::getTransferId, id));
        transferSupport.releaseInTransit(order, items);

        LocalDateTime now = LocalDateTime.now();
        Long receiveOperatorId = LoginUserUtil.getOperatorId();
        String receiveOperatorName = LoginUserUtil.getOperatorName();
        int rows = transferOrderMapper.update(null, new LambdaUpdateWrapper<WmsTransferOrder>()
                .eq(WmsTransferOrder::getId, id)
                .eq(WmsTransferOrder::getStatus, StatusEnum.WmsTransferStatus.PENDING_RECEIPT.getValue())
                .set(WmsTransferOrder::getStatus, StatusEnum.WmsTransferStatus.COMPLETED.getValue())
                .set(WmsTransferOrder::getReceiveTime, now)
                .set(WmsTransferOrder::getReceiveOperatorId, receiveOperatorId)
                .set(WmsTransferOrder::getReceiveOperatorName, receiveOperatorName)
                .set(WmsTransferOrder::getRemark,
                        appendRemark(order.getRemark(), receiveVO == null ? null : receiveVO.getRemark()))
                .set(WmsTransferOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "调拨单状态已变更，收货未生效");
        }

        if (order.getInboundId() == null) {
            throw new BusinessException("TRANSFER_INBOUND_MISSING", "调拨单缺少调入入库单，请核对数据");
        }
        int inboundRows = inboundOrderMapper.update(null, new LambdaUpdateWrapper<WmsInboundOrder>()
                .eq(WmsInboundOrder::getId, order.getInboundId())
                .eq(WmsInboundOrder::getStatus, StatusEnum.WmsInboundStatus.PENDING_RECEIPT.getValue())
                .set(WmsInboundOrder::getStatus, StatusEnum.WmsInboundStatus.RECEIVED.getValue())
                .set(WmsInboundOrder::getInboundTime, now)
                .set(WmsInboundOrder::getUpdateTime, now));
        if (inboundRows == 0) {
            throw new BusinessException("INVALID_STATUS", "调入入库单状态已变更，收货未生效");
        }
        log.info("[调拨收货] transferNo: {}, toStoreId: {}, receiver: {}",
                order.getTransferNo(), storeId, receiveOperatorName);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id, Long storeId) {
        WmsTransferOrder order = transferOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("TRANSFER_NOT_FOUND", "调拨单不存在");
        }
        if (storeId != null && !storeId.equals(order.getFromStoreId())) {
            throw new BusinessException("FORBIDDEN", "只有调出门店可以撤回调拨单");
        }
        if (!StatusEnum.WmsTransferStatus.PENDING_AUDIT.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "只有待审核的调拨单可以作废，已入账的请走盘点差异");
        }

        LocalDateTime now = LocalDateTime.now();
        int rows = transferOrderMapper.update(null, new LambdaUpdateWrapper<WmsTransferOrder>()
                .eq(WmsTransferOrder::getId, id)
                .eq(WmsTransferOrder::getStatus, StatusEnum.WmsTransferStatus.PENDING_AUDIT.getValue())
                .set(WmsTransferOrder::getStatus, StatusEnum.WmsTransferStatus.CANCELLED.getValue())
                .set(WmsTransferOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "调拨单状态已变更，请刷新后重试");
        }

        // 门店自己撤回无需通知，总部代作废才告知门店结果
        if (storeId == null && WmsSourceType.STORE_SUBMIT.equals(order.getSourceType())) {
            notificationService.notifyTransferCancelled(order.getFromStoreId(), order.getTransferNo());
        }
        log.info("[调拨作废] transferNo: {}, fromStoreId: {}", order.getTransferNo(), order.getFromStoreId());
    }

    @Override
    public List<WmsTransferStoreOptionDTO> transferTargetStores(Long storeId) {
        List<Store> stores = storeMapper.selectList(new LambdaQueryWrapper<Store>()
                .eq(Store::getStatus, StatusEnum.CommontStatus.ENABLED.getValue())
                .ne(storeId != null, Store::getId, storeId)
                .orderByAsc(Store::getId));
        return stores.stream().map(store -> {
            WmsTransferStoreOptionDTO option = new WmsTransferStoreOptionDTO();
            option.setStoreId(store.getId());
            option.setStoreName(store.getStoreName());
            return option;
        }).collect(Collectors.toList());
    }

    /**
     * 按商品资料生成调拨明细，账面快照取调出仓可用量，数量超过可用量时直接拦截；
     * 审核时仍会由扣减环节按实时可用量强校验，防止登记后库存被其他单据占用
     */
    private List<WmsTransferItem> buildItems(List<WmsTransferSaveVO.Item> sourceItems, WmsWarehouse fromWarehouse) {
        List<Long> productIds = new ArrayList<>(sourceItems.size());
        for (WmsTransferSaveVO.Item source : sourceItems) {
            if (source.getProductId() == null) {
                throw new BusinessException("TRANSFER_ITEM_MISSING", "调拨明细缺少商品");
            }
            if (nvl(source.getTransferQty()).signum() <= 0) {
                throw new BusinessException("PARAM_INVALID", "调拨数量必须大于 0");
            }
            productIds.add(source.getProductId());
        }
        Map<Long, Product> productMap = productSupport.requireProducts(productIds, "同一商品不能重复调拨，请合并调拨数量");

        List<WmsTransferItem> items = new ArrayList<>(sourceItems.size());
        for (WmsTransferSaveVO.Item source : sourceItems) {
            Product product = productMap.get(source.getProductId());
            WmsTransferItem item = new WmsTransferItem();
            item.setProductId(product.getId());
            item.setProductCode(nullToEmpty(product.getProductCode()));
            item.setProductName(nullToEmpty(product.getProductName()));
            item.setSpecification(nullToEmpty(product.getSpecification()));
            item.setUnit(nullToEmpty(product.getUnit()));
            item.setTransferQty(DecimalScale.quantity(source.getTransferQty()));
            item.setRemark(nullToEmpty(source.getRemark()));

            BigDecimal availableQty = transferSupport.availableQty(fromWarehouse.getId(), product.getId());
            if (source.getTransferQty().compareTo(availableQty) > 0) {
                throw new BusinessException("INSUFFICIENT_STOCK",
                        String.format("商品[%s]可用库存不足，当前可用 %s，本次调拨 %s", product.getProductName(),
                                plain(availableQty), plain(source.getTransferQty())));
            }
            item.setBookQty(availableQty);

            BigDecimal unitPrice = productSupport.latestUnitPrice(fromWarehouse.getId(), product.getId());
            if (unitPrice == null) {
                unitPrice = product.getReferencePrice();
            }
            item.setUnitPrice(DecimalScale.price(unitPrice));
            item.setAmount(unitPrice == null ? BigDecimal.ZERO
                    : DecimalScale.subtotal(unitPrice, item.getTransferQty()));
            items.add(item);
        }
        return items;
    }

    private Store requireEnabledStore(Long storeId, String role) {
        Store store = storeMapper.selectById(storeId);
        if (store == null) {
            throw new BusinessException("STORE_NOT_FOUND", role + "不存在");
        }
        if (!StatusEnum.CommontStatus.ENABLED.getValue().equals(store.getStatus())) {
            throw new BusinessException("STORE_DISABLED", String.format("%s[%s]已停用，不能发起调拨",
                    role, store.getStoreName()));
        }
        return store;
    }

    private WmsTransferOrderDTO toDTO(WmsTransferOrder order, Map<Long, String> storeNames,
                                      List<WmsTransferItem> items) {
        WmsTransferOrderDTO dto = new WmsTransferOrderDTO();
        dto.setId(order.getId());
        dto.setTransferNo(order.getTransferNo());
        dto.setTransferType(order.getTransferType());
        dto.setSourceType(order.getSourceType());
        dto.setFromStoreId(order.getFromStoreId());
        dto.setFromStoreName(storeNames.get(order.getFromStoreId()));
        dto.setToStoreId(order.getToStoreId());
        dto.setToStoreName(storeNames.get(order.getToStoreId()));
        dto.setTotalItems(order.getTotalItems());
        dto.setTotalQty(order.getTotalQty());
        dto.setTotalAmount(order.getTotalAmount());
        dto.setStatus(order.getStatus());
        dto.setOutboundNo(order.getOutboundNo());
        dto.setInboundNo(order.getInboundNo());
        dto.setTransferTime(order.getTransferTime());
        dto.setReceiveTime(order.getReceiveTime());
        dto.setCreateTime(order.getCreateTime());
        dto.setOperatorName(order.getOperatorName());
        dto.setAuditName(order.getAuditName());
        dto.setAuditTime(order.getAuditTime());
        dto.setAuditRemark(order.getAuditRemark());
        dto.setReceiveOperatorName(order.getReceiveOperatorName());
        dto.setRemark(order.getRemark());
        dto.setItems(items.stream().map(this::toItemDTO).collect(Collectors.toList()));
        return dto;
    }

    private WmsTransferItemDTO toItemDTO(WmsTransferItem source) {
        WmsTransferItemDTO dto = new WmsTransferItemDTO();
        dto.setId(source.getId());
        dto.setProductId(source.getProductId());
        dto.setProductCode(source.getProductCode());
        dto.setProductName(source.getProductName());
        dto.setSpecification(source.getSpecification());
        dto.setUnit(source.getUnit());
        dto.setBatchNo(source.getBatchNo());
        dto.setExpiryDate(source.getExpiryDate());
        dto.setBookQty(source.getBookQty());
        dto.setTransferQty(source.getTransferQty());
        dto.setUnitPrice(source.getUnitPrice());
        dto.setAmount(source.getAmount());
        dto.setRemark(source.getRemark());
        return dto;
    }

    private String appendRemark(String origin, String append) {
        if (append == null || append.isBlank()) {
            return origin;
        }
        String base = origin == null || origin.isBlank() ? "" : origin + "；";
        return base + "收货备注：" + append.trim();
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

    private String plain(BigDecimal value) {
        return nvl(value).stripTrailingZeros().toPlainString();
    }
}
