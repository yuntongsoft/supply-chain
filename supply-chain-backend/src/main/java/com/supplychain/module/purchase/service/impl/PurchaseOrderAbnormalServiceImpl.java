package com.supplychain.module.purchase.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.purchase.dto.PurchaseOrderAbnormalDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderAbnormalStatisticsDTO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import com.supplychain.module.purchase.mapper.PurchaseOrderAbnormalMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.service.PurchaseOrderAbnormalService;
import com.supplychain.module.purchase.support.AbnormalHandleSupport;
import com.supplychain.module.purchase.support.AbnormalQuerySupport;
import com.supplychain.module.purchase.support.AbnormalSchedulerSupport;
import com.supplychain.module.purchase.support.AbnormalSubmitSupport;
import com.supplychain.module.purchase.support.PurchaseOrderReceivingStatusUpdater;
import com.supplychain.module.purchase.vo.AdminAbnormalHandleVO;
import com.supplychain.module.purchase.vo.StoreAbnormalSubmitVO;
import com.supplychain.module.purchase.vo.SupplierAbnormalResponseVO;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.system.dto.AdminUserDTO;
import com.supplychain.module.system.service.SysNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 采购单异常 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-22
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PurchaseOrderAbnormalServiceImpl implements PurchaseOrderAbnormalService {

    /**
     * 采购单异常 Mapper
     */
    private final PurchaseOrderAbnormalMapper abnormalMapper;
    /**
     * 采购单 Mapper
     */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /**
     * 系统通知服务，异常响应后通知门店
     */
    private final SysNotificationService sysNotificationService;
    /**
     * 采购单收货状态推进器，与门店收货链路共用同一套状态规则
     */
    private final PurchaseOrderReceivingStatusUpdater receivingStatusUpdater;
    /**
     * 异常提交支撑，门店提报与管理员标记异常
     */
    private final AbnormalSubmitSupport abnormalSubmitSupport;
    /**
     * 异常处理支撑，管理员按处理方式办结异常
     */
    private final AbnormalHandleSupport abnormalHandleSupport;
    /**
     * 异常查询支撑，异常分页、详情与统计
     */
    private final AbnormalQuerySupport abnormalQuerySupport;
    /**
     * 异常定时任务支撑，逾期检测与异常升级
     */
    private final AbnormalSchedulerSupport abnormalSchedulerSupport;

    /**
     * 门店提报异常：校验采购单状态与重复异常，写入异常记录和异常收货记录，
     * 再同步更新采购单状态、通知供应商并重算供应商评分
     *
     * @param orderId 采购单 ID
     * @param vo      异常提交参数，含异常类型、描述与佐证材料
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void submitAbnormal(Long orderId, StoreAbnormalSubmitVO vo) {
        abnormalSubmitSupport.submitAbnormal(orderId, vo);
    }

    /**
     * 管理员主动标记整单异常：为采购单涉及的每个门店各生成一条异常收货记录，
     * 同时通知门店与供应商，并将采购单置为异常相关状态
     *
     * @param orderId 采购单 ID
     * @param vo      异常提交参数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void adminMarkAbnormal(Long orderId, StoreAbnormalSubmitVO vo) {
        abnormalSubmitSupport.adminMarkAbnormal(orderId, vo);
    }

    /**
     * 供应商响应异常：仅待处理的异常可响应，响应后状态置为处理中并记录响应内容与时间
     *
     * @param abnormalId 异常记录 ID
     * @param vo         供应商响应内容
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void supplierRespond(Long abnormalId, SupplierAbnormalResponseVO vo) {
        log.info("[供应商响应异常] 异常ID: {}", abnormalId);

        PurchaseOrderAbnormal abnormal = abnormalMapper.selectById(abnormalId);
        if (abnormal == null) {
            throw new BusinessException("ABNORMAL_NOT_FOUND", "异常记录不存在");
        }

        PurchaseOrder order = purchaseOrderMapper.selectById(abnormal.getOrderId());
        if (order == null) {
            throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
        }
        // 供应商只能响应本单异常，避免遍历 ID 操作他人异常；管理端代响应不受此限制
        Object sessionAccount = StpUtil.getTokenSession().get("account");
        if (sessionAccount instanceof SupplierAccount) {
            Long supplierId = ((SupplierAccount) sessionAccount).getSupplierId();
            if (!Objects.equals(order.getSupplierId(), supplierId)) {
                // 不区分「不存在」与「无权限」，避免暴露异常归属
                throw new BusinessException("ABNORMAL_NOT_FOUND", "异常记录不存在");
            }
        } else if (!(sessionAccount instanceof AdminUserDTO)) {
            throw new BusinessException("FORBIDDEN", "无权操作该异常");
        }

        if (!StatusEnum.AbnormalStatus.PENDING.getCode().equals(abnormal.getAbnormalStatus())) {
            throw new BusinessException("INVALID_STATUS", "异常状态不正确，无法响应");
        }

        // 更新异常状态为"处理中"
        abnormal.setAbnormalStatus(StatusEnum.AbnormalStatus.PROCESSING.getCode());
        abnormal.setSupplierResponse(vo.getResponse());
        abnormal.setSupplierResponseTime(LocalDateTime.now());
        abnormalMapper.updateById(abnormal);

        sysNotificationService.notifyAbnormalResponded(abnormal.getStoreId(), order.getOrderNo());
        log.info("[供应商响应异常] 完成");
    }

    /**
     * 管理员处理异常：按处理方式（0-线上沟通 1-终止重采 2-部分退款 3-全额退款 4-赔偿）
     * 执行对应业务逻辑，随后将异常置为已解决并记录退款、赔偿与处理备注
     *
     * @param abnormalId 异常记录 ID
     * @param vo         处理参数，含处理方式、退款金额、赔偿金额与备注
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void adminHandleAbnormal(Long abnormalId, AdminAbnormalHandleVO vo) {
        abnormalHandleSupport.adminHandleAbnormal(abnormalId, vo);
    }

    /**
     * 管理员关闭异常工单：只做状态闭环，不再触发退款/赔偿等业务处理
     *
     * @param abnormalId 异常记录 ID
     * @param reason     关闭原因
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void closeAbnormal(Long abnormalId, String reason) {
        // 与处理异常共用同一行锁，避免关闭与退款处理并发时互相覆盖状态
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

        String trimmedReason = reason == null ? "" : reason.trim();
        abnormal.setAbnormalStatus(StatusEnum.AbnormalStatus.CLOSED.getCode());
        abnormal.setResolveMethod("人工关闭");
        abnormal.setResolveTime(LocalDateTime.now());
        abnormal.setAdminRemark(trimmedReason.isEmpty() ? "人工关闭，不再跟进" : trimmedReason);
        abnormal.setAdminHandleTime(LocalDateTime.now());
        abnormalMapper.updateById(abnormal);

        // 关闭后按最新收货记录回算采购单状态，避免订单停留在过期状态
        purchaseOrderMapper.selectByIdForUpdate(abnormal.getOrderId());
        receivingStatusUpdater.update(abnormal.getOrderId());

        log.info("[管理员关闭异常] 异常ID: {}, 原因: {}", abnormalId, abnormal.getAdminRemark());
    }

    /**
     * 管理端异常分页查询，支持按状态与关键字（异常描述、单号等）过滤
     *
     * @param param          分页参数
     * @param abnormalStatus 异常状态，可为空
     * @param keyword        查询关键字，可为空
     * @return 异常分页结果
     */
    @Override
    public PageResult<PurchaseOrderAbnormalDTO> page(PageParam param, Integer abnormalStatus, String keyword) {
        return abnormalQuerySupport.page(param, abnormalStatus, keyword);
    }

    /**
     * 供应商端异常分页查询，供应商 ID 取自当前登录会话
     *
     * @param param          分页参数
     * @param abnormalStatus 异常状态，可为空
     * @param keyword        查询关键字，可为空
     * @return 当前供应商的异常分页结果
     */
    @Override
    public PageResult<PurchaseOrderAbnormalDTO> pageBySupplier(PageParam param, Integer abnormalStatus, String keyword) {
        return abnormalQuerySupport.pageBySupplier(param, abnormalStatus, keyword);
    }

    /**
     * 门店端异常分页查询，门店 ID 取自当前登录会话
     *
     * @param param          分页参数
     * @param abnormalStatus 异常状态，可为空
     * @return 当前门店的异常分页结果
     */
    @Override
    public PageResult<PurchaseOrderAbnormalDTO> pageByStore(PageParam param, Integer abnormalStatus) {
        return abnormalQuerySupport.pageByStore(param, abnormalStatus);
    }

    /**
     * 查询异常详情，异常不存在时抛出业务异常
     *
     * @param id 异常记录 ID
     * @return 异常详情，含关联采购单的单号与供应商名称
     */
    @Override
    public PurchaseOrderAbnormalDTO getById(Long id) {
        return abnormalQuerySupport.getById(id);
    }

    /**
     * 查询指定采购单下的全部异常记录，按创建时间倒序，批量预加载采购单信息避免 N+1
     *
     * @param orderId 采购单 ID
     * @return 异常列表，无记录时返回空列表
     */
    @Override
    public List<PurchaseOrderAbnormalDTO> getByOrderId(Long orderId) {
        return abnormalQuerySupport.getByOrderId(orderId);
    }

    /**
     * 门店查看异常详情：校验异常归属当前门店（订单级异常需订单含本门店明细）
     *
     * @param id 异常记录 ID
     * @return 异常详情
     */
    @Override
    public PurchaseOrderAbnormalDTO getStoreDetail(Long id) {
        return abnormalQuerySupport.getStoreDetail(id);
    }

    /**
     * 门店按采购单查询异常：仅返回当前门店可见的异常记录
     *
     * @param orderId 采购单 ID
     * @return 异常列表
     */
    @Override
    public List<PurchaseOrderAbnormalDTO> getStoreByOrderId(Long orderId) {
        return abnormalQuerySupport.getStoreByOrderId(orderId);
    }

    /**
     * 供应商查看异常详情：校验采购单归属当前供应商
     *
     * @param id 异常记录 ID
     * @return 异常详情
     */
    @Override
    public PurchaseOrderAbnormalDTO getSupplierDetail(Long id) {
        return abnormalQuerySupport.getSupplierDetail(id);
    }

    /**
     * 供应商按采购单查询异常：先校验采购单归属
     *
     * @param orderId 采购单 ID
     * @return 异常列表
     */
    @Override
    public List<PurchaseOrderAbnormalDTO> getSupplierByOrderId(Long orderId) {
        return abnormalQuerySupport.getSupplierByOrderId(orderId);
    }

    /**
     * 当前登录账号是否可查看该异常证据文件：管理员放行，
     * 门店限本店相关异常，供应商限本单异常，避免按文件 ID 枚举他人证据
     */
    @Override
    public boolean canAccessEvidence(Long fileId) {
        if (fileId == null) {
            return false;
        }
        if ("admin".equals(LoginUserUtil.getSource())) {
            return true;
        }

        Object account = StpUtil.getTokenSession().get("account");
        Long ownerId;
        Long currentStoreId = null;
        String orderIdSubQuery;
        if (account instanceof StoreAccount storeAccount) {
            currentStoreId = storeAccount.getStoreId();
            if (currentStoreId == null) {
                return false;
            }
            ownerId = currentStoreId;
            orderIdSubQuery = "SELECT order_id FROM purchase_order_item WHERE store_id = {0} AND deleted = 0";
        } else if (account instanceof SupplierAccount supplierAccount) {
            ownerId = supplierAccount.getSupplierId();
            if (ownerId == null) {
                return false;
            }
            orderIdSubQuery = "SELECT id FROM purchase_order WHERE supplier_id = {0} AND deleted = 0";
        } else {
            return false;
        }

        Long storeFilter = currentStoreId;
        String target = String.valueOf(fileId);
        List<PurchaseOrderAbnormal> abnormals = abnormalMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderAbnormal>()
                        .select(PurchaseOrderAbnormal::getEvidenceImages, PurchaseOrderAbnormal::getEvidenceFiles)
                        .apply("order_id IN (" + orderIdSubQuery + ")", ownerId)
                        .and(storeFilter != null, w -> w.isNull(PurchaseOrderAbnormal::getStoreId)
                                .or().eq(PurchaseOrderAbnormal::getStoreId, storeFilter))
                        .and(w -> w.like(PurchaseOrderAbnormal::getEvidenceImages, target)
                                .or().like(PurchaseOrderAbnormal::getEvidenceFiles, target)));
        return abnormals.stream().anyMatch(abnormal ->
                containsFileId(abnormal.getEvidenceImages(), fileId)
                        || containsFileId(abnormal.getEvidenceFiles(), fileId));
    }

    private boolean containsFileId(String json, Long fileId) {
        if (StrUtil.isBlank(json)) {
            return false;
        }
        String target = String.valueOf(fileId);
        try {
            JSONArray array = JSONUtil.parseArray(json);
            for (Object value : array) {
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
     * 定时检测逾期订单（每日 2 点）：配货超 24 小时、发货超 48 小时的订单自动标记异常
     * <p>
     * 执行前获取分布式锁，避免多实例重复处理
     * </p>
     */
    @Override
    @Scheduled(cron = "0 0 2 * * ?")
    public void checkOverdueOrders() {
        abnormalSchedulerSupport.checkOverdueOrders();
    }

    /**
     * 定时升级异常（每 4 小时）：超过 48 小时仍待处理的异常置为升级状态并累加升级次数
     * <p>
     * 执行前获取分布式锁，避免多实例重复处理
     * </p>
     */
    @Override
    @Scheduled(cron = "0 0 */4 * * ?")
    @Transactional(rollbackFor = Exception.class)
    public void escalateAbnormals() {
        abnormalSchedulerSupport.escalateAbnormals();
    }

    /**
     * 统计当前供应商的异常数量，按待处理、处理中、已解决三个状态返回
     *
     * @return 状态到数量的映射
     */
    @Override
    public Object getSupplierStats() {
        return abnormalQuerySupport.getSupplierStats();
    }

    /**
     * 统计当前门店的异常数量，按待处理、处理中、已解决三个状态返回
     *
     * @return 状态到数量的映射
     */
    @Override
    public Object getStoreStats() {
        return abnormalQuerySupport.getStoreStats();
    }

    /**
     * 管理端异常统计：汇总总数、各状态数量与今日新增数量
     *
     * @return 异常统计数据
     */
    @Override
    public PurchaseOrderAbnormalStatisticsDTO getAdminStats() {
        return abnormalQuerySupport.getAdminStats();
    }
}
