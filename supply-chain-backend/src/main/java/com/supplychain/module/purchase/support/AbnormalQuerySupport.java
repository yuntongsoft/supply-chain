package com.supplychain.module.purchase.support;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.purchase.dto.PurchaseOrderAbnormalDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderAbnormalStatisticsDTO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderAbnormalMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.supplier.entity.SupplierAccount;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 采购单异常查询支撑：异常分页、详情、按单查询与统计
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AbnormalQuerySupport {

    /**
     * 采购单异常 Mapper
     */
    private final PurchaseOrderAbnormalMapper abnormalMapper;
    /**
     * 采购单 Mapper
     */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /**
     * 采购单明细 Mapper，校验门店与采购单的归属关系
     */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;

    /**
     * 管理端异常分页查询，支持按状态与关键字（异常描述、单号等）过滤
     *
     * @param param          分页参数
     * @param abnormalStatus 异常状态，可为空
     * @param keyword        查询关键字，可为空
     * @return 异常分页结果
     */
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
