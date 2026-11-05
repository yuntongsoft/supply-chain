package com.supplychain.module.purchase.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.purchase.dto.PurchaseOrderAbnormalStatisticsDTO;
import com.supplychain.module.system.dto.AdminUserDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderAbnormalDTO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderAbnormalMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.support.PurchaseOrderReceivingStatusUpdater;
import com.supplychain.module.store.entity.ReceivingRecord;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.store.mapper.ReceivingRecordMapper;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.purchase.service.PurchaseOrderAbnormalService;
import com.supplychain.module.supplier.service.SupplierManagementService;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.purchase.vo.AdminAbnormalHandleVO;
import com.supplychain.module.purchase.vo.StoreAbnormalSubmitVO;
import com.supplychain.module.purchase.vo.SupplierAbnormalResponseVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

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
    /**
     * 分布式锁，避免定时任务在多实例下重复执行
     */
    private final DistributedLock distributedLock; // 分布式锁
    /**
     * 采购单收货状态推进器，与门店收货链路共用同一套状态规则
     */
    private final PurchaseOrderReceivingStatusUpdater receivingStatusUpdater;

    /**
     * 从 Session 中安全获取当前用户信息（支持管理员、供应商、门店）
     * @return 包含 operatorId 和 operatorName 的数组 [operatorId, operatorName]
     */
    private Object[] getCurrentOperator() {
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

        return new Object[]{operatorId, operatorName};
    }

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
        log.info("[门店提交异常] 采购单ID: {}, 异常类型: {}", orderId, vo.getAbnormalType());

        // 1. 校验采购单状态
        PurchaseOrder order = validateOrderForAbnormal(orderId);

        // 2. 检查是否已有未处理的同类型异常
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

        // 3. 获取当前门店信息
        Object[] operatorInfo = getCurrentOperator();
        Long operatorId = (Long) operatorInfo[0];
        String operatorName = (String) operatorInfo[1];

        // 验证是否为门店用户
        if (!(StpUtil.getTokenSession().get("account") instanceof StoreAccount)) {
            throw new BusinessException("PERMISSION_DENIED", "只有门店用户可以提交异常");
        }

        // 获取门店ID
        StoreAccount storeAccount = (StoreAccount) StpUtil.getTokenSession().get("account");
        Long storeId = storeAccount.getStoreId();
        
        // 校验门店ID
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

        // 4. 创建异常记录
        PurchaseOrderAbnormal abnormal = new PurchaseOrderAbnormal();
        abnormal.setOrderId(orderId);
        abnormal.setStoreId(storeId);  // 门店上报异常，关联门店ID
        abnormal.setAbnormalType(vo.getAbnormalType());
        abnormal.setDescription(vo.getDescription());
        abnormal.setEvidenceImages(vo.getEvidenceImages());
        abnormal.setEvidenceFiles(vo.getEvidenceFiles());
        abnormal.setAbnormalStatus(StatusEnum.AbnormalStatus.PENDING.getCode());
        abnormal.setOperatorId(operatorId);
        abnormal.setOperatorName(operatorName);
        abnormalMapper.insert(abnormal);

        // 5. 创建异常收货记录（用于状态判断）
        Store store = storeMapper.selectById(storeId);
        saveAbnormalReceivingRecord(orderId, storeId,
                store != null ? store.getStoreName() : null,
                vo.getDescription() != null ? vo.getDescription() : "门店上报异常",
                operatorId, operatorName);

        // 6. 更新采购单状态（需要判断是部分异常还是全部异常）
        updateOrderStatusByAbnormal(orderId, storeId);

        // 7. 发送通知
        sysNotificationService.notifyAbnormal(order.getSupplierId(), order.getOrderNo());

        // 8. 重新计算供应商评分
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
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void adminMarkAbnormal(Long orderId, StoreAbnormalSubmitVO vo) {
        log.info("[管理员标记异常] 采购单ID: {}, 异常类型: {}", orderId, vo.getAbnormalType());

        // 1. 校验采购单状态
        PurchaseOrder order = validateOrderForAbnormal(orderId);

        // 2. 检查是否已有未处理的同类型异常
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

        // 3. 获取当前用户信息（支持管理员、供应商、门店）
        Object[] operatorInfo = getCurrentOperator();
        Long operatorId = (Long) operatorInfo[0];
        String operatorName = (String) operatorInfo[1];

        // 4. 创建异常记录
        PurchaseOrderAbnormal abnormal = new PurchaseOrderAbnormal();
        abnormal.setOrderId(orderId);
        abnormal.setAbnormalType(vo.getAbnormalType());
        abnormal.setDescription("[管理员标记] " + vo.getDescription());
        abnormal.setEvidenceImages(vo.getEvidenceImages());
        abnormal.setEvidenceFiles(vo.getEvidenceFiles());
        abnormal.setAbnormalStatus(StatusEnum.AbnormalStatus.PENDING.getCode());
        abnormal.setOperatorId(operatorId);
        abnormal.setOperatorName(operatorName);
        abnormalMapper.insert(abnormal);

        // 5. 获取采购单关联的所有门店ID（通过采购单明细表）
        List<PurchaseOrderItem> orderItems = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, orderId)
                        .isNotNull(PurchaseOrderItem::getStoreId)
        );
        
        Set<Long> storeIds = orderItems.stream()
                .map(PurchaseOrderItem::getStoreId)
                .filter(storeId -> storeId != null)
                .collect(Collectors.toSet());

        // 6. 为每个门店创建异常收货记录（管理员标记整单异常）
        Map<Long, String> storeNameMap = storeIds.isEmpty() ? Collections.emptyMap()
                : storeMapper.selectBatchIds(storeIds).stream()
                        .collect(Collectors.toMap(Store::getId, Store::getStoreName, (a, b) -> a));
        for (Long storeId : storeIds) {
            saveAbnormalReceivingRecord(orderId, storeId, storeNameMap.get(storeId),
                    "[管理员标记] " + vo.getDescription(), operatorId, operatorName);
        }

        // 7. 更新采购单状态（需要判断是部分异常还是全部异常）- 管理员标记不传门店ID
        updateOrderStatusByAbnormal(orderId, null);

        // 8. 发送通知（同时通知所有相关门店和供应商）
        for (Long storeId : storeIds) {
            sysNotificationService.notifyAbnormalToStoreAndSupplier(
                    storeId,
                    order.getSupplierId(),
                    order.getOrderNo()
            );
        }

        // 8. 重新计算供应商评分
        supplierManagementService.recalculateSupplierStats(order.getSupplierId());

        log.info("[管理员标记异常] 完成，异常ID: {}", abnormal.getId());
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

        // TODO: 通知管理员和门店（需要在SysNotificationService中添加对应方法）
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
        log.info("[管理员处理异常] 异常ID: {}, 处理方式: {}", abnormalId, vo.getHandleMethod());

        PurchaseOrderAbnormal abnormal = abnormalMapper.selectById(abnormalId);
        if (abnormal == null) {
            throw new BusinessException("ABNORMAL_NOT_FOUND", "异常记录不存在");
        }

        PurchaseOrder order = purchaseOrderMapper.selectById(abnormal.getOrderId());
        if (order == null) {
            throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
        }

        // 根据处理方式执行不同逻辑
        Integer handleMethod = vo.getHandleMethod();
        String resolveMethod = StatusEnum.AbnormalHandleMethod.getLabel(handleMethod);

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
                handleFullRefund(abnormal, order, vo);
                break;
            case 4: // 赔偿处理
                handleCompensation(abnormal, order, vo);
                break;
            default:
                throw new BusinessException("INVALID_HANDLE_METHOD", "无效的处理方式");
        }

        // 更新异常状态
        abnormal.setAbnormalStatus(StatusEnum.AbnormalStatus.RESOLVED.getCode());
        abnormal.setResolveTime(LocalDateTime.now());
        abnormal.setResolveMethod(resolveMethod);
        abnormal.setAdminRemark(vo.getAdminRemark());
        abnormal.setAdminHandleTime(LocalDateTime.now());
        abnormal.setRefundAmount(vo.getRefundAmount() != null ? vo.getRefundAmount() : BigDecimal.ZERO);
        abnormal.setCompensationAmount(vo.getCompensationAmount() != null ? vo.getCompensationAmount() : BigDecimal.ZERO);
        abnormalMapper.updateById(abnormal);

        // 重新计算供应商评分
        supplierManagementService.recalculateSupplierStats(order.getSupplierId());

        log.info("[管理员处理异常] 完成");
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
        PurchaseOrderAbnormal abnormal = abnormalMapper.selectById(abnormalId);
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
        log.info("[异常列表查询] 页码: {}, 每页数量: {}, 状态: {}, 关键词: {}",
                param.getPageNum(), param.getPageSize(), abnormalStatus, keyword);

        // 使用 XML SQL 防止 SQL 注入
        Page<PurchaseOrderAbnormal> page = new Page<>(param.getPageNum(), param.getPageSize());
        Page<PurchaseOrderAbnormal> result = abnormalMapper.pageWithKeyword(page, abnormalStatus, keyword);

        // 批量预加载采购单信息，避免 N+1 查询
        List<PurchaseOrderAbnormalDTO> dtoList = convertToDTOList(result.getRecords());

        return PageResult.of(dtoList, result.getTotal(), param.getPageNum(), param.getPageSize());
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
        log.info("[供应商异常列表查询] 页码: {}, 每页数量: {}, 状态: {}, 关键词: {}",
                param.getPageNum(), param.getPageSize(), abnormalStatus, keyword);

        // 从 Session 获取当前供应商ID
        Object account = StpUtil.getTokenSession().get("account");
        if (!(account instanceof SupplierAccount)) {
            throw new BusinessException("PERMISSION_DENIED", "只有供应商用户可以查看异常列表");
        }
        
        Long supplierId = ((SupplierAccount) account).getSupplierId();

        // 使用 XML SQL 防止 SQL 注入
        Page<PurchaseOrderAbnormal> page = new Page<>(param.getPageNum(), param.getPageSize());
        Page<PurchaseOrderAbnormal> result = abnormalMapper.pageBySupplierWithKeyword(page, supplierId, abnormalStatus, keyword);

        // 批量预加载采购单信息，避免 N+1 查询
        List<PurchaseOrderAbnormalDTO> dtoList = convertToDTOList(result.getRecords());

        return PageResult.of(dtoList, result.getTotal(), param.getPageNum(), param.getPageSize());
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
        log.info("[门店异常列表查询] 页码: {}, 每页数量: {}, 状态: {}",
                param.getPageNum(), param.getPageSize(), abnormalStatus);

        // 从 Session 获取当前门店ID
        Object account = StpUtil.getTokenSession().get("account");
        if (!(account instanceof StoreAccount)) {
            throw new BusinessException("PERMISSION_DENIED", "只有门店用户可以查看异常列表");
        }
        
        Long storeId = ((StoreAccount) account).getStoreId();

        // 使用 XML SQL 防止 SQL 注入
        Page<PurchaseOrderAbnormal> page = new Page<>(param.getPageNum(), param.getPageSize());
        Page<PurchaseOrderAbnormal> result = abnormalMapper.pageByStore(page, storeId, abnormalStatus);

        // 批量预加载采购单信息，避免 N+1 查询
        List<PurchaseOrderAbnormalDTO> dtoList = convertToDTOList(result.getRecords());

        return PageResult.of(dtoList, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 查询异常详情，异常不存在时抛出业务异常
     *
     * @param id 异常记录 ID
     * @return 异常详情，含关联采购单的单号与供应商名称
     */
    @Override
    public PurchaseOrderAbnormalDTO getById(Long id) {
        PurchaseOrderAbnormal abnormal = abnormalMapper.selectById(id);
        if (abnormal == null) {
            throw new BusinessException("ABNORMAL_NOT_FOUND", "异常记录不存在");
        }
        return convertToDTO(abnormal);
    }

    /**
     * 查询指定采购单下的全部异常记录，按创建时间倒序，批量预加载采购单信息避免 N+1
     *
     * @param orderId 采购单 ID
     * @return 异常列表，无记录时返回空列表
     */
    @Override
    public List<PurchaseOrderAbnormalDTO> getByOrderId(Long orderId) {
        List<PurchaseOrderAbnormal> abnormals = abnormalMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderAbnormal>()
                        .eq(PurchaseOrderAbnormal::getOrderId, orderId)
                        .orderByDesc(PurchaseOrderAbnormal::getCreateTime)
        );
        return convertList(abnormals);
    }

    /**
     * 门店查看异常详情：校验异常归属当前门店（订单级异常需订单含本门店明细）
     *
     * @param id 异常记录 ID
     * @return 异常详情
     */
    @Override
    public PurchaseOrderAbnormalDTO getStoreDetail(Long id) {
        Long storeId = getCurrentStoreId();
        PurchaseOrderAbnormal abnormal = abnormalMapper.selectById(id);
        if (abnormal == null) {
            throw new BusinessException("ABNORMAL_NOT_FOUND", "异常记录不存在");
        }
        PurchaseOrder order = abnormal.getOrderId() == null ? null
                : purchaseOrderMapper.selectById(abnormal.getOrderId());
        if (order == null) {
            throw new BusinessException("ABNORMAL_NOT_FOUND", "异常记录不存在");
        }
        boolean owned = abnormal.getStoreId() != null
                ? storeId.equals(abnormal.getStoreId())
                : purchaseOrderItemMapper.selectCount(new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, order.getId())
                        .eq(PurchaseOrderItem::getStoreId, storeId)) > 0;
        if (!owned) {
            throw new BusinessException("PERMISSION_DENIED", "无权查看该异常记录");
        }
        return convertToDTO(abnormal);
    }

    /**
     * 门店按采购单查询异常：仅返回当前门店可见的异常记录
     *
     * @param orderId 采购单 ID
     * @return 异常列表
     */
    @Override
    public List<PurchaseOrderAbnormalDTO> getStoreByOrderId(Long orderId) {
        Long storeId = getCurrentStoreId();
        long owned = purchaseOrderItemMapper.selectCount(new LambdaQueryWrapper<PurchaseOrderItem>()
                .eq(PurchaseOrderItem::getOrderId, orderId)
                .eq(PurchaseOrderItem::getStoreId, storeId));
        if (owned == 0) {
            throw new BusinessException("PERMISSION_DENIED", "无权查看该采购单");
        }
        List<PurchaseOrderAbnormal> abnormals = abnormalMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderAbnormal>()
                        .eq(PurchaseOrderAbnormal::getOrderId, orderId)
                        .and(wrapper -> wrapper.eq(PurchaseOrderAbnormal::getStoreId, storeId)
                                .or()
                                .isNull(PurchaseOrderAbnormal::getStoreId))
                        .orderByDesc(PurchaseOrderAbnormal::getCreateTime)
        );
        return convertList(abnormals);
    }

    /**
     * 供应商查看异常详情：校验采购单归属当前供应商
     *
     * @param id 异常记录 ID
     * @return 异常详情
     */
    @Override
    public PurchaseOrderAbnormalDTO getSupplierDetail(Long id) {
        Long supplierId = getCurrentSupplierId();
        PurchaseOrderAbnormal abnormal = abnormalMapper.selectById(id);
        if (abnormal == null) {
            throw new BusinessException("ABNORMAL_NOT_FOUND", "异常记录不存在");
        }
        PurchaseOrder order = abnormal.getOrderId() == null ? null
                : purchaseOrderMapper.selectById(abnormal.getOrderId());
        if (order == null || !supplierId.equals(order.getSupplierId())) {
            throw new BusinessException("PERMISSION_DENIED", "无权查看该异常记录");
        }
        return convertToDTO(abnormal);
    }

    /**
     * 供应商按采购单查询异常：先校验采购单归属
     *
     * @param orderId 采购单 ID
     * @return 异常列表
     */
    @Override
    public List<PurchaseOrderAbnormalDTO> getSupplierByOrderId(Long orderId) {
        Long supplierId = getCurrentSupplierId();
        PurchaseOrder order = purchaseOrderMapper.selectById(orderId);
        if (order == null || !supplierId.equals(order.getSupplierId())) {
            throw new BusinessException("PERMISSION_DENIED", "无权查看该采购单");
        }
        return getByOrderId(orderId);
    }

    /**
     * 批量转换异常记录，预加载采购单信息避免 N+1
     *
     * @param abnormals 异常记录
     * @return 异常 DTO 列表
     */
    private List<PurchaseOrderAbnormalDTO> convertList(List<PurchaseOrderAbnormal> abnormals) {
        if (abnormals.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> orderIds = abnormals.stream()
                .map(PurchaseOrderAbnormal::getOrderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, PurchaseOrder> orderMap;
        if (!orderIds.isEmpty()) {
            orderMap = purchaseOrderMapper.selectBatchIds(orderIds).stream()
                    .collect(Collectors.toMap(PurchaseOrder::getId, order -> order));
        } else {
            orderMap = Collections.emptyMap();
        }
        final Map<Long, PurchaseOrder> finalOrderMap = orderMap;
        return abnormals.stream()
                .map(abnormal -> convertToDTOWithCache(abnormal, finalOrderMap))
                .collect(Collectors.toList());
    }

    /**
     * 从 Session 获取当前门店 ID
     *
     * @return 门店 ID
     */
    private Long getCurrentStoreId() {
        Object account = StpUtil.getTokenSession().get("account");
        if (!(account instanceof StoreAccount)) {
            throw new BusinessException("PERMISSION_DENIED", "只有门店用户可以查看异常");
        }
        return ((StoreAccount) account).getStoreId();
    }

    /**
     * 从 Session 获取当前供应商 ID
     *
     * @return 供应商 ID
     */
    private Long getCurrentSupplierId() {
        Object account = StpUtil.getTokenSession().get("account");
        if (!(account instanceof SupplierAccount)) {
            throw new BusinessException("PERMISSION_DENIED", "只有供应商用户可以查看异常");
        }
        return ((SupplierAccount) account).getSupplierId();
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
        // 使用分布式锁，防止多实例重复执行
        boolean locked = distributedLock.tryLock("checkOverdueOrders", 600); // 10分钟超时
        if (!locked) {
            log.warn("[定时任务] 其他实例正在执行逾期订单检测，跳过本次调度");
            return;
        }

        try {
            log.info("[定时任务] 开始检测逾期订单");

            // 1. 查询超过24小时未配货的订单
            List<PurchaseOrder> overduePickingOrders = purchaseOrderMapper.selectList(
                    new LambdaQueryWrapper<PurchaseOrder>()
                            .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue())
                            .lt(PurchaseOrder::getCreateTime, LocalDateTime.now().minusHours(24))
                            .eq(PurchaseOrder::getDeleted, 0)
            );

            for (PurchaseOrder order : overduePickingOrders) {
                autoCreateAbnormal(order, StatusEnum.AbnormalType.OVERDUE_PICKING.getCode(),
                        "订单超过24小时未配货，系统自动标记异常");
            }

            // 2. 查询超过48小时未发货的订单
            List<PurchaseOrder> overdueShippingOrders = purchaseOrderMapper.selectList(
                    new LambdaQueryWrapper<PurchaseOrder>()
                            .eq(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.PICKED.getValue())
                            .lt(PurchaseOrder::getUpdateTime, LocalDateTime.now().minusHours(48))
                            .eq(PurchaseOrder::getDeleted, 0)
            );

            for (PurchaseOrder order : overdueShippingOrders) {
                autoCreateAbnormal(order, StatusEnum.AbnormalType.OVERDUE_SHIPPING.getCode(),
                        "订单配货完成后超过48小时未发货，系统自动标记异常");
            }

            log.info("[定时任务] 逾期订单检测完成，逾期未配货: {} 个，逾期未发货: {} 个",
                    overduePickingOrders.size(), overdueShippingOrders.size());
        } catch (Exception e) {
            log.error("[定时任务] 逾期订单检测失败", e);
        } finally {
            // 确保释放锁
            distributedLock.unlock("checkOverdueOrders");
        }
    }

    /**
     * 定时升级异常（每 4 小时）：超过 48 小时仍待处理的异常置为升级状态并累加升级次数
     * <p>
     * 执行前获取分布式锁，避免多实例重复处理
     * </p>
     */
    @Override
    @Scheduled(cron = "0 0 */4 * * ?")
    public void escalateAbnormals() {
        // 使用分布式锁，防止多实例重复执行
        boolean locked = distributedLock.tryLock("escalateAbnormals", 600); // 10分钟超时
        if (!locked) {
            log.warn("[定时任务] 其他实例正在执行异常升级检测，跳过本次调度");
            return;
        }

        try {
            log.info("[定时任务] 开始检测需升级的异常");

            // 查询超过48小时未处理的异常
            List<PurchaseOrderAbnormal> pendingAbnormals = abnormalMapper.selectList(
                    new LambdaQueryWrapper<PurchaseOrderAbnormal>()
                            .eq(PurchaseOrderAbnormal::getAbnormalStatus, StatusEnum.AbnormalStatus.PENDING.getCode())
                            .lt(PurchaseOrderAbnormal::getCreateTime, LocalDateTime.now().minusHours(48))
            );

            for (PurchaseOrderAbnormal abnormal : pendingAbnormals) {
                // 升级异常
                abnormal.setAbnormalStatus(StatusEnum.AbnormalStatus.ESCALATED.getCode());
                abnormal.setEscalationCount(abnormal.getEscalationCount() != null ?
                        abnormal.getEscalationCount() + 1 : 1);
                abnormal.setLastEscalationTime(LocalDateTime.now());
                abnormalMapper.updateById(abnormal);

                // TODO: 通知上级管理员
                log.warn("[异常升级] 异常ID: {}, 升级次数: {}", abnormal.getId(), abnormal.getEscalationCount());
            }

            log.info("[定时任务] 异常升级检测完成，升级数量: {}", pendingAbnormals.size());
        } catch (Exception e) {
            log.error("[定时任务] 异常升级检测失败", e);
        } finally {
            // 确保释放锁
            distributedLock.unlock("escalateAbnormals");
        }
    }

    // ==================== 私有辅助方法 ====================

    /**
     * 校验采购单是否可以标记异常
     */
    private PurchaseOrder validateOrderForAbnormal(Long orderId) {
        PurchaseOrder order = purchaseOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
        }

        if (StatusEnum.PurchaseOrderStatus.RECEIVED.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "采购单已完结，无法标记异常");
        }

        return order;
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
            // 已有收货记录（如正常收货后再报异常）：更新为异常状态，保留原收货时间
            ReceivingRecord update = new ReceivingRecord();
            update.setId(existing.getId());
            update.setStoreName(storeName);
            update.setStatus(StatusEnum.ReceivingStatus.EXCEPTION.getValue());
            update.setRemark(remark);
            update.setOperatorId(operatorId);
            update.setOperatorName(operatorName);
            receivingRecordMapper.updateById(update);
            log.info("[异常收货记录] 已存在订单{}门店{}的收货记录，更新为异常状态", orderId, storeId);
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
     * @param orderId 采购单ID
     * @param storeId 门店ID（可选，门店上报异常时传入；不传则表示整单异常）
     */
    private void updateOrderStatusByAbnormal(Long orderId, Long storeId) {
        // 更新采购明细状态
        PurchaseOrderItem updateItem = new PurchaseOrderItem();
        updateItem.setPickingStatus(StatusEnum.ReceivingStatus.EXCEPTION.getValue());
        
        if (storeId != null) {
            // 门店上报异常：只将该门店的采购明细置为异常状态
            purchaseOrderItemMapper.update(updateItem,
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .eq(PurchaseOrderItem::getOrderId, orderId)
                            .eq(PurchaseOrderItem::getStoreId, storeId));
            log.info("[更新门店采购明细状态] 订单ID: {}, 门店ID: {}, 状态更新为异常", orderId, storeId);
        } else {
            // 不传门店ID：将整个订单的所有采购明细都置为异常状态（整单异常）
            purchaseOrderItemMapper.update(updateItem,
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .eq(PurchaseOrderItem::getOrderId, orderId));
            log.info("[更新整单采购明细状态] 订单ID: {}, 所有明细状态更新为异常", orderId);
        }
        
        // 综合所有门店情况更新采购单状态（使用统一逻辑）
        receivingStatusUpdater.update(orderId);
    }

    /**
     * 自动创建异常记录
     */
    private void autoCreateAbnormal(PurchaseOrder order, String type, String description) {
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

        PurchaseOrderAbnormal abnormal = new PurchaseOrderAbnormal();
        abnormal.setOrderId(order.getId());
        abnormal.setAbnormalType(type);
        abnormal.setDescription(description);
        abnormal.setAbnormalStatus(StatusEnum.AbnormalStatus.PENDING.getCode());
        abnormal.setOperatorId(0L); // 系统自动创建
        abnormal.setOperatorName("系统");
        abnormalMapper.insert(abnormal);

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
        updateOrderStatusByAbnormal(order.getId(), null);

        // 发送通知
        sysNotificationService.notifyAbnormal(order.getSupplierId(), order.getOrderNo());

        log.warn("[自动异常] 采购单{}自动标记异常，类型: {}", order.getId(), type);
    }

    /**
     * 线上沟通解决
     * 根据异常记录的门店ID恢复对应的采购明细状态，并重新计算订单状态
     */
    private void handleOnlineCommunication(PurchaseOrderAbnormal abnormal, PurchaseOrder order, AdminAbnormalHandleVO vo) {
        // 1. 获取异常关联的门店ID
        Long storeId = abnormal.getStoreId();
        
        // 2. 如果有门店ID，恢复该门店的采购明细状态；否则恢复所有明细状态
        if (storeId != null) {
            // 门店级别异常：只恢复该门店的采购明细
            PurchaseOrderItem updateItem = new PurchaseOrderItem();
            updateItem.setPickingStatus(StatusEnum.ReceivingStatus.PENDING_RECEIVE.getValue());
            purchaseOrderItemMapper.update(updateItem,
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .eq(PurchaseOrderItem::getOrderId, order.getId())
                            .eq(PurchaseOrderItem::getStoreId, storeId));
            
            // 删除该门店的异常收货记录
            receivingRecordMapper.delete(
                    new LambdaQueryWrapper<ReceivingRecord>()
                            .eq(ReceivingRecord::getOrderId, order.getId())
                            .eq(ReceivingRecord::getStoreId, storeId)
                            .eq(ReceivingRecord::getStatus, StatusEnum.ReceivingStatus.EXCEPTION.getValue()));
            
            log.info("[线上沟通解决] 恢复门店{}的采购明细状态，订单ID: {}", storeId, order.getId());
        } else {
            // 整单级别异常：恢复所有采购明细
            PurchaseOrderItem updateItem = new PurchaseOrderItem();
            updateItem.setPickingStatus(StatusEnum.ReceivingStatus.PENDING_RECEIVE.getValue());
            purchaseOrderItemMapper.update(updateItem,
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .eq(PurchaseOrderItem::getOrderId, order.getId()));
            
            // 删除所有异常收货记录
            receivingRecordMapper.delete(
                    new LambdaQueryWrapper<ReceivingRecord>()
                            .eq(ReceivingRecord::getOrderId, order.getId())
                            .eq(ReceivingRecord::getStatus, StatusEnum.ReceivingStatus.EXCEPTION.getValue()));
            
            log.info("[线上沟通解决] 恢复订单ID: {} 的所有采购明细状态", order.getId());
        }
        
        // 3. 更新异常记录状态为已解决
        abnormal.setAbnormalStatus(StatusEnum.AbnormalStatus.RESOLVED.getCode());
        abnormal.setHandleResult("线上沟通解决，已恢复正常");
        abnormalMapper.updateById(abnormal);
        
        // 4. 重新计算采购单状态
        receivingStatusUpdater.update(order.getId());
    
        log.info("[线上沟通解决] 采购单{}恢复正常状态", order.getId());
    }

    /**
     * 终止并重新采购
     */
    private void handleTerminateAndRepurchase(PurchaseOrderAbnormal abnormal, PurchaseOrder order, AdminAbnormalHandleVO vo) {
        // 1. 保持采购单为异常状态，标记为已终止
        PurchaseOrder orderUpdate = new PurchaseOrder();
        orderUpdate.setId(order.getId());
        orderUpdate.setStatus(StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue());
        orderUpdate.setRemark("异常处理：终止并重新采购。" + (vo.getAdminRemark() != null ? vo.getAdminRemark() : ""));
        purchaseOrderMapper.updateById(orderUpdate);

        // 2. 获取该采购单关联的所有门店ID（通过采购单明细表）
        List<PurchaseOrderItem> orderItems = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, order.getId())
                        .isNotNull(PurchaseOrderItem::getStoreId)
        );
        
        Set<Long> storeIds = orderItems.stream()
                .map(PurchaseOrderItem::getStoreId)
                .filter(storeId -> storeId != null)
                .collect(Collectors.toSet());

        // 3. 通知所有相关门店：原采购单已终止，需要重新发起要货申请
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
     * 根据异常记录的门店ID处理对应的采购明细
     */
    private void handleFullRefund(PurchaseOrderAbnormal abnormal, PurchaseOrder order, AdminAbnormalHandleVO vo) {
        // 获取异常关联的门店ID
        Long storeId = abnormal.getStoreId();
        
        // 标记全额退款状态，记录退款金额和说明
        String refundDesc;
        if (storeId != null) {
            refundDesc = String.format("全额退款处理（门店{}）：退款金额 %.2f 元（订单总金额）。%s",
                    storeId,
                    order.getTotalAmount(),
                    vo.getAdminRemark() != null ? vo.getAdminRemark() : "");
            
            // 门店级别全额退款：将该门店的采购明细置为异常状态
            PurchaseOrderItem updateItem = new PurchaseOrderItem();
            updateItem.setPickingStatus(StatusEnum.ReceivingStatus.EXCEPTION.getValue());
            purchaseOrderItemMapper.update(updateItem,
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .eq(PurchaseOrderItem::getOrderId, order.getId())
                            .eq(PurchaseOrderItem::getStoreId, storeId));
            
            log.info("[全额退款] 门店{}的采购明细已置为异常状态，订单ID: {}", storeId, order.getId());
        } else {
            refundDesc = String.format("全额退款处理：退款金额 %.2f 元（订单总金额）。%s",
                    order.getTotalAmount(),
                    vo.getAdminRemark() != null ? vo.getAdminRemark() : "");
            
            // 整单级别全额退款：将所有采购明细置为异常状态
            PurchaseOrderItem updateItem = new PurchaseOrderItem();
            updateItem.setPickingStatus(StatusEnum.ReceivingStatus.EXCEPTION.getValue());
            purchaseOrderItemMapper.update(updateItem,
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .eq(PurchaseOrderItem::getOrderId, order.getId()));
            
            log.info("[全额退款] 订单ID: {} 的所有采购明细已置为异常状态", order.getId());
        }
        
        PurchaseOrder orderUpdate = new PurchaseOrder();
        orderUpdate.setId(order.getId());
        orderUpdate.setStatus(StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue());
        orderUpdate.setRemark(refundDesc);
        purchaseOrderMapper.updateById(orderUpdate);
        
        // 重新计算采购单状态
        receivingStatusUpdater.update(order.getId());

        log.info("[全额退款] 采购单{}，退款金额: {}（订单总金额），备注: {}",
                order.getId(), order.getTotalAmount(), vo.getAdminRemark());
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

    /**
     * 批量转换为DTO（避免 N+1 查询）
     */
    private List<PurchaseOrderAbnormalDTO> convertToDTOList(List<PurchaseOrderAbnormal> abnormals) {
        if (abnormals == null || abnormals.isEmpty()) {
            return Collections.emptyList();
        }

        // 第1步：提取所有订单ID
        Set<Long> orderIds = abnormals.stream()
                .map(PurchaseOrderAbnormal::getOrderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        // 第2步：批量查询采购单
        Map<Long, PurchaseOrder> orderMap;
        if (!orderIds.isEmpty()) {
            List<PurchaseOrder> orders = purchaseOrderMapper.selectBatchIds(orderIds);
            orderMap = orders.stream()
                    .collect(Collectors.toMap(PurchaseOrder::getId, order -> order));
        } else {
            orderMap = Collections.emptyMap();
        }

        // 第3步：转换 DTO，从缓存中获取订单信息
        final Map<Long, PurchaseOrder> finalOrderMap = orderMap;
        return abnormals.stream()
                .map(abnormal -> convertToDTOWithCache(abnormal, finalOrderMap))
                .collect(Collectors.toList());
    }

    /**
     * 使用缓存转换单个DTO
     */
    private PurchaseOrderAbnormalDTO convertToDTOWithCache(PurchaseOrderAbnormal abnormal, Map<Long, PurchaseOrder> orderMap) {
        PurchaseOrder order = orderMap.get(abnormal.getOrderId());

        return PurchaseOrderAbnormalDTO.builder()
                .id(abnormal.getId())
                .orderId(abnormal.getOrderId())
                .orderNo(order != null ? order.getOrderNo() : "")
                .supplierName(order != null ? order.getSupplierName() : "")
                .abnormalType(abnormal.getAbnormalType())
                .description(abnormal.getDescription())
                .handleMethod(abnormal.getHandleMethod())
                .handleResult(abnormal.getHandleResult())
                .abnormalStatus(abnormal.getAbnormalStatus())
                .evidenceImages(abnormal.getEvidenceImages())
                .evidenceFiles(abnormal.getEvidenceFiles())
                .supplierResponse(abnormal.getSupplierResponse())
                .supplierResponseTime(abnormal.getSupplierResponseTime())
                .adminRemark(abnormal.getAdminRemark())
                .adminHandleTime(abnormal.getAdminHandleTime())
                .refundAmount(abnormal.getRefundAmount())
                .compensationAmount(abnormal.getCompensationAmount())
                .resolveTime(abnormal.getResolveTime())
                .resolveMethod(abnormal.getResolveMethod())
                .escalationCount(abnormal.getEscalationCount())
                .lastEscalationTime(abnormal.getLastEscalationTime())
                .operatorId(abnormal.getOperatorId())
                .operatorName(abnormal.getOperatorName())
                .createTime(abnormal.getCreateTime())
                .updateTime(abnormal.getUpdateTime())
                .build();
    }

    /**
     * 转换为DTO（单个查询，用于详情接口）
     */
    private PurchaseOrderAbnormalDTO convertToDTO(PurchaseOrderAbnormal abnormal) {
        PurchaseOrder order = purchaseOrderMapper.selectById(abnormal.getOrderId());

        return PurchaseOrderAbnormalDTO.builder()
                .id(abnormal.getId())
                .orderId(abnormal.getOrderId())
                .orderNo(order != null ? order.getOrderNo() : "")
                .supplierName(order != null ? order.getSupplierName() : "")
                .abnormalType(abnormal.getAbnormalType())
                .description(abnormal.getDescription())
                .handleMethod(abnormal.getHandleMethod())
                .handleResult(abnormal.getHandleResult())
                .abnormalStatus(abnormal.getAbnormalStatus())
                .evidenceImages(abnormal.getEvidenceImages())
                .evidenceFiles(abnormal.getEvidenceFiles())
                .supplierResponse(abnormal.getSupplierResponse())
                .supplierResponseTime(abnormal.getSupplierResponseTime())
                .adminRemark(abnormal.getAdminRemark())
                .adminHandleTime(abnormal.getAdminHandleTime())
                .refundAmount(abnormal.getRefundAmount())
                .compensationAmount(abnormal.getCompensationAmount())
                .resolveTime(abnormal.getResolveTime())
                .resolveMethod(abnormal.getResolveMethod())
                .escalationCount(abnormal.getEscalationCount())
                .lastEscalationTime(abnormal.getLastEscalationTime())
                .operatorId(abnormal.getOperatorId())
                .operatorName(abnormal.getOperatorName())
                .createTime(abnormal.getCreateTime())
                .updateTime(abnormal.getUpdateTime())
                .build();
    }

    /**
     * 统计当前供应商的异常数量，按待处理、处理中、已解决三个状态返回
     *
     * @return 状态到数量的映射
     */
    @Override
    public Object getSupplierStats() {
        log.info("[获取供应商异常统计数据]");

        // 从 Session 获取当前供应商ID
        Object account = StpUtil.getTokenSession().get("account");
        if (!(account instanceof SupplierAccount)) {
            throw new BusinessException("PERMISSION_DENIED", "只有供应商用户可以查看统计数据");
        }
        
        Long supplierId = ((SupplierAccount) account).getSupplierId();

        // 使用 XML SQL 防止 SQL 注入
        List<PurchaseOrderAbnormal> allAbnormals = abnormalMapper.countBySupplierId(supplierId);

        // 按状态分组统计
        Map<String, Long> statsMap = allAbnormals.stream()
                .collect(Collectors.groupingBy(
                        PurchaseOrderAbnormal::getAbnormalStatus,
                        Collectors.counting()
                ));

        // 构建返回结果：卡片三段需覆盖全部状态，已升级归入处理中，已关闭归入已解决
        Map<String, Integer> result = new HashMap<>();
        result.put("pending", countBucket(statsMap, 0));
        result.put("processing", countBucket(statsMap, 1));
        result.put("resolved", countBucket(statsMap, 2));

        log.info("[获取供应商异常统计数据] 完成: {}", result);
        return result;
    }

    /**
     * 统计当前门店的异常数量，按待处理、处理中、已解决三个状态返回
     *
     * @return 状态到数量的映射
     */
    @Override
    public Object getStoreStats() {
        log.info("[获取门店异常统计数据]");

        // 从 Session 获取当前门店ID
        Object account = StpUtil.getTokenSession().get("account");
        if (!(account instanceof StoreAccount)) {
            throw new BusinessException("PERMISSION_DENIED", "只有门店用户可以查看统计数据");
        }
        
        Long storeId = ((StoreAccount) account).getStoreId();

        // 使用 XML SQL 防止 SQL 注入
        List<PurchaseOrderAbnormal> allAbnormals = abnormalMapper.countByStoreId(storeId);

        // 按状态分组统计
        Map<String, Long> statsMap = allAbnormals.stream()
                .collect(Collectors.groupingBy(
                        PurchaseOrderAbnormal::getAbnormalStatus,
                        Collectors.counting()
                ));

        // 构建返回结果：与列表筛选口径一致，已升级归入处理中，已关闭归入已解决
        Map<String, Integer> result = new HashMap<>();
        result.put("pending", countBucket(statsMap, 0));
        result.put("processing", countBucket(statsMap, 1));
        result.put("resolved", countBucket(statsMap, 2));

        log.info("[获取门店异常统计数据] 完成: {}", result);
        return result;
    }

    /**
     * 汇总指定展示桶的异常数量，桶成员与列表筛选共用枚举定义
     *
     * @param statsMap 状态到数量的映射
     * @param bucket   展示桶编码（0 待处理 / 1 处理中 / 2 已解决）
     * @return 合并后的数量
     */
    private int countBucket(Map<String, Long> statsMap, int bucket) {
        long total = 0L;
        for (String code : StatusEnum.AbnormalStatus.bucketMembers(bucket)) {
            total += statsMap.getOrDefault(code, 0L);
        }
        return (int) total;
    }

    /**
     * 管理端异常统计：汇总总数、各状态数量与今日新增数量
     *
     * @return 异常统计数据
     */
    @Override
    public PurchaseOrderAbnormalStatisticsDTO getAdminStats() {
        log.info("[获取管理员端异常统计数据]");

        // 使用 COUNT + GROUP BY 统计，避免全量加载到内存
        Map<String, Long> statsMap = new HashMap<>();
        long total = 0L;
        for (Map<String, Object> row : abnormalMapper.countGroupByStatus()) {
            String status = Objects.toString(row.get("abnormalStatus"), "");
            long count = ((Number) row.get("total")).longValue();
            statsMap.put(status, count);
            total += count;
        }

        // 统计今日新增
        LocalDateTime todayStart = LocalDateTime.now().toLocalDate().atStartOfDay();
        long todayNew = abnormalMapper.countCreatedSince(todayStart);

        PurchaseOrderAbnormalStatisticsDTO statistics = PurchaseOrderAbnormalStatisticsDTO.builder()
                .total(total)
                .pending(statsMap.getOrDefault(StatusEnum.AbnormalStatus.PENDING.getCode(), 0L))
                .processing(statsMap.getOrDefault(StatusEnum.AbnormalStatus.PROCESSING.getCode(), 0L))
                .resolved(statsMap.getOrDefault(StatusEnum.AbnormalStatus.RESOLVED.getCode(), 0L))
                .closed(statsMap.getOrDefault(StatusEnum.AbnormalStatus.CLOSED.getCode(), 0L))
                .escalated(statsMap.getOrDefault(StatusEnum.AbnormalStatus.ESCALATED.getCode(), 0L))
                .todayNew(todayNew)
                .build();

        log.info("[获取管理员端异常统计数据] 完成: {}", statistics);
        return statistics;
    }
}
