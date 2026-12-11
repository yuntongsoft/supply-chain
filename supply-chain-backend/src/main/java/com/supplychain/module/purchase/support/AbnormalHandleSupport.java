package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.finance.dto.LedgerMoveDTO;
import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderAbnormalMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.vo.AdminAbnormalHandleVO;
import com.supplychain.module.store.entity.ReceivingItem;
import com.supplychain.module.store.entity.ReceivingRecord;
import com.supplychain.module.store.mapper.ReceivingItemMapper;
import com.supplychain.module.store.mapper.ReceivingRecordMapper;
import com.supplychain.module.supplier.service.SupplierManagementService;
import com.supplychain.module.system.service.SysNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 采购单异常处理支撑：按处理方式执行退款、赔偿、终止重采与状态回写
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AbnormalHandleSupport {

    /**
     * 采购单异常 Mapper
     */
    private final PurchaseOrderAbnormalMapper abnormalMapper;
    /**
     * 采购单 Mapper
     */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /**
     * 采购单明细 Mapper，异常处理时按门店维度更新明细的配货状态
     */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    /**
     * 收货记录 Mapper，异常解除后恢复收货记录
     */
    private final ReceivingRecordMapper receivingRecordMapper;
    /**
     * 收货明细 Mapper，删除异常占位收货记录时同步清理其明细
     */
    private final ReceivingItemMapper receivingItemMapper;
    /**
     * 供应商管理服务，异常处理后重新计算供应商评分
     */
    private final SupplierManagementService supplierManagementService;
    /**
     * 系统通知服务，终止重采时通知门店重新要货
     */
    private final SysNotificationService sysNotificationService;
    /**
     * 采购单收货状态推进器，与门店收货链路共用同一套状态规则
     */
    private final PurchaseOrderReceivingStatusUpdater receivingStatusUpdater;
    /**
     * 往来台账写入口，结案时的退款与赔偿要登成折让冲减应付
     */
    private final LedgerSupport ledgerSupport;

    /**
     * 管理员处理异常：按处理方式（0-线上沟通 1-终止重采 2-部分退款 3-全额退款 4-赔偿）
     * 执行对应业务逻辑，随后将异常置为已解决并记录退款、赔偿与处理备注
     *
     * @param abnormalId 异常记录 ID
     * @param vo         处理参数，含处理方式、退款金额、赔偿金额与备注
     */
    public void adminHandleAbnormal(Long abnormalId, AdminAbnormalHandleVO vo) {
        log.info("[管理员处理异常] 异常ID: {}, 处理方式: {}", abnormalId, vo.getHandleMethod());

        // 行锁串行化处理：并发提交时后来者会等前一事务提交，再读到已解决状态而被状态校验拦下
        PurchaseOrderAbnormal abnormal = abnormalMapper.selectOne(
                new LambdaQueryWrapper<PurchaseOrderAbnormal>()
                        .eq(PurchaseOrderAbnormal::getId, abnormalId)
                        .last("FOR UPDATE"));
        if (abnormal == null) {
            throw new BusinessException("ABNORMAL_NOT_FOUND", "异常记录不存在");
        }

        PurchaseOrder order = purchaseOrderMapper.selectByIdForUpdate(abnormal.getOrderId());
        if (order == null) {
            throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
        }

        String status = abnormal.getAbnormalStatus();
        boolean handleable = StatusEnum.AbnormalStatus.PENDING.getCode().equals(status)
                || StatusEnum.AbnormalStatus.PROCESSING.getCode().equals(status)
                || StatusEnum.AbnormalStatus.ESCALATED.getCode().equals(status);
        if (!handleable) {
            throw new BusinessException("ABNORMAL_STATUS_NOT_HANDLEABLE", "当前状态不允许处理，请刷新后重试");
        }
        validateAmount(vo.getRefundAmount(), order.getTotalAmount(), "退款金额");
        validateAmount(vo.getCompensationAmount(), order.getTotalAmount(), "赔偿金额");

        Integer handleMethod = vo.getHandleMethod();
        String resolveMethod = StatusEnum.AbnormalHandleMethod.getLabel(handleMethod);
        boolean terminalRefund = false;

        switch (handleMethod) {
            case 0: // 线上沟通解决
                handleOnlineCommunication(abnormal, order, vo);
                break;
            case 1: // 终止并重新采购
                handleTerminateAndRepurchase(abnormal, order, vo);
                break;
            case 2: // 部分退款
                handlePartialRefund(abnormal, order, vo);
                break;
            case 3: // 全额退款
                terminalRefund = handleFullRefund(abnormal, order, vo);
                break;
            case 4: // 赔偿处理
                handleCompensation(abnormal, order, vo);
                break;
            default:
                throw new BusinessException("INVALID_HANDLE_METHOD", "无效的处理方式");
        }

        abnormal.setAbnormalStatus(StatusEnum.AbnormalStatus.RESOLVED.getCode());
        abnormal.setResolveTime(LocalDateTime.now());
        abnormal.setResolveMethod(resolveMethod);
        abnormal.setAdminRemark(vo.getAdminRemark());
        abnormal.setAdminHandleTime(LocalDateTime.now());
        // 金额只在对应的处理方式下成立：换过处理方式后表单里残留的数不能被当成这次的结论，
        // 否则一次「线上沟通解决」会按那笔残留金额把应付台账冲出一笔没发生过的折让
        boolean withRefund = handleMethod == 2 || handleMethod == 3;
        boolean withCompensation = handleMethod == 4;
        abnormal.setRefundAmount(withRefund && vo.getRefundAmount() != null
                ? vo.getRefundAmount() : BigDecimal.ZERO);
        abnormal.setCompensationAmount(withCompensation && vo.getCompensationAmount() != null
                ? vo.getCompensationAmount() : BigDecimal.ZERO);
        abnormalMapper.updateById(abnormal);

        recordAllowanceEntry(order, abnormal);

        // 收货结果落定的处理方式收口门店收货状态；整单终止/整单退款是终态，不做回算
        if (handleMethod == 0 || handleMethod == 2 || handleMethod == 4) {
            settleReceiptOnResolve(order.getId(), abnormal.getStoreId());
            receivingStatusUpdater.update(order.getId());
        } else if (handleMethod == 3 && !terminalRefund) {
            releaseStoreHold(order.getId(), abnormal.getStoreId());
            receivingStatusUpdater.update(order.getId());
        }

        // 重新计算供应商评分
        supplierManagementService.recalculateSupplierStats(order.getSupplierId());

        log.info("[管理员处理异常] 完成");
    }

    /**
     * 结案时的退款与赔偿登成折让分录冲减应付：破损已经按「实收减破损」排除在收货分录之外，
     * 这里再把供应商赔的钱冲掉，否则索赔金额会被收货与退货的差额吞掉，账面看不出发生过折让
     */
    private void recordAllowanceEntry(PurchaseOrder order, PurchaseOrderAbnormal abnormal) {
        BigDecimal relief = nvl(abnormal.getRefundAmount()).add(nvl(abnormal.getCompensationAmount()));
        if (relief.signum() <= 0) {
            return;
        }
        if (order.getSupplierId() == null) {
            log.warn("[异常折让] 采购单{}缺供应商，退款与赔偿 {} 无法入往来台账", order.getId(), relief.toPlainString());
            return;
        }
        LocalDateTime resolveTime = abnormal.getResolveTime() != null
                ? abnormal.getResolveTime() : abnormal.getAdminHandleTime();
        ledgerSupport.record(LedgerMoveDTO.builder()
                .entryType(StatusEnum.LedgerEntryType.ALLOWANCE.getValue())
                .partyId(order.getSupplierId())
                .partyName(order.getSupplierName())
                .amount(DecimalScale.amount(relief).negate())
                .bizDate(resolveTime == null ? LocalDate.now() : resolveTime.toLocalDate())
                .orderId(order.getId())
                .sourceType(LedgerSupport.SRC_ABNORMAL)
                .sourceId(abnormal.getId())
                .sourceNo(order.getOrderNo())
                .eventTime(resolveTime)
                .operatorId(LoginUserUtil.getOperatorId())
                .operatorName(LoginUserUtil.getOperatorName())
                .remark("履约异常结案，退款与赔偿冲减应付")
                .build());
    }

    /**
     * 线上沟通解决
     * 根据异常记录的门店ID恢复对应的采购明细状态，并重新计算订单状态
     */
    private void handleOnlineCommunication(PurchaseOrderAbnormal abnormal, PurchaseOrder order, AdminAbnormalHandleVO vo) {
        abnormal.setAbnormalStatus(StatusEnum.AbnormalStatus.RESOLVED.getCode());
        abnormal.setHandleResult("线上沟通解决，已恢复正常");
        abnormalMapper.updateById(abnormal);

        log.info("[线上沟通解决] 采购单{}异常结案，待收口收货状态", order.getId());
    }

    /**
     * 异常结案后收口收货状态：
     * 有实际收货明细的明细按实收数量落为已收货/部分收货，仅为异常占位、从未收货的明细恢复待收货。
     * 真实收货记录保留，门店仍能在收货页看到实收与破损数量。
     * 同一门店还有未解除的异常时保留占位记录与明细状态，避免兄弟异常被提前清掉。
     *
     * @param orderId 采购单 ID
     * @param storeId 门店 ID；为空时处理整单
     */
    private void settleReceiptOnResolve(Long orderId, Long storeId) {
        List<PurchaseOrderAbnormal> openAbnormals = openAbnormals(orderId);
        boolean orderWideHold = openAbnormals.stream().anyMatch(open -> open.getStoreId() == null);
        Set<Long> heldStores = openAbnormals.stream()
                .map(PurchaseOrderAbnormal::getStoreId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (orderWideHold || (storeId != null && heldStores.contains(storeId))) {
            log.info("[异常结案收口] 订单{}仍有未解除异常，暂不恢复收货状态", orderId);
            return;
        }

        List<ReceivingRecord> records = receivingRecordMapper.selectList(
                        new LambdaQueryWrapper<ReceivingRecord>()
                                .eq(ReceivingRecord::getOrderId, orderId)
                                .eq(storeId != null, ReceivingRecord::getStoreId, storeId))
                .stream()
                .filter(record -> !heldStores.contains(record.getStoreId()))
                .toList();
        for (ReceivingRecord record : records) {
            if (Integer.valueOf(1).equals(record.getAbnormalPlaceholder())) {
                // 仅为上报异常而建的占位记录，没有实际收货，解除后删除
                receivingItemMapper.delete(new LambdaQueryWrapper<ReceivingItem>()
                        .eq(ReceivingItem::getReceivingId, record.getId()));
                receivingRecordMapper.deleteById(record.getId());
                continue;
            }
            if (!StatusEnum.ReceivingStatus.EXCEPTION.getValue().equals(record.getStatus())) {
                continue;
            }
            // 真实收货记录只撤销异常标记：有异常前状态的按原状态恢复，否则视为已收货
            String restoreStatus = record.getPreAbnormalStatus() != null
                    ? record.getPreAbnormalStatus()
                    : StatusEnum.ReceivingStatus.RECEIVED.getValue();
            receivingRecordMapper.update(null, new LambdaUpdateWrapper<ReceivingRecord>()
                    .set(ReceivingRecord::getStatus, restoreStatus)
                    .set(ReceivingRecord::getPreAbnormalStatus, null)
                    .eq(ReceivingRecord::getId, record.getId()));
        }

        Map<Long, BigDecimal> receivedByItem = new HashMap<>();
        if (!records.isEmpty()) {
            List<Long> recordIds = records.stream().map(ReceivingRecord::getId).toList();
            receivingItemMapper.selectList(new LambdaQueryWrapper<ReceivingItem>()
                            .in(ReceivingItem::getReceivingId, recordIds))
                    .forEach(item -> receivedByItem.merge(item.getOrderItemId(),
                            item.getActualQuantity() != null ? item.getActualQuantity() : BigDecimal.ZERO,
                            BigDecimal::add));
        }

        List<PurchaseOrderItem> orderItems = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, orderId)
                        .eq(storeId != null, PurchaseOrderItem::getStoreId, storeId)
                        .notIn(!heldStores.isEmpty(), PurchaseOrderItem::getStoreId, heldStores));
        for (PurchaseOrderItem orderItem : orderItems) {
            BigDecimal received = receivedByItem.get(orderItem.getId());
            PurchaseOrderItem updateItem = new PurchaseOrderItem();
            updateItem.setId(orderItem.getId());
            if (received == null) {
                updateItem.setPickingStatus(StatusEnum.ReceivingStatus.PENDING_RECEIVE.getValue());
            } else if (orderItem.getQuantity() != null && received.compareTo(orderItem.getQuantity()) >= 0) {
                updateItem.setPickingStatus(StatusEnum.ReceivingStatus.RECEIVED.getValue());
            } else {
                updateItem.setPickingStatus(StatusEnum.ReceivingStatus.PARTIALLY_RECEIVED.getValue());
            }
            purchaseOrderItemMapper.updateById(updateItem);
        }
        log.info("[异常结案收口] 订单ID: {}, 门店ID: {}", orderId, storeId);
    }

    /**
     * 管理员关闭异常工单：恢复异常前的收货状态并回算采购单，避免剩余门店无法继续履约
     *
     * @param abnormalId 异常记录 ID
     * @param reason     关闭原因
     */
    public void closeAbnormal(Long abnormalId, String reason) {
        PurchaseOrderAbnormal abnormal = abnormalMapper.selectOne(
                new LambdaQueryWrapper<PurchaseOrderAbnormal>()
                        .eq(PurchaseOrderAbnormal::getId, abnormalId)
                        .last("FOR UPDATE"));
        if (abnormal == null) {
            throw new BusinessException("ABNORMAL_NOT_FOUND", "异常记录不存在");
        }
        String status = abnormal.getAbnormalStatus();
        boolean closable = StatusEnum.AbnormalStatus.PENDING.getCode().equals(status)
                || StatusEnum.AbnormalStatus.PROCESSING.getCode().equals(status)
                || StatusEnum.AbnormalStatus.ESCALATED.getCode().equals(status);
        if (!closable) {
            throw new BusinessException("ABNORMAL_STATUS_NOT_CLOSABLE", "当前状态不允许关闭工单");
        }
        PurchaseOrder order = purchaseOrderMapper.selectByIdForUpdate(abnormal.getOrderId());
        if (order == null) {
            throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
        }

        String trimmedReason = reason == null ? "" : reason.trim();
        abnormal.setAbnormalStatus(StatusEnum.AbnormalStatus.CLOSED.getCode());
        abnormal.setResolveMethod("人工关闭");
        abnormal.setResolveTime(LocalDateTime.now());
        abnormal.setAdminRemark(trimmedReason.isEmpty() ? "人工关闭，不再跟进" : trimmedReason);
        abnormal.setAdminHandleTime(LocalDateTime.now());
        abnormalMapper.updateById(abnormal);

        // 先落工单状态再收口，兄弟异常判定才不会把当前工单算作未解除
        settleReceiptOnResolve(order.getId(), abnormal.getStoreId());

        receivingStatusUpdater.update(order.getId());

        log.info("[管理员关闭异常] 异常ID: {}, 原因: {}", abnormalId, abnormal.getAdminRemark());
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /**
     * 校验退款/赔偿金额：不允许负数，且不能超过订单金额
     */
    private void validateAmount(BigDecimal amount, BigDecimal orderAmount, String label) {
        if (amount == null) {
            return;
        }
        if (amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("INVALID_AMOUNT", label + "不能为负数");
        }
        if (orderAmount != null && amount.compareTo(orderAmount) > 0) {
            throw new BusinessException("INVALID_AMOUNT", label + "不能超过订单金额");
        }
    }

    /**
     * 终止并重新采购
     */
    private void handleTerminateAndRepurchase(PurchaseOrderAbnormal abnormal, PurchaseOrder order, AdminAbnormalHandleVO vo) {
        markTerminalAbnormal(order, "异常处理：终止并重新采购。"
                + (vo.getAdminRemark() != null ? vo.getAdminRemark() : ""));

        //获取该采购单关联的所有门店ID（通过采购单明细表）
        List<PurchaseOrderItem> orderItems = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, order.getId())
                        .isNotNull(PurchaseOrderItem::getStoreId)
        );
        
        Set<Long> storeIds = orderItems.stream()
                .map(PurchaseOrderItem::getStoreId)
                .filter(storeId -> storeId != null)
                .collect(Collectors.toSet());

        //通知所有相关门店：原采购单已终止，需要重新发起要货申请
        for (Long storeId : storeIds) {
            sysNotificationService.notifyStoreReorderRequest(
                    storeId,
                    order.getOrderNo(),
                    abnormal.getDescription()
            );
        }
        
        log.warn("[终止重采] 采购单{}已终止，供应商：{}，原因：{}",
                order.getOrderNo(), order.getSupplierName(), abnormal.getDescription());
        log.info("[终止重采] 已通知 {} 个门店重新发起要货申请，门店ID: {}", storeIds.size(), storeIds);
        log.info("[终止重采] 建议操作：");
        log.info("[终止重采]   - 如需调整数量/规格/供应商 → 门店前往【我的】->【新建要货单】重新提交");
        log.info("[终止重采]   - 如无需调整 → 管理员可手动复制原订单快速重新下单");
    }

    /**
     * 部分退款
     */
    private void handlePartialRefund(PurchaseOrderAbnormal abnormal, PurchaseOrder order, AdminAbnormalHandleVO vo) {
        // 标记退款状态，记录退款金额和说明
        String refundDesc = String.format("部分退款处理：退款金额 %.2f 元。%s",
                vo.getRefundAmount() != null ? vo.getRefundAmount() : 0,
                vo.getAdminRemark() != null ? vo.getAdminRemark() : "");
        
        PurchaseOrder orderUpdate = new PurchaseOrder();
        orderUpdate.setId(order.getId());
        orderUpdate.setRemark(refundDesc);
        purchaseOrderMapper.updateById(orderUpdate);

        log.info("[部分退款] 采购单{}，退款金额: {}，备注: {}",
                order.getId(), vo.getRefundAmount(), vo.getAdminRemark());
    }

    /**
     * 全额退款
     * 整单退款后订单保持履约异常，不做状态回算；
     * 多门店订单只退其中一家时解除该门店占位，剩余门店继续履约
     *
     * @return true 表示整单进入异常终态
     */
    private boolean handleFullRefund(PurchaseOrderAbnormal abnormal, PurchaseOrder order, AdminAbnormalHandleVO vo) {
        Long storeId = abnormal.getStoreId();
        String remark = vo.getAdminRemark() != null ? vo.getAdminRemark() : "";
        String refundDesc;

        if (storeId != null) {
            refundDesc = String.format("全额退款处理（门店%d）：退款金额 %.2f 元（订单总金额）。%s",
                    storeId,
                    order.getTotalAmount(),
                    remark);

            // 门店级别全额退款：将该门店的采购明细置为异常状态
            PurchaseOrderItem updateItem = new PurchaseOrderItem();
            updateItem.setPickingStatus(StatusEnum.ReceivingStatus.EXCEPTION.getValue());
            purchaseOrderItemMapper.update(updateItem,
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .eq(PurchaseOrderItem::getOrderId, order.getId())
                            .eq(PurchaseOrderItem::getStoreId, storeId));

            log.info("[全额退款] 门店{}的采购明细已置为异常状态，订单ID: {}", storeId, order.getId());

            // 还有其他门店的商品时保留履约，退款门店的占位记录在工单落定后解除
            Long otherStoreItemCount = purchaseOrderItemMapper.selectCount(
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .eq(PurchaseOrderItem::getOrderId, order.getId())
                            .ne(PurchaseOrderItem::getStoreId, storeId));
            if (otherStoreItemCount != null && otherStoreItemCount > 0) {
                PurchaseOrder remarkUpdate = new PurchaseOrder();
                remarkUpdate.setId(order.getId());
                remarkUpdate.setRemark(refundDesc);
                purchaseOrderMapper.updateById(remarkUpdate);
                log.info("[全额退款] 门店{}退款，剩余门店继续履约，订单ID: {}", storeId, order.getId());
                return false;
            }
        } else {
            refundDesc = String.format("全额退款处理：退款金额 %.2f 元（订单总金额）。%s",
                    order.getTotalAmount(),
                    remark);

            // 整单级别全额退款：将所有采购明细置为异常状态
            PurchaseOrderItem updateItem = new PurchaseOrderItem();
            updateItem.setPickingStatus(StatusEnum.ReceivingStatus.EXCEPTION.getValue());
            purchaseOrderItemMapper.update(updateItem,
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .eq(PurchaseOrderItem::getOrderId, order.getId()));

            log.info("[全额退款] 订单ID: {} 的所有采购明细已置为异常状态", order.getId());
        }

        markTerminalAbnormal(order, refundDesc);
        log.info("[全额退款] 采购单{}，退款金额: {}（订单总金额），备注: {}",
                order.getId(), order.getTotalAmount(), vo.getAdminRemark());
        return true;
    }

    /**
     * 整单终止：订单保持履约异常，清空异常前阶段，避免后续状态回算把订单恢复成正常态
     */
    private void markTerminalAbnormal(PurchaseOrder order, String remark) {
        PurchaseOrder orderUpdate = new PurchaseOrder();
        orderUpdate.setId(order.getId());
        orderUpdate.setStatus(StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue());
        orderUpdate.setRemark(remark);
        purchaseOrderMapper.updateById(orderUpdate);
        clearPreAbnormalStage(order.getId());
    }

    private void clearPreAbnormalStage(Long orderId) {
        purchaseOrderMapper.update(null, new LambdaUpdateWrapper<PurchaseOrder>()
                .eq(PurchaseOrder::getId, orderId)
                .set(PurchaseOrder::getPreAbnormalStatus, null));
    }

    private List<PurchaseOrderAbnormal> openAbnormals(Long orderId) {
        return abnormalMapper.selectList(new LambdaQueryWrapper<PurchaseOrderAbnormal>()
                .eq(PurchaseOrderAbnormal::getOrderId, orderId)
                .in(PurchaseOrderAbnormal::getAbnormalStatus,
                        StatusEnum.AbnormalStatus.PENDING.getCode(),
                        StatusEnum.AbnormalStatus.PROCESSING.getCode(),
                        StatusEnum.AbnormalStatus.ESCALATED.getCode()));
    }

    /**
     * 解除门店的异常占位记录：该门店仍有未解除异常时保留，等最后一个工单落定再清
     */
    private void releaseStoreHold(Long orderId, Long storeId) {
        if (storeId == null) {
            return;
        }
        boolean stillHeld = openAbnormals(orderId).stream()
                .anyMatch(open -> open.getStoreId() == null || storeId.equals(open.getStoreId()));
        if (stillHeld) {
            log.info("[全额退款] 门店{}仍有未解除异常，保留异常占位记录，订单ID: {}", storeId, orderId);
            return;
        }
        ReceivingRecord placeholder = receivingRecordMapper.selectOne(
                new LambdaQueryWrapper<ReceivingRecord>()
                        .eq(ReceivingRecord::getOrderId, orderId)
                        .eq(ReceivingRecord::getStoreId, storeId)
                        .eq(ReceivingRecord::getAbnormalPlaceholder, 1)
                        .last("LIMIT 1"));
        if (placeholder == null) {
            return;
        }
        receivingItemMapper.delete(new LambdaQueryWrapper<ReceivingItem>()
                .eq(ReceivingItem::getReceivingId, placeholder.getId()));
        receivingRecordMapper.deleteById(placeholder.getId());
        log.info("[全额退款] 门店{}异常占位记录已解除，订单ID: {}", storeId, orderId);
    }

    /**
     * 赔偿处理
     */
    private void handleCompensation(PurchaseOrderAbnormal abnormal, PurchaseOrder order, AdminAbnormalHandleVO vo) {
        // 标记赔偿状态，记录赔偿金额和说明
        String compensationDesc = String.format("赔偿处理：赔偿金额 %.2f 元。%s",
                vo.getCompensationAmount() != null ? vo.getCompensationAmount() : 0,
                vo.getAdminRemark() != null ? vo.getAdminRemark() : "");
        
        PurchaseOrder orderUpdate = new PurchaseOrder();
        orderUpdate.setId(order.getId());
        orderUpdate.setRemark(compensationDesc);
        purchaseOrderMapper.updateById(orderUpdate);

        log.info("[赔偿处理] 采购单{}，赔偿金额: {}，备注: {}",
                order.getId(), vo.getCompensationAmount(), vo.getAdminRemark());
    }
}
