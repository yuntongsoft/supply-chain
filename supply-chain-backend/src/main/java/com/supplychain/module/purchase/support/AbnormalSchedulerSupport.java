package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import com.supplychain.module.purchase.mapper.PurchaseOrderAbnormalMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.system.service.SysNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 采购单异常定时任务支撑：逾期订单自动标记异常与超时异常升级
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AbnormalSchedulerSupport {

    /**
     * 采购单异常 Mapper
     */
    private final PurchaseOrderAbnormalMapper abnormalMapper;
    /**
     * 采购单 Mapper
     */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /**
     * 系统通知服务，异常升级时提醒相关方
     */
    private final SysNotificationService sysNotificationService;
    /**
     * 分布式锁，避免定时任务在多实例下重复执行
     */
    private final DistributedLock distributedLock; // 分布式锁
    /** 事务模板，锁内执行，事务提交后才释放锁 */
    private final TransactionTemplate transactionTemplate;
    /**
     * 异常提交支撑，逾期订单按单条隔离自动创建异常
     */
    private final AbnormalSubmitSupport abnormalSubmitSupport;

    /**
     * 定时检测逾期订单（每日 2 点）：配货超 24 小时、发货超 48 小时的订单自动标记异常
     * <p>
     * 执行前获取分布式锁，避免多实例重复处理
     * </p>
     */
    public void checkOverdueOrders() {
        boolean executed = distributedLock.tryExecuteWithLock("checkOverdueOrders", this::doCheckOverdueOrders);
        if (!executed) {
            log.warn("[定时任务] 其他实例正在执行逾期订单检测，跳过本次调度");
        }
    }

    private void doCheckOverdueOrders() {
        log.info("[定时任务] 开始检测逾期订单");
        try {
            //查询超过24小时未配货的订单
            List<PurchaseOrder> overduePickingOrders = purchaseOrderMapper.selectList(
                    new LambdaQueryWrapper<PurchaseOrder>()
                            .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue())
                            .lt(PurchaseOrder::getCreateTime, LocalDateTime.now().minusHours(24))
                            .eq(PurchaseOrder::getDeleted, 0)
            );

            for (PurchaseOrder order : overduePickingOrders) {
                abnormalSubmitSupport.safeAutoCreateAbnormal(order, StatusEnum.AbnormalType.OVERDUE_PICKING.getCode(),
                        "订单超过24小时未配货，系统自动标记异常");
            }

            //查询超过48小时未发货的订单
            List<PurchaseOrder> overdueShippingOrders = purchaseOrderMapper.selectList(
                    new LambdaQueryWrapper<PurchaseOrder>()
                            .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.PICKED.getValue())
                            .lt(PurchaseOrder::getUpdateTime, LocalDateTime.now().minusHours(48))
                            .eq(PurchaseOrder::getDeleted, 0)
            );

            for (PurchaseOrder order : overdueShippingOrders) {
                abnormalSubmitSupport.safeAutoCreateAbnormal(order, StatusEnum.AbnormalType.OVERDUE_SHIPPING.getCode(),
                        "订单配货完成后超过48小时未发货，系统自动标记异常");
            }

            log.info("[定时任务] 逾期订单检测完成，逾期未配货: {} 个，逾期未发货: {} 个",
                    overduePickingOrders.size(), overdueShippingOrders.size());
        } catch (Exception e) {
            log.error("[定时任务] 逾期订单检测失败", e);
        }
    }

    /**
     * 定时升级异常（每 4 小时）：超过 48 小时仍待处理的异常置为升级状态并累加升级次数
     * <p>
     * 执行前获取分布式锁，避免多实例重复处理
     * </p>
     */
    public void escalateAbnormals() {
        boolean executed = distributedLock.tryExecuteWithLock("escalateAbnormals", () ->
                transactionTemplate.executeWithoutResult(status -> doEscalateAbnormals()));
        if (!executed) {
            log.warn("[定时任务] 其他实例正在执行异常升级检测，跳过本次调度");
        }
    }

    private void doEscalateAbnormals() {
        log.info("[定时任务] 开始检测需升级的异常");
        try {
            // 查询超过48小时未处理的异常
            List<PurchaseOrderAbnormal> pendingAbnormals = abnormalMapper.selectList(
                    new LambdaQueryWrapper<PurchaseOrderAbnormal>()
                            .eq(PurchaseOrderAbnormal::getAbnormalStatus, StatusEnum.AbnormalStatus.PENDING.getCode())
                            .lt(PurchaseOrderAbnormal::getCreateTime, LocalDateTime.now().minusHours(48))
            );

            // 批量取采购单号，避免升级循环内逐条查询
            Set<Long> orderIds = pendingAbnormals.stream()
                    .map(PurchaseOrderAbnormal::getOrderId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Map<Long, String> orderNoMap = orderIds.isEmpty() ? Collections.emptyMap()
                    : purchaseOrderMapper.selectBatchIds(orderIds).stream()
                            .filter(order -> order.getOrderNo() != null)
                            .collect(Collectors.toMap(PurchaseOrder::getId, PurchaseOrder::getOrderNo));

            for (PurchaseOrderAbnormal abnormal : pendingAbnormals) {
                try {
                    // 升级异常
                    abnormal.setAbnormalStatus(StatusEnum.AbnormalStatus.ESCALATED.getCode());
                    abnormal.setEscalationCount(abnormal.getEscalationCount() != null ?
                            abnormal.getEscalationCount() + 1 : 1);
                    abnormal.setLastEscalationTime(LocalDateTime.now());
                    abnormalMapper.updateById(abnormal);

                    String orderNo = orderNoMap.get(abnormal.getOrderId());
                    if (orderNo != null) {
                        sysNotificationService.notifyAbnormalEscalated(orderNo, abnormal.getEscalationCount());
                    }
                    log.warn("[异常升级] 异常ID: {}, 升级次数: {}", abnormal.getId(), abnormal.getEscalationCount());
                } catch (Exception e) {
                    // 单条失败不影响后续异常升级
                    log.error("[异常升级] 异常ID: {} 升级失败", abnormal.getId(), e);
                }
            }

            log.info("[定时任务] 异常升级检测完成，升级数量: {}", pendingAbnormals.size());
        } catch (Exception e) {
            log.error("[定时任务] 异常升级检测失败", e);
        }
    }
}
