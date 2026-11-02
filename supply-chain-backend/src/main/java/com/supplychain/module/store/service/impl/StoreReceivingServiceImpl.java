package com.supplychain.module.store.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.constant.Constants;
import com.supplychain.common.exception.BusinessException; // 添加BusinessException导入
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.purchase.dto.PendingReceivingItemDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderSimpleDTO;
import com.supplychain.module.purchase.dto.ReceivingItemDTO;
import com.supplychain.module.purchase.dto.ReceivingRecordDTO;
import com.supplychain.module.store.dto.StorePendingReceivingDTO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderAbnormalMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.store.entity.ReceivingItem;
import com.supplychain.module.store.entity.ReceivingRecord;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.store.mapper.ReceivingItemMapper;
import com.supplychain.module.store.mapper.ReceivingRecordMapper;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.store.service.StoreReceivingService;
import com.supplychain.module.supplier.service.SupplierManagementService;
import com.supplychain.module.store.vo.StoreReceivingAbnormalVO;
import com.supplychain.module.store.vo.StoreReceivingConfirmVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 门店收货 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StoreReceivingServiceImpl implements StoreReceivingService {

    /** 采购单 Mapper，含门店待收货联表分页及采购单状态回写 */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /** 采购单明细 Mapper，读取明细并按收货结果回写配货状态与数量 */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    /** 收货记录 Mapper，一次收货对应一条记录，兼作重复收货校验 */
    private final ReceivingRecordMapper receivingRecordMapper;
    /** 收货明细 Mapper，保存每条采购明细的实收数量与验收结果 */
    private final ReceivingItemMapper receivingItemMapper;
    /** 采购异常工单 Mapper，门店上报异常时写入 */
    private final PurchaseOrderAbnormalMapper abnormalMapper;
    /** 门店 Mapper，用于取门店名称 */
    private final StoreMapper storeMapper;
    /** 供应商管理服务，收货或异常后重算供应商履约统计 */
    private final SupplierManagementService supplierManagementService;
    /** 系统通知服务，向供应商推送收货完成或异常提醒 */
    private final SysNotificationService sysNotificationService;

    /**
     * 分页查询当前门店的待收货采购单，状态由联表 SQL 一并过滤
     *
     * @param param 分页参数
     * @param status 采购单状态过滤，为空时不过滤
     * @return 待收货列表分页结果
     */
    @Override
    public PageResult<StorePendingReceivingDTO> getPendingList(PageParam param, String status) {
        Long storeId = getCurrentStoreId();

        // 按采购单分页：明细行不参与分页，避免一单多明细被截断或重复
        long total = purchaseOrderMapper.selectStorePendingReceivingCount(storeId, status);
        List<StorePendingReceivingDTO> records = Collections.emptyList();
        if (total > 0) {
            long offset = (long) (param.getPageNum() - 1) * param.getPageSize();
            records = purchaseOrderMapper.selectStorePendingReceivingPage(
                    storeId, status, offset, param.getPageSize());
        }

        return PageResult.of(records, total, param.getPageNum(), param.getPageSize());
    }
    /**
     * 分页查询当前门店的收货历史，按创建时间倒序，支持时间区间过滤，并批量带出收货明细
     *
     * @param param 分页参数
     * @param startTime 收货时间起，格式 yyyy-MM-dd'T'HH:mm:ss
     * @param endTime 收货时间止，格式 yyyy-MM-dd'T'HH:mm:ss
     * @return 收货记录分页结果
     */
    @Override
    public PageResult<ReceivingRecordDTO> getHistoryList(PageParam param, String startTime, String endTime) {
        Long storeId = getCurrentStoreId();
        Page<ReceivingRecord> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<ReceivingRecord> wrapper = new LambdaQueryWrapper<ReceivingRecord>()
                // MyBatis-Plus 自动添加 WHERE deleted = 0，无需手动指定
                .eq(ReceivingRecord::getStoreId, storeId)
                .orderByDesc(ReceivingRecord::getCreateTime);
        if (startTime != null && !startTime.isEmpty()) {
            wrapper.ge(ReceivingRecord::getCreateTime, LocalDateTime.parse(startTime));
        }
        if (endTime != null && !endTime.isEmpty()) {
            wrapper.le(ReceivingRecord::getCreateTime, LocalDateTime.parse(endTime));
        }
        Page<ReceivingRecord> result = receivingRecordMapper.selectPage(page, wrapper);
        
        // 转换为 DTO 并加载收货明细
        List<Long> recordIds = result.getRecords().stream()
                .map(ReceivingRecord::getId).collect(Collectors.toList());
        // 批量查询所有收货记录的明细，避免N+1
        Map<Long, List<ReceivingItem>> itemsByRecordId = new HashMap<>();
        if (!recordIds.isEmpty()) {
            receivingItemMapper.selectList(
                    new LambdaQueryWrapper<ReceivingItem>()
                            .in(ReceivingItem::getReceivingId, recordIds))
                    .forEach(item -> itemsByRecordId
                            .computeIfAbsent(item.getReceivingId(), k -> new ArrayList<>())
                            .add(item));
        }
        List<ReceivingRecordDTO> dtoList = result.getRecords().stream()
                .map(record -> {
                    ReceivingRecordDTO dto = convertToReceivingRecordDTO(record);
                    List<ReceivingItemDTO> itemDTOs = itemsByRecordId.getOrDefault(record.getId(), Collections.emptyList())
                            .stream()
                            .map(this::convertToReceivingItemDTO)
                            .collect(Collectors.toList());
                    dto.setItems(itemDTOs);
                    return dto;
                })
                .collect(Collectors.toList());
        
        return PageResult.of(dtoList, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 门店确认收货：回写各明细实收数量与配货状态，
     * 采购单终态由所有门店的收货结果共同决定
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void confirm(Long id, StoreReceivingConfirmVO vo) {
        Long storeId = getCurrentStoreId();
        StoreAccount account = (StoreAccount) StpUtil.getTokenSession().get("account");

        // 先取采购单确认存在，重复收货由下面的收货记录校验拦截
        PurchaseOrder order = purchaseOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
        }
        
        // 同一门店对同一采购单只能收货一次，重复提交直接拦截
        Long existingRecordCount = receivingRecordMapper.selectCount(
                new LambdaQueryWrapper<ReceivingRecord>()
                        .eq(ReceivingRecord::getOrderId, id)
                        .eq(ReceivingRecord::getStoreId, storeId));
        if (existingRecordCount > 0) {
            throw new BusinessException("DUPLICATE_RECEIVING", "该采购单已收货，请勿重复操作");
        }
        
        // 只有供应商已发货之后的状态才允许收货
        if (!StatusEnum.PurchaseOrderStatus.SHIPPED.getValue().equals(order.getStatus()) && 
            !StatusEnum.PurchaseOrderStatus.STORE_PENDING_RECEIVE.getValue().equals(order.getStatus())
        && !StatusEnum.PurchaseOrderStatus.PARTIALLY_ABNORMAL.getValue().equals(order.getStatus())
                && !StatusEnum.PurchaseOrderStatus.PARTIALLY_RECEIVED.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS",
                    String.format("采购单状态不允许收货，当前状态: %s", order.getStatus()));
        }

        // 创建收货记录
        ReceivingRecord record = new ReceivingRecord();
        record.setOrderId(id);
        record.setStoreId(storeId);
        Store store = storeMapper.selectById(storeId);
        record.setStoreName(store != null ? store.getStoreName() : "门店");
        record.setReceivingTime(LocalDateTime.now());
        record.setRemark(vo.getRemark() != null ? vo.getRemark() : "");
        record.setOperatorId(StpUtil.getLoginIdAsLong());
        record.setOperatorName(account.getContactName());
        record.setStatus(StatusEnum.ReceivingStatus.RECEIVED.getValue());
        try {
            receivingRecordMapper.insert(record);
        } catch (DuplicateKeyException e) {
            // 唯一索引兜底并发重复提交
            throw new BusinessException("DUPLICATE_RECEIVING", "该采购单已收货，请勿重复操作");
        }

        // 只加载本门店在本采购单下的明细，避免门店提交其他门店的明细
        List<Long> orderItemIds = vo.getItems().stream()
                .map(StoreReceivingConfirmVO.ItemQuantityVO::getOrderItemId)
                .collect(Collectors.toList());
        Map<Long, PurchaseOrderItem> orderItemMap = purchaseOrderItemMapper.selectList(
                        new LambdaQueryWrapper<PurchaseOrderItem>()
                                .eq(PurchaseOrderItem::getOrderId, id)
                                .eq(PurchaseOrderItem::getStoreId, storeId)
                                .in(PurchaseOrderItem::getId, orderItemIds))
                .stream()
                .collect(Collectors.toMap(PurchaseOrderItem::getId, item -> item, (a, b) -> a));

        // 保存收货明细
        boolean hasAbnormal = false;
        List<String> abnormalDescriptions = new ArrayList<>();
        boolean hasDamaged = false;
        boolean hasUnqualified = false;
        if (vo.getItems() != null) {
            for (StoreReceivingConfirmVO.ItemQuantityVO itemVO : vo.getItems()) {
                // 明细使用上面批量预查询的结果
                PurchaseOrderItem orderItem = orderItemMap.get(itemVO.getOrderItemId());
                if (orderItem == null) {
                    throw new BusinessException("ORDER_ITEM_NOT_OWNED",
                            "商品明细不属于当前门店的采购单，ID: " + itemVO.getOrderItemId());
                }
                
                // 实收数量不得超过采购数量，超收需通过异常上报处理
                if (itemVO.getReceivedQuantity() != null && orderItem.getQuantity() != null) {
                    if (itemVO.getReceivedQuantity().compareTo(orderItem.getQuantity()) > 0) {
                        throw new BusinessException("RECEIVED_QUANTITY_EXCEEDS_ORDERED",
                                String.format("商品[%s]实际收货数量(%s)不能超过采购数量(%s)",
                                        orderItem.getProductName(),
                                        itemVO.getReceivedQuantity(),
                                        orderItem.getQuantity()));
                    }
                }
                BigDecimal damaged = itemVO.getDamagedQuantity() != null ? itemVO.getDamagedQuantity() : BigDecimal.ZERO;
                if (damaged.compareTo(itemVO.getReceivedQuantity()) > 0) {
                    throw new BusinessException("DAMAGED_QUANTITY_EXCEEDS_RECEIVED",
                            String.format("商品[%s]破损数量(%s)不能超过实收数量(%s)",
                                    orderItem.getProductName(), damaged.toPlainString(),
                                    itemVO.getReceivedQuantity().toPlainString()));
                }
                
                ReceivingItem item = new ReceivingItem();
                item.setReceivingId(record.getId());
                item.setOrderItemId(itemVO.getOrderItemId());
                
                // 收货明细冗余商品快照，商品资料后续变更不影响历史记录
                item.setProductId(orderItem.getProductId());
                item.setProductName(orderItem.getProductName());
                item.setProductCode(orderItem.getProductCode());
                item.setSpecification(orderItem.getSpecification());
                item.setUnit(orderItem.getUnit());
                item.setOrderedQuantity(orderItem.getQuantity());
                
                item.setActualQuantity(itemVO.getReceivedQuantity());

                // 破损数量与差异原因由门店现场登记，差异原因存入备注列
                item.setDamagedQuantity(damaged);
                item.setRemark(itemVO.getDiffReason() != null ? itemVO.getDiffReason() : "");

                // 短缺数量以供应商实际发货量为基准，缺少发货量时退回采购数量
                BigDecimal shipped = orderItem.getActualShippedQuantity() != null
                        ? orderItem.getActualShippedQuantity() : orderItem.getQuantity();
                BigDecimal shortage = BigDecimal.ZERO;
                if (shipped != null && itemVO.getReceivedQuantity() != null) {
                    shortage = shipped.subtract(itemVO.getReceivedQuantity());
                    if (shortage.signum() < 0) {
                        shortage = BigDecimal.ZERO;
                    }
                }
                item.setShortageQuantity(shortage);

                // 验收不合格、有破损或有短缺都视为异常
                boolean isUnqualified = "UNQUALIFIED".equals(itemVO.getQualityStatus());
                boolean isAbnormal = isUnqualified || damaged.signum() > 0 || shortage.signum() > 0;
                item.setResult(isAbnormal ? Constants.ACCEPTANCE_RESULT_EXCEPTION : Constants.ACCEPTANCE_RESULT_NORMAL);
                receivingItemMapper.insert(item);

                if (isAbnormal) {
                    hasAbnormal = true;
                    if (damaged.signum() > 0) {
                        hasDamaged = true;
                    }
                    if (isUnqualified) {
                        hasUnqualified = true;
                    }
                    StringBuilder desc = new StringBuilder(orderItem.getProductName());
                    if (shortage.signum() > 0) {
                        desc.append(" 短缺").append(shortage.stripTrailingZeros().toPlainString());
                    }
                    if (damaged.signum() > 0) {
                        desc.append(" 破损").append(damaged.stripTrailingZeros().toPlainString());
                    }
                    if (isUnqualified) {
                        desc.append(" 验收不合格");
                    }
                    if (itemVO.getDiffReason() != null && !itemVO.getDiffReason().isEmpty()) {
                        desc.append("（").append(itemVO.getDiffReason()).append("）");
                    }
                    abnormalDescriptions.add(desc.toString());
                }
                
                // 收货结果回写到采购明细，采购单的履约进度以这里的数据为准
                PurchaseOrderItem updateItem = new PurchaseOrderItem();
                updateItem.setId(itemVO.getOrderItemId());
                updateItem.setPickedQuantity(itemVO.getReceivedQuantity()); // 已配货数量 = 实际收货数量
                if (isAbnormal) {
                    updateItem.setPickingStatus(StatusEnum.ReceivingStatus.EXCEPTION.getValue());
                } else if (orderItem.getQuantity() != null
                        && itemVO.getReceivedQuantity().compareTo(orderItem.getQuantity()) < 0) {
                    updateItem.setPickingStatus(StatusEnum.ReceivingStatus.PARTIALLY_RECEIVED.getValue());
                } else {
                    updateItem.setPickingStatus(StatusEnum.ReceivingStatus.RECEIVED.getValue());
                }
                purchaseOrderItemMapper.updateById(updateItem);
                log.debug("[更新配货状态] 明细ID: {}, 配货状态: {}, 已配货数量: {}",
                        itemVO.getOrderItemId(), updateItem.getPickingStatus(), updateItem.getPickedQuantity());
            }
        }

        // 只要有一件不合格，本次收货整体标记为异常
        if (hasAbnormal) {
            ReceivingRecord updateRecord = new ReceivingRecord();
            updateRecord.setId(record.getId());
            updateRecord.setStatus(StatusEnum.ReceivingStatus.EXCEPTION.getValue());
            receivingRecordMapper.updateById(updateRecord);

            // 收货异常同步生成异常工单，否则采购单显示“部分异常”但总部异常页无单可处理
            PurchaseOrderAbnormal abnormal = new PurchaseOrderAbnormal();
            abnormal.setOrderId(id);
            abnormal.setStoreId(storeId);
            abnormal.setAbnormalType(hasDamaged || hasUnqualified ? "QUALITY_ISSUE" : "QUANTITY_SHORTAGE");
            abnormal.setDescription("收货异常：" + String.join("；", abnormalDescriptions));
            abnormal.setOperatorId(StpUtil.getLoginIdAsLong());
            abnormal.setOperatorName(account.getContactName());
            abnormalMapper.insert(abnormal);
        }

        // 综合所有门店情况更新采购单状态
        updateOrderStatusByReceiving(id);

        // 重新计算供应商统计指标（履约评分等）
        if (order.getSupplierId() != null) {
            supplierManagementService.recalculateSupplierStats(order.getSupplierId());
            // 收货结果通知供应商：有不合格商品时走异常提醒
            String storeName = store != null ? store.getStoreName() : "门店";
            if (hasAbnormal) {
                sysNotificationService.notifyAbnormal(order.getSupplierId(), order.getOrderNo());
            } else {
                sysNotificationService.notifyReceived(order.getSupplierId(), order.getOrderNo(), storeName);
            }
        }

        log.info("门店确认收货完成, orderId: {}, storeId: {}, abnormal: {}", id, storeId, hasAbnormal);
    }

    /**
     * 门店上报收货异常：本店明细置为异常并生成异常工单，由总部跟进处理
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reportAbnormal(Long id, StoreReceivingAbnormalVO vo) {
        Long storeId = getCurrentStoreId();
        StoreAccount account = (StoreAccount) StpUtil.getTokenSession().get("account");

        PurchaseOrder order = purchaseOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
        }
        // 只允许对本门店的采购明细上报异常
        Long storeItemCount = purchaseOrderItemMapper.selectCount(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, id)
                        .eq(PurchaseOrderItem::getStoreId, storeId));
        if (storeItemCount == null || storeItemCount == 0) {
            throw new BusinessException("ORDER_NOT_OWNED", "该采购单不属于当前门店");
        }
        Long existingRecordCount = receivingRecordMapper.selectCount(
                new LambdaQueryWrapper<ReceivingRecord>()
                        .eq(ReceivingRecord::getOrderId, id)
                        .eq(ReceivingRecord::getStoreId, storeId));
        if (existingRecordCount != null && existingRecordCount > 0) {
            throw new BusinessException("DUPLICATE_RECEIVING", "该采购单已收货或已上报异常，请勿重复操作");
        }

        // 先将该门店在本单下的明细置为异常，避免异常未处理时又被正常收货
        PurchaseOrderItem updateItem = new PurchaseOrderItem();
        updateItem.setPickingStatus(StatusEnum.ReceivingStatus.EXCEPTION.getValue());
        purchaseOrderItemMapper.update(updateItem,
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, id)
                        .eq(PurchaseOrderItem::getStoreId, storeId));
        log.info("[上报异常] 订单ID: {}, 门店ID: {}, 状态更新为异常", id, storeId);

        // 异常收货记录用于门店侧留痕，采购单异常工单由总部跟进
        ReceivingRecord record = new ReceivingRecord();
        record.setOrderId(id);
        record.setStoreId(storeId);
        Store store = storeMapper.selectById(storeId);
        record.setStoreName(store != null ? store.getStoreName() : "门店");
        record.setReceivingTime(LocalDateTime.now());
        record.setRemark(vo.getDescription() != null ? vo.getDescription() : "门店上报异常");
        record.setOperatorId(StpUtil.getLoginIdAsLong());
        record.setOperatorName(account.getContactName());
        record.setStatus(StatusEnum.ReceivingStatus.EXCEPTION.getValue());
        try {
            receivingRecordMapper.insert(record);
        } catch (DuplicateKeyException e) {
            throw new BusinessException("DUPLICATE_RECEIVING", "该采购单已收货或已上报异常，请勿重复操作");
        }

        // 写入异常工单，供总部跟踪处理
        PurchaseOrderAbnormal abnormal = new PurchaseOrderAbnormal();
        abnormal.setOrderId(id);
        abnormal.setStoreId(storeId);
        abnormal.setAbnormalType(vo.getAbnormalType());
        abnormal.setDescription(vo.getDescription());
        abnormal.setOperatorId(StpUtil.getLoginIdAsLong());
        abnormal.setOperatorName(account.getContactName());
        abnormalMapper.insert(abnormal);

        // 采购单状态需综合所有门店的收货与异常结果
        updateOrderStatusByReceiving(id);

        // 异常会拉低供应商履约评分，同时推送履约异常通知
        if (order.getSupplierId() != null) {
            supplierManagementService.recalculateSupplierStats(order.getSupplierId());
            sysNotificationService.notifyAbnormal(order.getSupplierId(), order.getOrderNo());
        }

        log.info("门店提交异常工单完成, orderId: {}, type: {}", id, abnormal.getAbnormalType());
    }

    /**
     * 根据收货情况更新采购单状态
     * 以“门店是否已提交收货记录”判定完成度，避免依赖明细上混用的配货状态
     */
    private void updateOrderStatusByReceiving(Long orderId) {
        // 订单涉及的门店（以采购明细上的门店归属为准）
        Set<Long> orderStoreIds = purchaseOrderItemMapper.selectList(
                        new LambdaQueryWrapper<PurchaseOrderItem>()
                                .eq(PurchaseOrderItem::getOrderId, orderId))
                .stream()
                .map(PurchaseOrderItem::getStoreId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        List<ReceivingRecord> records = receivingRecordMapper.selectList(
                new LambdaQueryWrapper<ReceivingRecord>()
                        .eq(ReceivingRecord::getOrderId, orderId));
        Set<Long> receivedStoreIds = records.stream()
                .map(ReceivingRecord::getStoreId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        boolean allStoresReceived = !orderStoreIds.isEmpty() && receivedStoreIds.containsAll(orderStoreIds);

        long abnormalCount = records.stream()
                .filter(r -> StatusEnum.ReceivingStatus.EXCEPTION.getValue().equals(r.getStatus()))
                .count();

        PurchaseOrder orderUpdate = new PurchaseOrder();
        orderUpdate.setId(orderId);
        if (allStoresReceived) {
            if (abnormalCount > 0) {
                orderUpdate.setStatus(abnormalCount == records.size()
                        ? StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue()
                        : StatusEnum.PurchaseOrderStatus.PARTIALLY_ABNORMAL.getValue());
            } else {
                orderUpdate.setStatus(StatusEnum.PurchaseOrderStatus.RECEIVED.getValue());
            }
        } else {
            orderUpdate.setStatus(abnormalCount > 0
                    ? StatusEnum.PurchaseOrderStatus.PARTIALLY_ABNORMAL.getValue()
                    : StatusEnum.PurchaseOrderStatus.PARTIALLY_RECEIVED.getValue());
        }

        purchaseOrderMapper.updateById(orderUpdate);
        log.info("[更新采购单状态] 订单ID: {}, 新状态: {}", orderId, orderUpdate.getStatus());
    }

    /**
     * 从登录 Session 取当前门店账号所属的门店 ID，未登录时抛出异常
     */
    private Long getCurrentStoreId() {
        StoreAccount account = (StoreAccount) StpUtil.getTokenSession().get("account");
        if (account == null) {
            throw new BusinessException("NOT_LOGIN", "未登录或登录已过期");
        }
        return account.getStoreId();
    }

    /**
     * 将 PurchaseOrder 转换为 PurchaseOrderSimpleDTO
     */
    private PurchaseOrderSimpleDTO convertToPurchaseOrderSimpleDTO(PurchaseOrder order) {
        PurchaseOrderSimpleDTO dto = new PurchaseOrderSimpleDTO();
        dto.setId(order.getId());
        dto.setOrderNo(order.getOrderNo());
        // PurchaseOrder 没有 storeName 字段，设置为空
        dto.setStoreName("");
        dto.setSupplierName(order.getSupplierName());
        dto.setStatus(order.getStatus());
        dto.setTotalAmount(order.getTotalAmount());
        dto.setCreateTime(order.getCreateTime());
        // PurchaseOrder 没有 shipTime 和 trackingNo 字段，设置为 null
        dto.setShipTime(null);
        dto.setTrackingNo(null);
        return dto;
    }

    /**
     * 将 ReceivingRecord 转换为 ReceivingRecordDTO
     */
    private ReceivingRecordDTO convertToReceivingRecordDTO(ReceivingRecord record) {
        ReceivingRecordDTO dto = new ReceivingRecordDTO();
        dto.setId(record.getId());
        dto.setOrderId(record.getOrderId());
        dto.setStoreId(record.getStoreId());
        dto.setStoreName(record.getStoreName());
        dto.setReceivingTime(record.getReceivingTime());
        dto.setRemark(record.getRemark());
        dto.setOperatorId(record.getOperatorId());
        dto.setOperatorName(record.getOperatorName());
        dto.setCreateTime(record.getCreateTime());
        return dto;
    }

    /**
     * 将 ReceivingItem 转换为 ReceivingItemDTO
     */
    private ReceivingItemDTO convertToReceivingItemDTO(ReceivingItem item) {
        ReceivingItemDTO dto = new ReceivingItemDTO();
        dto.setId(item.getId());
        dto.setReceivingId(item.getReceivingId());
        dto.setOrderItemId(item.getOrderItemId());
        dto.setProductId(item.getProductId());
        dto.setProductName(item.getProductName());
        dto.setProductCode(item.getProductCode());
        dto.setSpecification(item.getSpecification());
        dto.setUnit(item.getUnit());
        dto.setOrderedQuantity(item.getOrderedQuantity());
        dto.setActualQuantity(item.getActualQuantity());
        dto.setDamagedQuantity(item.getDamagedQuantity());
        dto.setShortageQuantity(item.getShortageQuantity());
        dto.setResult(item.getResult());
        dto.setRemark(item.getRemark());
        return dto;
    }

    /**
     * 查询指定采购单的全部收货记录及明细，并回填每条明细的发货数量
     *
     * @param orderId 采购单 ID，为空时返回空列表
     * @return 收货记录列表，按收货时间倒序
     */
    @Override
    public List<ReceivingRecordDTO> listByOrder(Long orderId) {
        if (orderId == null) {
            return Collections.emptyList();
        }
        List<ReceivingRecord> records = receivingRecordMapper.selectList(
                new LambdaQueryWrapper<ReceivingRecord>()
                        .eq(ReceivingRecord::getOrderId, orderId)
                        .orderByDesc(ReceivingRecord::getReceivingTime));
        if (records.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> recordIds = records.stream().map(ReceivingRecord::getId).collect(Collectors.toList());
        Map<Long, List<ReceivingItem>> itemsByRecordId = new HashMap<>();
        receivingItemMapper.selectList(
                        new LambdaQueryWrapper<ReceivingItem>()
                                .in(ReceivingItem::getReceivingId, recordIds))
                .forEach(item -> itemsByRecordId
                        .computeIfAbsent(item.getReceivingId(), k -> new ArrayList<>())
                        .add(item));

        Map<Long, PurchaseOrderItem> orderItemMap = purchaseOrderItemMapper.selectList(
                        new LambdaQueryWrapper<PurchaseOrderItem>()
                                .eq(PurchaseOrderItem::getOrderId, orderId))
                .stream()
                .collect(Collectors.toMap(PurchaseOrderItem::getId, item -> item, (a, b) -> a));

        return records.stream().map(record -> {
            ReceivingRecordDTO dto = convertToReceivingRecordDTO(record);
            List<ReceivingItemDTO> itemDTOs = itemsByRecordId.getOrDefault(record.getId(), Collections.emptyList())
                    .stream()
                    .map(item -> {
                        ReceivingItemDTO itemDTO = convertToReceivingItemDTO(item);
                        PurchaseOrderItem orderItem = orderItemMap.get(item.getOrderItemId());
                        if (orderItem != null) {
                            itemDTO.setShippedQuantity(orderItem.getActualShippedQuantity());
                        }
                        return itemDTO;
                    })
                    .collect(Collectors.toList());
            dto.setItems(itemDTOs);
            return dto;
        }).collect(Collectors.toList());
    }
}
