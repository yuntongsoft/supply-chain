package com.supplychain.module.purchase.service.impl;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.purchase.dto.AggregateProductDTO;
import com.supplychain.module.purchase.vo.PurchaseRequestQueryVO;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.purchase.entity.*;
import com.supplychain.module.purchase.mapper.*;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.purchase.service.PurchaseRequestService;
import com.supplychain.common.util.LoginUserUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;


import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.enums.StatusEnum;

import java.util.*;

/**
 * 要货单 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-02
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PurchaseRequestServiceImpl implements PurchaseRequestService {

    private final PurchaseRequestMapper purchaseRequestMapper;
    private final PurchaseRequestItemMapper purchaseRequestItemMapper;
    private final PurchaseRequestReviewLogMapper reviewLogMapper;
    private final DemandAggregateMapper demandAggregateMapper;
    private final DemandAggregateItemMapper demandAggregateItemMapper;
    private final ProductSupplierBindingMapper productSupplierBindingMapper;
    private final ProductMapper productMapper;
    private final SysNotificationService sysNotificationService;

    // ==================== 分页查询 ====================

    @Override
    public PageResult<PurchaseRequest> page(PageParam param, PurchaseRequestQueryVO queryVO) {
        Page<PurchaseRequest> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<PurchaseRequest> wrapper = new LambdaQueryWrapper<PurchaseRequest>()
                .eq(queryVO != null && queryVO.getStoreId() != null, PurchaseRequest::getStoreId, queryVO.getStoreId())
                .like(queryVO != null && queryVO.getKeyword() != null && !queryVO.getKeyword().isEmpty(), 
                        PurchaseRequest::getRequestNo, queryVO.getKeyword())
                .eq(queryVO != null && queryVO.getStatus() != null && !queryVO.getStatus().isEmpty(), 
                        PurchaseRequest::getStatus, queryVO.getStatus())
                .eq(queryVO != null && queryVO.getUrgency() != null && !queryVO.getUrgency().isEmpty(), 
                        PurchaseRequest::getUrgentLevel, queryVO.getUrgency())
                .ge(queryVO != null && queryVO.getStartTime() != null, 
                        PurchaseRequest::getCreateTime, queryVO.getStartTime())
                .le(queryVO != null && queryVO.getEndTime() != null, 
                        PurchaseRequest::getCreateTime, queryVO.getEndTime())
                .orderByDesc(PurchaseRequest::getCreateTime);
        Page<PurchaseRequest> result = purchaseRequestMapper.selectPage(page, wrapper);
        return PageResult.of(result.getRecords(), result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public PurchaseRequest getById(Long id) {
        PurchaseRequest request = purchaseRequestMapper.selectById(id);
        if (request != null) {
            List<PurchaseRequestItem> items = purchaseRequestItemMapper.selectList(
                    new LambdaQueryWrapper<PurchaseRequestItem>()
                            .eq(PurchaseRequestItem::getRequestId, id));
            request.setItems(items);
        }
        return request;
    }

    // ==================== 审核功能 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void review(Long id, String result, String rejectReason) {
        log.info("[要货单审核] 开始，ID: {}, 结果: {}", id, result);

        // 1. 查询要货单
        PurchaseRequest request = purchaseRequestMapper.selectById(id);
        if (request == null) {
            throw new BusinessException("PURCHASE_REQUEST_NOT_FOUND", "要货单不存在");
        }

        // 2. 校验状态（使用枚举）
        if (!StatusEnum.AuditStatus.PENDING_AUDIT.getValue().equals(request.getStatus())) {
            throw new BusinessException("INVALID_STATUS",
                    "要货单当前状态[" + StatusEnum.AuditStatus.getLabel(request.getStatus()) + "]不允许审核");
        }

        // 3. 根据审核结果更新状态
        Integer reviewResult;
        String newStatus;

        if ("pass".equals(result)) {
            newStatus = StatusEnum.AuditStatus.APPROVED.getValue();
            reviewResult = 0;
        } else if ("reject".equals(result)) {
            if (rejectReason == null || rejectReason.trim().isEmpty()) {
                throw new BusinessException("REJECT_REASON_REQUIRED", "驳回原因不能为空");
            }
            newStatus = StatusEnum.AuditStatus.REJECTED.getValue();
            reviewResult = 1;
        } else {
            throw new BusinessException("INVALID_REVIEW_RESULT", "无效的审核结果，仅支持pass/reject");
        }

        // 4. 更新要货单状态
        PurchaseRequest update = new PurchaseRequest();
        update.setId(id);
        update.setStatus(newStatus);
        purchaseRequestMapper.updateById(update);

        // 5. 记录审核日志
        saveReviewLog(id, reviewResult, rejectReason);

        // 6. ⭐ 如果审核通过，自动触发需求汇总（⭐ 移除@Transactional避免嵌套事务）
        if ("pass".equals(result)) {
            getAggregate();
            // ⭐ 通知门店审核通过
            sysNotificationService.notifyRequestApproved(request.getStoreId(), request.getRequestNo());
        } else {
            // ⭐ 通知门店审核驳回
            sysNotificationService.notifyRequestRejected(request.getStoreId(), request.getRequestNo(), rejectReason);
        }

        log.info("[要货单审核] 完成，ID: {}, 新状态: {}", id, newStatus);
    }

    /**
     * 保存审核日志
     */
    private void saveReviewLog(Long requestId, Integer reviewResult, String rejectReason) {
        PurchaseRequestReviewLog reviewLog = new PurchaseRequestReviewLog();
        reviewLog.setRequestId(requestId);
        reviewLog.setReviewerId(LoginUserUtil.getUserId());
        if (LoginUserUtil.getUser() != null) {
            reviewLog.setReviewerName(LoginUserUtil.getUser().getRealName());
        }
        reviewLog.setReviewResult(reviewResult);
        reviewLog.setRejectReason(reviewResult == 1 ? rejectReason : null);
        reviewLog.setRemark("");
        // ⭐ MyBatis-Plus 全局逻辑删除配置会自动填充 deleted=0，无需手动设置
        reviewLogMapper.insert(reviewLog);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void batchReview(List<Long> ids, String result, String rejectReason) {
        log.info("[批量审核] 开始，数量: {}, 结果: {}", ids.size(), result);

        for (Long id : ids) {
            try {
                review(id, result, rejectReason);
            } catch (BusinessException e) {
                log.error("[批量审核] 要货单[{}]审核失败: {}", id, e.getMessage());
                throw e;
            }
        }

        log.info("[批量审核] 完成，成功数量: {}", ids.size());
    }

    // ==================== 需求汇总（⭐ 重点优化）====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<DemandAggregateItem> getAggregate() {
        log.info("[智能需求汇总] 开始");

        // 1. ⭐ 批量查询所有**未汇总**的审核通过要货单
        List<PurchaseRequest> requests = purchaseRequestMapper.selectList(
                new LambdaQueryWrapper<PurchaseRequest>()
                        .eq(PurchaseRequest::getStatus, StatusEnum.AuditStatus.APPROVED.getValue())
                        .eq(PurchaseRequest::getAggregated, StatusEnum.AggregatedStatus.NOT_AGGREGATED.getValue())); // ⭐ 使用枚举：0-未汇总

        if (requests.isEmpty()) {
            log.info("[智能需求汇总] 无可汇总的审核通过要货单");
            return Collections.emptyList();
        }

        // 2. ⭐ 批量查询所有要货单明细
        List<Long> requestIds = requests.stream()
                .map(PurchaseRequest::getId)
                .collect(Collectors.toList());

        List<PurchaseRequestItem> allItems = purchaseRequestItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseRequestItem>()
                        .in(PurchaseRequestItem::getRequestId, requestIds));

        if (allItems.isEmpty()) {
            log.info("[智能需求汇总] 要货单明细为空");
            return Collections.emptyList();
        }

        // 3. ⭐ 预查询所有要货单信息，建立映射
        Map<Long, PurchaseRequest> requestMap = new HashMap<>();
        for (PurchaseRequestItem item : allItems) {
            if (!requestMap.containsKey(item.getRequestId())) {
                PurchaseRequest request = purchaseRequestMapper.selectById(item.getRequestId());
                if (request != null) {
                    requestMap.put(item.getRequestId(), request);
                }
            }
        }

        // 4. 按商品分组
        Map<Long, List<PurchaseRequestItem>> grouped = allItems.stream()
                .collect(Collectors.groupingBy(PurchaseRequestItem::getProductId));

        // 5. 创建需求汇总主记录
        DemandAggregate aggregate = createDemandAggregate();
        log.info("[智能需求汇总] 已创建需求汇总记录，ID: {}, 编号: {}",
                aggregate.getId(), aggregate.getAggregateNo());

        // 6. 批量创建需求汇总明细（传入requestMap建立关联）
        List<DemandAggregateItem> aggregateItems = createAggregateItemsBatch(aggregate.getId(), grouped, requestMap);

        // 6. ⭐ 将参与本次汇总的要货单标记为已汇总（⭐ 使用批量更新）
        for (PurchaseRequest request : requests) {
            PurchaseRequest update = new PurchaseRequest();
            update.setId(request.getId());
            update.setAggregated(StatusEnum.AggregatedStatus.AGGREGATED.getValue()); // ⭐ 使用枚举：1-已汇总
            purchaseRequestMapper.updateById(update);
        }
        log.info("[智能需求汇总] 已标记{}个要货单为已汇总", requests.size());

        log.info("[智能需求汇总] 完成，共汇总{}种商品，需求汇总ID: {}",
                aggregateItems.size(), aggregate.getId());
        return aggregateItems;
    }

    /**
     * 创建需求汇总主记录
     */
    private DemandAggregate createDemandAggregate() {
        DemandAggregate aggregate = new DemandAggregate();
        aggregate.setAggregateNo(generateAggregateNo());
        demandAggregateMapper.insert(aggregate);
        return aggregate;
    }

    /**
     * 生成唯一的需求汇总编号
     */
    private String generateAggregateNo() {
        return "AGG" + IdUtil.fastSimpleUUID().substring(0, 16).toUpperCase();
    }

    /**
     * ⭐ 批量创建需求汇总明细（性能优化）
     */
    private List<DemandAggregateItem> createAggregateItemsBatch(Long aggregateId,
                                                                Map<Long, List<PurchaseRequestItem>> grouped,
                                                                Map<Long, PurchaseRequest> requestMap) {
        List<DemandAggregateItem> aggregateItems = new ArrayList<>();

        for (Map.Entry<Long, List<PurchaseRequestItem>> entry : grouped.entrySet()) {
            PurchaseRequestItem first = entry.getValue().get(0);
            Long productId = entry.getKey();
            PurchaseRequest request = requestMap.get(first.getRequestId());

            // 统计不同门店的数量
            Set<Long> storeIds = entry.getValue().stream()
                    .map(PurchaseRequestItem::getRequestId)
                    .map(requestMap::get)
                    .filter(r -> r != null && r.getStoreId() != null)
                    .map(PurchaseRequest::getStoreId)
                    .collect(Collectors.toSet());

            // 查询供应商绑定关系
            List<ProductSupplierBinding> bindings = productSupplierBindingMapper.selectList(
                    new LambdaQueryWrapper<ProductSupplierBinding>()
                            .eq(ProductSupplierBinding::getProductId, productId)
                            .eq(ProductSupplierBinding::getStatus, 0));

            // 按要货单分组，为每个要货单明细创建汇总记录
            for (PurchaseRequestItem item : entry.getValue()) {
                DemandAggregateItem aggregateItem = new DemandAggregateItem();
                aggregateItem.setAggregateId(aggregateId);
                aggregateItem.setRequestItemId(item.getId()); // 关联要货单明细
                aggregateItem.setRequestId(item.getRequestId()); // 关联要货单
                aggregateItem.setProductId(item.getProductId());
                aggregateItem.setProductName(item.getProductName());
                aggregateItem.setProductCode(item.getProductCode());
                aggregateItem.setSpecification(item.getSpecification());
                aggregateItem.setUnit(item.getUnit());
                aggregateItem.setTotalQuantity(item.getQuantity());
                aggregateItem.setStoreId(request != null ? request.getStoreId() : null);
                aggregateItem.setStoreName(request != null ? request.getStoreName() : null);
                aggregateItem.setStoreCount(storeIds.size());

                // 获取商品分类
                Product product = productMapper.selectById(item.getProductId());
                aggregateItem.setCategoryName(product != null && product.getCategoryName() != null
                        ? product.getCategoryName() : "未分类");

                aggregateItem.setInquiryStatus(StatusEnum.DemandAggregateStatus.PENDING.getValue());
                // ⭐ MyBatis-Plus 全局逻辑删除配置会自动填充 deleted=0，无需手动设置

                demandAggregateItemMapper.insert(aggregateItem);
                aggregateItems.add(aggregateItem);
            }

            log.info("[需求汇总] 商品 {} (ID: {}) 已汇总，关联{}个要货单, 门店数量: {}",
                    first.getProductName(), productId, entry.getValue().size(), storeIds.size());
        }

        return aggregateItems;
    }

    // ==================== 需求汇总列表查询 ====================
    @Override
    public PageResult<AggregateProductDTO> getAggregateProductList(PageParam param, String productName, String inquiryStatus) {
        log.info("[需求汇总商品列表] 开始，询价状态: {}, 商品名称: {}", inquiryStatus, productName);

        Page<AggregateProductDTO> page = new Page<>(param.getPageNum(), param.getPageSize());
        Page<AggregateProductDTO> resultPage = demandAggregateItemMapper.selectProductStatistics(
                page,
                inquiryStatus != null ? inquiryStatus : StatusEnum.DemandAggregateStatus.PENDING.getValue(),
                productName
        );
        log.info("[需求汇总商品列表] 完成，商品数量: {}, 分页后: {}",
                resultPage.getTotal(), resultPage.getRecords().size());
        return PageResult.of(resultPage.getRecords(), resultPage.getTotal(), param.getPageNum(), param.getPageSize());
    }


    // ==================== 审核日志查询 ====================

    @Override
    public List<PurchaseRequestReviewLog> getReviewLogs(Long requestId) {
        log.info("[审核日志查询] 开始查询，要货单ID: {}", requestId);
        
        LambdaQueryWrapper<PurchaseRequestReviewLog> wrapper = new LambdaQueryWrapper<PurchaseRequestReviewLog>()
                .eq(requestId != null, PurchaseRequestReviewLog::getRequestId, requestId)
                .orderByDesc(PurchaseRequestReviewLog::getCreateTime);
        
        List<PurchaseRequestReviewLog> logs = reviewLogMapper.selectList(wrapper);
        
        log.info("[审核日志查询] 查询完成，日志数: {}", logs.size());
        return logs;
    }
}
