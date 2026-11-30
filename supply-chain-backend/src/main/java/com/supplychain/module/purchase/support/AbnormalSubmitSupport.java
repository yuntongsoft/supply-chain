package com.supplychain.module.purchase.support;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderAbnormalMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.vo.StoreAbnormalSubmitVO;
import com.supplychain.module.store.entity.ReceivingRecord;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.store.mapper.ReceivingRecordMapper;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.supplier.service.SupplierManagementService;
import com.supplychain.module.system.dto.AdminUserDTO;
import com.supplychain.module.system.service.SysNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 采购单异常提交支撑：门店提报、管理员标记与系统自动创建异常
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AbnormalSubmitSupport {

    /**
     * 采购单异常 Mapper
     */
    private final PurchaseOrderAbnormalMapper abnormalMapper;
    /**
     * 采购单 Mapper
     */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /**
     * 采购单明细 Mapper，异常时按门店维度更新明细的配货状态
     */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    /**
     * 收货记录 Mapper，异常与正常收货情况共同决定采购单状态
     */
    private final ReceivingRecordMapper receivingRecordMapper;
    /**
     * 门店 Mapper，用于补全收货记录与校验订单归属
     */
    private final StoreMapper storeMapper;
    /**
     * 供应商管理服务，异常处理或新增后重新计算供应商评分
     */
    private final SupplierManagementService supplierManagementService;
    /**
     * 系统通知服务，异常发生时通知供应商与门店
     */
    private final SysNotificationService sysNotificationService;
    /** 编程式事务，定时任务按单条订单隔离，单条失败不影响其余订单 */
    private final TransactionTemplate transactionTemplate;
    /**
     * 采购单收货状态推进器，与门店收货链路共用同一套状态规则
     */
    private final PurchaseOrderReceivingStatusUpdater receivingStatusUpdater;

    /**
     * 尚未进入收货环节的履约阶段：异常期间订单挂起，解除后回到原阶段
     */
    private static final Set<String> PRE_ABNORMAL_STAGES = Set.of(
            StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue(),
            StatusEnum.PurchaseOrderStatus.PICKING.getValue(),
            StatusEnum.PurchaseOrderStatus.PICKED.getValue(),
            StatusEnum.PurchaseOrderStatus.SHIPPED.getValue(),
            StatusEnum.PurchaseOrderStatus.STORE_PENDING_RECEIVE.getValue());

    /**
     * 从 Session 中安全获取当前用户信息（支持管理员、供应商、门店）
     * @return 操作人 ID 与名称
     */
    private OperatorInfo getCurrentOperator() {
        Object account = StpUtil.getTokenSession().get("account");
        Long operatorId;
        String operatorName;

        if (account instanceof AdminUserDTO) {
            // 管理端登录
            AdminUserDTO adminUser = (AdminUserDTO) account;
            operatorId = adminUser.getId();
            operatorName = adminUser.getUsername();
            log.debug("[获取操作人] 管理员: {}", operatorName);
        } else if (account instanceof SupplierAccount) {
            // 供应商小程序登录
            SupplierAccount supplierAccount = (SupplierAccount) account;
            operatorId = supplierAccount.getSupplierId();
            operatorName = supplierAccount.getContactName();
            log.debug("[获取操作人] 供应商: {}", operatorName);
        } else if (account instanceof StoreAccount) {
            // 门店小程序登录
            StoreAccount storeAccount = (StoreAccount) account;
            operatorId = storeAccount.getStoreId();
            operatorName = storeAccount.getContactName();
            log.debug("[获取操作人] 门店: {}", operatorName);
        } else {
            // 未登录或其他情况
            operatorId = 0L;
            operatorName = "系统";
            log.warn("[获取操作人] 未识别的用户类型，使用默认值");
        }

        return new OperatorInfo(operatorId, operatorName);
    }

    /**
     * 当前操作人
     *
     * @param id   操作人 ID
     * @param name 操作人名称
     */
    private record OperatorInfo(Long id, String name) {
    }

    /**
     * 门店提报异常：校验采购单状态与重复异常，写入异常记录和异常收货记录，
     * 再同步更新采购单状态、通知供应商并重算供应商评分
     *
     * @param orderId 采购单 ID
     * @param vo      异常提交参数，含异常类型、描述与佐证材料
     */
    public void submitAbnormal(Long orderId, StoreAbnormalSubmitVO vo) {
        log.info("[门店提交异常] 采购单ID: {}, 异常类型: {}", orderId, vo.getAbnormalType());

        PurchaseOrder order = validateOrderForAbnormal(orderId);

        //检查是否已有未处理的同类型异常
        Long count = abnormalMapper.selectCount(
                new LambdaQueryWrapper<PurchaseOrderAbnormal>()
                        .eq(PurchaseOrderAbnormal::getOrderId, orderId)
                        .eq(PurchaseOrderAbnormal::getAbnormalType, vo.getAbnormalType())
                        .in(PurchaseOrderAbnormal::getAbnormalStatus,
                                StatusEnum.AbnormalStatus.PENDING.getCode(),
                                StatusEnum.AbnormalStatus.PROCESSING.getCode())
        );

        if (count > 0) {
            throw new BusinessException("DUPLICATE_ABNORMAL", "该类型异常已存在且未处理，请勿重复提交");
        }

        OperatorInfo operator = getCurrentOperator();
        Long operatorId = operator.id();
        String operatorName = operator.name();

        // 验证是否为门店用户
        if (!(StpUtil.getTokenSession().get("account") instanceof StoreAccount)) {
            throw new BusinessException("PERMISSION_DENIED", "只有门店用户可以提交异常");
        }

        StoreAccount storeAccount = (StoreAccount) StpUtil.getTokenSession().get("account");
        Long storeId = storeAccount.getStoreId();
        
        if (storeId == null) {
            throw new BusinessException("STORE_ID_NULL", "门店ID为空，无法提交异常");
        }

        // 校验采购单是否属于当前门店，避免越权提交其他门店的异常
        Long storeItemCount = purchaseOrderItemMapper.selectCount(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, orderId)
                        .eq(PurchaseOrderItem::getStoreId, storeId));
        if (storeItemCount == 0) {
            throw new BusinessException("ORDER_NOT_BELONG_TO_STORE", "该采购单不属于当前门店");
        }

        PurchaseOrderAbnormal abnormal = insertAbnormal(orderId, storeId, vo.getAbnormalType(),
                vo.getDescription(), vo.getEvidenceImages(), vo.getEvidenceFiles(), operatorId, operatorName);

        //创建异常收货记录（用于状态判断）
        Store store = storeMapper.selectById(storeId);
        saveAbnormalReceivingRecord(orderId, storeId,
                store != null ? store.getStoreName() : null,
                vo.getDescription() != null ? vo.getDescription() : "门店上报异常",
                operatorId, operatorName);

        //更新采购单状态（需要判断是部分异常还是全部异常）
        updateOrderStatusByAbnormal(order, storeId);

        //发送通知
        sysNotificationService.notifyAbnormal(order.getSupplierId(), order.getOrderNo());

        //重新计算供应商评分
        supplierManagementService.recalculateSupplierStats(order.getSupplierId());

        log.info("[门店提交异常] 完成，异常ID: {}", abnormal.getId());
    }

    /**
     * 管理员主动标记整单异常：为采购单涉及的每个门店各生成一条异常收货记录，
     * 同时通知门店与供应商，并将采购单置为异常相关状态
     *
     * @param orderId 采购单 ID
     * @param vo      异常提交参数
     */
    public void adminMarkAbnormal(Long orderId, StoreAbnormalSubmitVO vo) {
        log.info("[管理员标记异常] 采购单ID: {}, 异常类型: {}", orderId, vo.getAbnormalType());

        PurchaseOrder order = validateOrderForAbnormal(orderId);

        //检查是否已有未处理的同类型异常
        Long count = abnormalMapper.selectCount(
                new LambdaQueryWrapper<PurchaseOrderAbnormal>()
                        .eq(PurchaseOrderAbnormal::getOrderId, orderId)
                        .eq(PurchaseOrderAbnormal::getAbnormalType, vo.getAbnormalType())
                        .in(PurchaseOrderAbnormal::getAbnormalStatus,
                                StatusEnum.AbnormalStatus.PENDING.getCode(),
                                StatusEnum.AbnormalStatus.PROCESSING.getCode())
        );

        if (count > 0) {
            throw new BusinessException("DUPLICATE_ABNORMAL", "该类型异常已存在且未处理，请勿重复提交");
        }

        //获取当前用户信息（支持管理员、供应商、门店）
        OperatorInfo operator = getCurrentOperator();
        Long operatorId = operator.id();
        String operatorName = operator.name();

        PurchaseOrderAbnormal abnormal = insertAbnormal(orderId, null, vo.getAbnormalType(),
                "[管理员标记] " + vo.getDescription(), vo.getEvidenceImages(), vo.getEvidenceFiles(),
                operatorId, operatorName);

        //获取采购单关联的所有门店ID（通过采购单明细表）
        List<PurchaseOrderItem> orderItems = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, orderId)
                        .isNotNull(PurchaseOrderItem::getStoreId)
        );
        
        Set<Long> storeIds = orderItems.stream()
                .map(PurchaseOrderItem::getStoreId)
                .filter(storeId -> storeId != null)
                .collect(Collectors.toSet());

        //为每个门店创建异常收货记录（管理员标记整单异常）
        Map<Long, String> storeNameMap = storeIds.isEmpty() ? Collections.emptyMap()
                : storeMapper.selectBatchIds(storeIds).stream()
                        .collect(Collectors.toMap(Store::getId, Store::getStoreName, (a, b) -> a));
        for (Long storeId : storeIds) {
            saveAbnormalReceivingRecord(orderId, storeId, storeNameMap.get(storeId),
                    "[管理员标记] " + vo.getDescription(), operatorId, operatorName);
        }

        //更新采购单状态（需要判断是部分异常还是全部异常）- 管理员标记不传门店ID
        updateOrderStatusByAbnormal(order, null);

        //发送通知（同时通知所有相关门店和供应商）
        for (Long storeId : storeIds) {
            sysNotificationService.notifyAbnormalToStoreAndSupplier(
                    storeId,
                    order.getSupplierId(),
                    order.getOrderNo()
            );
        }

        //重新计算供应商评分
        supplierManagementService.recalculateSupplierStats(order.getSupplierId());

        log.info("[管理员标记异常] 完成，异常ID: {}", abnormal.getId());
    }

    /**
     * 校验采购单是否可以标记异常
     */
    private PurchaseOrder validateOrderForAbnormal(Long orderId) {
        // 锁定采购单行，与门店收货、供应商履约串行化，避免状态并发回写
        PurchaseOrder order = purchaseOrderMapper.selectByIdForUpdate(orderId);
        if (order == null) {
            throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
        }

        if (StatusEnum.PurchaseOrderStatus.RECEIVED.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "采购单已完结，无法标记异常");
        }

        return order;
    }

    private PurchaseOrderAbnormal insertAbnormal(Long orderId, Long storeId, String abnormalType,
                                                 String description, String evidenceImages,
                                                 String evidenceFiles, Long operatorId, String operatorName) {
        PurchaseOrderAbnormal abnormal = new PurchaseOrderAbnormal();
        abnormal.setOrderId(orderId);
        abnormal.setStoreId(storeId);
        abnormal.setAbnormalType(abnormalType);
        abnormal.setDescription(description);
        abnormal.setEvidenceImages(evidenceImages);
        abnormal.setEvidenceFiles(evidenceFiles);
        abnormal.setAbnormalStatus(StatusEnum.AbnormalStatus.PENDING.getCode());
        abnormal.setOperatorId(operatorId);
        abnormal.setOperatorName(operatorName);
        abnormalMapper.insert(abnormal);
        return abnormal;
    }

    /**
     * 保存异常收货记录
     * receiving_record 的 uk_order_store 唯一索引只约束未删除记录，
     * 同一订单同一门店只能有一条有效记录，已存在时更新为异常状态而非重复插入
     *
     * @param orderId      采购单ID
     * @param storeId      门店ID
     * @param storeName    门店名称
     * @param remark       备注
     * @param operatorId   操作人ID
     * @param operatorName 操作人姓名
     */
    private void saveAbnormalReceivingRecord(Long orderId, Long storeId, String storeName,
                                             String remark, Long operatorId, String operatorName) {
        ReceivingRecord existing = receivingRecordMapper.selectOne(
                new LambdaQueryWrapper<ReceivingRecord>()
                        .eq(ReceivingRecord::getOrderId, orderId)
                        .eq(ReceivingRecord::getStoreId, storeId)
                        .last("LIMIT 1"));

        if (existing != null) {
            // 已有收货记录时只叠加异常标记，保留原收货状态、时间、备注与操作人
            ReceivingRecord update = new ReceivingRecord();
            update.setId(existing.getId());
            if (!StatusEnum.ReceivingStatus.EXCEPTION.getValue().equals(existing.getStatus())) {
                update.setPreAbnormalStatus(existing.getStatus());
            }
            update.setStatus(StatusEnum.ReceivingStatus.EXCEPTION.getValue());
            receivingRecordMapper.updateById(update);
            log.info("[异常收货记录] 已存在订单{}门店{}的收货记录，叠加异常标记", orderId, storeId);
            return;
        }

        ReceivingRecord record = new ReceivingRecord();
        record.setOrderId(orderId);
        record.setStoreId(storeId);
        record.setStoreName(storeName);
        record.setReceivingTime(LocalDateTime.now());
        record.setRemark(remark);
        record.setOperatorId(operatorId);
        record.setOperatorName(operatorName);
        record.setStatus(StatusEnum.ReceivingStatus.EXCEPTION.getValue());
        record.setAbnormalPlaceholder(1);
        try {
            receivingRecordMapper.insert(record);
        } catch (DuplicateKeyException e) {
            // 并发下同一订单+门店同时落库，唯一索引兜底，转业务提示避免 500
            throw new BusinessException("DUPLICATE_ABNORMAL", "该采购单异常正在处理，请稍后重试");
        }
    }

    /**
     * 根据异常情况更新采购单状态
     * 需要判断是部分异常还是全部异常
     * @param order 采购单，异常前阶段从这里取当前状态
     * @param storeId 门店ID（可选，门店上报异常时传入；不传则表示整单异常）
     */
    private void updateOrderStatusByAbnormal(PurchaseOrder order, Long storeId) {
        capturePreAbnormalStage(order);
        Long orderId = order.getId();

        PurchaseOrderItem updateItem = new PurchaseOrderItem();
        updateItem.setPickingStatus(StatusEnum.ReceivingStatus.EXCEPTION.getValue());
        
        if (storeId != null) {
            // 门店上报异常：只将该门店尚未收货的采购明细置为异常，避免覆盖已收货结果
            purchaseOrderItemMapper.update(updateItem,
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .eq(PurchaseOrderItem::getOrderId, orderId)
                            .eq(PurchaseOrderItem::getStoreId, storeId)
                            .notIn(PurchaseOrderItem::getPickingStatus,
                                    StatusEnum.ReceivingStatus.RECEIVED.getValue(),
                                    StatusEnum.ReceivingStatus.PARTIALLY_RECEIVED.getValue()));
            log.info("[更新门店采购明细状态] 订单ID: {}, 门店ID: {}, 状态更新为异常", orderId, storeId);
        } else {
            // 不传门店ID：将整个订单中尚未收货的采购明细置为异常状态（整单异常）
            purchaseOrderItemMapper.update(updateItem,
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .eq(PurchaseOrderItem::getOrderId, orderId)
                            .notIn(PurchaseOrderItem::getPickingStatus,
                                    StatusEnum.ReceivingStatus.RECEIVED.getValue(),
                                    StatusEnum.ReceivingStatus.PARTIALLY_RECEIVED.getValue()));
            log.info("[更新整单采购明细状态] 订单ID: {}, 未收货明细状态更新为异常", orderId);
        }
        
        // 综合所有门店情况更新采购单状态（使用统一逻辑）
        receivingStatusUpdater.update(orderId);
    }

    /**
     * 记录异常前履约阶段：只在订单尚未进入收货环节且首次上报异常时写入，
     * 异常全部解除后由状态推进器恢复该阶段并清空
     */
    private void capturePreAbnormalStage(PurchaseOrder order) {
        String status = order.getStatus();
        if (order.getPreAbnormalStatus() != null || !PRE_ABNORMAL_STAGES.contains(status)) {
            return;
        }
        PurchaseOrder update = new PurchaseOrder();
        update.setId(order.getId());
        update.setPreAbnormalStatus(status);
        purchaseOrderMapper.updateById(update);
        order.setPreAbnormalStatus(status);
        log.info("[异常前阶段] 订单ID: {}, 记录阶段: {}", order.getId(), status);
    }

    /**
     * 自动创建异常记录
     */
    public void safeAutoCreateAbnormal(PurchaseOrder order, String type, String description) {
        try {
            transactionTemplate.executeWithoutResult(status ->
                    autoCreateAbnormal(order, type, description));
        } catch (Exception e) {
            // 单张订单失败不中断整批检测
            log.error("[自动异常] 采购单{}标记异常失败", order.getId(), e);
        }
    }

    private void autoCreateAbnormal(PurchaseOrder order, String type, String description) {
        // 定时任务读到的采购单可能已被处理，加锁后再基于最新数据判断
        PurchaseOrder lockedOrder = purchaseOrderMapper.selectByIdForUpdate(order.getId());
        if (lockedOrder == null) {
            return;
        }

        // 检查是否已有未处理的同类型异常
        Long count = abnormalMapper.selectCount(
                new LambdaQueryWrapper<PurchaseOrderAbnormal>()
                        .eq(PurchaseOrderAbnormal::getOrderId, order.getId())
                        .eq(PurchaseOrderAbnormal::getAbnormalType, type)
                        .in(PurchaseOrderAbnormal::getAbnormalStatus,
                                StatusEnum.AbnormalStatus.PENDING.getCode(),
                                StatusEnum.AbnormalStatus.PROCESSING.getCode())
        );

        if (count > 0) {
            return; // 已有未处理异常，不重复创建
        }

        PurchaseOrderAbnormal abnormal = insertAbnormal(order.getId(), null, type, description,
                null, null, 0L, "系统");

        // 获取采购单关联的所有门店ID（通过采购单明细表）
        List<PurchaseOrderItem> orderItems = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, order.getId())
                        .isNotNull(PurchaseOrderItem::getStoreId)
        );
        
        Set<Long> storeIds = orderItems.stream()
                .map(PurchaseOrderItem::getStoreId)
                .filter(storeId -> storeId != null)
                .collect(Collectors.toSet());

        // 为每个门店创建异常收货记录（系统自动创建整单异常）
        Map<Long, String> storeNameMap = storeIds.isEmpty() ? Collections.emptyMap()
                : storeMapper.selectBatchIds(storeIds).stream()
                        .collect(Collectors.toMap(Store::getId, Store::getStoreName, (a, b) -> a));
        for (Long storeId : storeIds) {
            saveAbnormalReceivingRecord(order.getId(), storeId, storeNameMap.get(storeId),
                    "[系统自动] " + description, 0L, "系统");
        }

        // 更新订单状态（需要判断是部分异常还是全部异常）- 系统自动创建不传门店ID
        updateOrderStatusByAbnormal(lockedOrder, null);

        // 发送通知
        sysNotificationService.notifyAbnormal(order.getSupplierId(), order.getOrderNo());

        log.warn("[自动异常] 采购单{}自动标记异常，类型: {}", order.getId(), type);
    }
}
