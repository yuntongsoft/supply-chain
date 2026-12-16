package com.supplychain.module.store.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.ai.AiAdoptionSupport;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.purchase.dto.PurchaseRequestDetailDTO;
import com.supplychain.module.purchase.dto.PurchaseRequestItemDTO;
import com.supplychain.module.purchase.dto.PurchaseRequestTimelineDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.purchase.entity.*;
import com.supplychain.module.purchase.mapper.*;
import com.supplychain.module.purchase.service.ReplenishmentSuggestionService;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.store.service.StorePurchaseRequestService;
import com.supplychain.module.store.vo.StorePurchaseRequestCreateVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 门店要货单 Service 实现。
 *
 * 时间轴按要货单状态和采购单状态两套枚举分别比较；流程链路里的 JSON 关联
 * 按明细 ID 精确匹配，避免字符串包含造成的误匹配。
 *
 * @author supply-chain
 * @since 2026-06-22
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StorePurchaseRequestServiceImpl implements StorePurchaseRequestService {

    /** 要货单主表 Mapper，负责要货单的增查 */
    private final PurchaseRequestMapper purchaseRequestMapper;
    /** 要货单明细 Mapper，按要货单读取商品需求明细 */
    private final PurchaseRequestItemMapper purchaseRequestItemMapper;
    /** 要货单审核日志 Mapper，用于取最近一次驳回原因 */
    private final PurchaseRequestReviewLogMapper purchaseRequestReviewLogMapper;
    /** 商品 Mapper，用于补全明细中的商品名称、规格与参考价 */
    private final ProductMapper productMapper;
    /** 门店 Mapper，用于取门店名称 */
    private final StoreMapper storeMapper;
    /** 商品供应商绑定 Mapper，用于统计商品的可供货供应商 */
    private final ProductSupplierBindingMapper productSupplierBindingMapper;
    /** 供应商 Mapper，用于取供应商名称 */
    private final SupplierMapper supplierMapper;
    /** 需求汇总明细 Mapper，通过要货明细 ID 关联到汇总记录 */
    private final DemandAggregateItemMapper demandAggregateItemMapper;
    /** 询价单明细 Mapper，用于匹配与要货明细相关的询价条目 */
    private final InquiryOrderItemMapper inquiryOrderItemMapper;
    /** 报价明细 Mapper，用于由询价明细追溯到报价 */
    private final QuoteItemMapper quoteItemMapper;
    /** 采购单明细 Mapper，用于由报价明细追溯到采购单 */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    /** 询价单 Mapper，用于按需求汇总 ID 查询询价单 */
    private final InquiryOrderMapper inquiryOrderMapper;
    /** 采购单 Mapper，用于构建时间轴中的采购与履约节点 */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /** 报价单 Mapper，用于构建时间轴中的报价节点 */
    private final QuoteMapper quoteMapper;
    /** 系统通知服务，要货单提交后推送通知给总部 */
    private final SysNotificationService sysNotificationService;
    /** AI 草稿的采纳回写与失效回退 */
    private final AiAdoptionSupport aiAdoptionSupport;
    /** 补货建议行在要货提交/撤回时的采纳与失效 */
    private final ReplenishmentSuggestionService replenishmentSuggestionService;

    private static final DateTimeFormatter TIMELINE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /**
     * 门店提交要货单：生成 PR 前缀单号，状态置为待审核，逐条写入明细并快照商品信息，
     * 最后向总部推送提交通知。
     *
     * @param vo 要货单创建参数，含期望到货时间、紧急程度、备注与商品明细
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(StorePurchaseRequestCreateVO vo) {
        StoreAccount account = getCurrentAccount();
        Long storeId = account.getStoreId();

        PurchaseRequest request = new PurchaseRequest();
        request.setRequestNo("PR" + IdUtil.getSnowflakeNextIdStr());
        request.setStoreId(storeId);
        Store store = storeMapper.selectById(storeId);
        if (store != null) {
            request.setStoreName(store.getStoreName());
        }
        request.setExpectedArrivalTime(vo.getExpectedArrivalTime());
        request.setUrgentLevel(vo.getUrgentLevel() != null ? vo.getUrgentLevel() : "NORMAL");
        request.setRemark(vo.getRemark() != null ? vo.getRemark() : "");
        request.setStatus(StatusEnum.AuditStatus.PENDING_AUDIT.getValue());
        request.setSubmitTime(LocalDateTime.now());
        purchaseRequestMapper.insert(request);

        if (vo.getItems() != null && !vo.getItems().isEmpty()) {
            // 批量查询商品信息，避免循环内逐条查询
            List<Long> productIds = vo.getItems().stream()
                    .map(StorePurchaseRequestCreateVO.ItemVO::getProductId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .collect(Collectors.toList());
            Map<Long, Product> productMap = productIds.isEmpty() ? Collections.emptyMap() :
                    productMapper.selectBatchIds(productIds).stream()
                            .collect(Collectors.toMap(Product::getId, p -> p));

            for (StorePurchaseRequestCreateVO.ItemVO itemVO : vo.getItems()) {
                PurchaseRequestItem item = new PurchaseRequestItem();
                item.setRequestId(request.getId());
                item.setProductId(itemVO.getProductId());
                Product product = productMap.get(item.getProductId());
                if (product != null) {
                    item.setProductName(product.getProductName());
                    item.setProductCode(product.getProductCode());
                    item.setSpecification(product.getSpecification());
                    item.setUnit(product.getUnit());
                    item.setReferencePrice(product.getReferencePrice());
                }
                item.setQuantity(itemVO.getQuantity());
                item.setRemark(itemVO.getRemark() != null ? itemVO.getRemark() : "");
                purchaseRequestItemMapper.insert(item);
            }

            // 建议行与明细商品一一对应：同一商品重复出现时只认第一条，避免一个建议被两条明细共用
            Map<Long, Long> suggestionByProduct = new LinkedHashMap<>();
            for (StorePurchaseRequestCreateVO.ItemVO itemVO : vo.getItems()) {
                if (itemVO.getProductId() != null && itemVO.getSuggestionId() != null) {
                    suggestionByProduct.putIfAbsent(itemVO.getProductId(), itemVO.getSuggestionId());
                }
            }
            replenishmentSuggestionService.adopt(storeId, account.getId(), suggestionByProduct, request.getId());
        }

        int itemCount = vo.getItems() != null ? vo.getItems().size() : 0;
        sysNotificationService.notifyRequestSubmitted(storeId, request.getStoreName(), request.getRequestNo(), itemCount);

        log.info("门店新建要货单完成, id: {}, storeId: {}", request.getId(), storeId);
    }

    /**
     * 门店端分页查询本门店要货单，支持状态、单号关键词与提交时间区间过滤，
     * 结果批量补全明细与供应商信息。
     *
     * @param param 分页参数
     * @param status 要货单状态，为空时不过滤
     * @param keyword 要货单号关键词，模糊匹配
     * @param startTime 提交时间起，格式 yyyy-MM-dd'T'HH:mm:ss
     * @param endTime 提交时间止，格式 yyyy-MM-dd'T'HH:mm:ss
     * @param rejectedUnread 为 1 时只返回门店还没查看过驳回原因的驳回单
     * @return 要货单分页结果
     */
    @Override
    public PageResult<PurchaseRequestDetailDTO> getList(PageParam param, String status, String keyword, String startTime, String endTime,
                                                        Integer rejectedUnread) {
        Long storeId = getCurrentStoreId();
        Page<PurchaseRequest> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<PurchaseRequest> wrapper = new LambdaQueryWrapper<PurchaseRequest>()
                .eq(PurchaseRequest::getStoreId, storeId)
                .eq(status != null && !status.isEmpty(), PurchaseRequest::getStatus, status)
                .like(keyword != null && !keyword.isEmpty(), PurchaseRequest::getRequestNo, keyword)
                .orderByDesc(PurchaseRequest::getCreateTime);
        // 已读过的驳回单仍留在「全部 / 已驳回」里可回看，只是不再计入首页待办
        if (rejectedUnread != null && rejectedUnread == 1) {
            wrapper.eq(PurchaseRequest::getStatus, StatusEnum.AuditStatus.REJECTED.getValue())
                    .isNull(PurchaseRequest::getRejectAckTime);
        }
        // 与报表的「要货单量」同口径归期
        if (startTime != null && !startTime.isEmpty()) {
            wrapper.apply("COALESCE(submit_time, create_time) >= {0}", parseQueryTime(startTime));
        }
        if (endTime != null && !endTime.isEmpty()) {
            wrapper.apply("COALESCE(submit_time, create_time) <= {0}", parseQueryTime(endTime));
        }
        Page<PurchaseRequest> result = purchaseRequestMapper.selectPage(page, wrapper);

        if (result.getRecords().isEmpty()) {
            return PageResult.of(Collections.emptyList(), result.getTotal(), param.getPageNum(), param.getPageSize());
        }

        // 批量查询所有要货单的明细，避免N+1查询
        List<Long> requestIds = result.getRecords().stream().map(PurchaseRequest::getId).collect(Collectors.toList());
        Map<Long, List<PurchaseRequestItem>> itemsByRequestId = purchaseRequestItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseRequestItem>().in(PurchaseRequestItem::getRequestId, requestIds))
                .stream().collect(Collectors.groupingBy(PurchaseRequestItem::getRequestId));

        // 批量查询门店信息，避免convertToDetailDTO中逐条查询
        Set<Long> storeIds = result.getRecords().stream().map(PurchaseRequest::getStoreId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> storeNameMap = storeIds.isEmpty() ? Collections.emptyMap() :
                storeMapper.selectBatchIds(storeIds).stream().collect(Collectors.toMap(Store::getId, Store::getStoreName));

        List<PurchaseRequestDetailDTO> dtoList = result.getRecords().stream()
                .map(pr -> {
                    PurchaseRequestDetailDTO dto = convertToDetailDTOWithCache(pr, storeNameMap);
                    List<PurchaseRequestItem> items = itemsByRequestId.getOrDefault(pr.getId(), Collections.emptyList());
                    List<PurchaseRequestItemDTO> itemDTOs = items.stream()
                            .map(this::convertToItemDTO)
                            .collect(Collectors.toList());
                    dto.setItems(itemDTOs);
                    fillSupplierInfoForDTO(dto, items);
                    return dto;
                })
                .collect(Collectors.toList());

        return PageResult.of(dtoList, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 门店端查看要货单详情，校验单据归属当前门店，补充预估金额、供应商信息与流程时间轴
     *
     * @param id 要货单 ID
     * @return 要货单详情，含明细、预估金额与时间轴
     */
    @Override
    public PurchaseRequestDetailDTO getDetail(Long id) {
        PurchaseRequest request = purchaseRequestMapper.selectById(id);
        if (request == null) {
            throw new BusinessException("REQUEST_NOT_FOUND", "要货单不存在");
        }

        Long storeId = getCurrentStoreId();
        if (!storeId.equals(request.getStoreId())) {
            throw new BusinessException("NO_PERMISSION", "无权查看其他门店的要货单");
        }

        PurchaseRequestDetailDTO dto = convertToDetailDTO(request);

        List<PurchaseRequestItem> items = purchaseRequestItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseRequestItem>()
                        .eq(PurchaseRequestItem::getRequestId, id));

        List<PurchaseRequestItemDTO> itemDTOs = items.stream()
                .map(this::convertToItemDTO)
                .collect(Collectors.toList());
        dto.setItems(itemDTOs);

        // 批量查询商品价格，避免循环内逐条查询
        List<Long> productIds = items.stream()
                .map(PurchaseRequestItem::getProductId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        BigDecimal estimatedTotalPrice = BigDecimal.ZERO;
        if (!productIds.isEmpty()) {
            Map<Long, BigDecimal> priceMap = productMapper.selectBatchIds(productIds).stream()
                    .filter(p -> p.getReferencePrice() != null)
                    .collect(Collectors.toMap(Product::getId, Product::getReferencePrice));
            for (PurchaseRequestItem item : items) {
                if (item.getProductId() != null && item.getQuantity() != null) {
                    BigDecimal price = priceMap.get(item.getProductId());
                    if (price != null) {
                        estimatedTotalPrice = estimatedTotalPrice.add(price.multiply(item.getQuantity()));
                    }
                }
            }
        }
        dto.setEstimatedPrice(estimatedTotalPrice);

        fillSupplierInfoForDTO(dto, items);

        // 构建流程时间轴（批量查询）
        List<PurchaseRequestTimelineDTO> timeline = buildTimelineOptimized(request, items);
        dto.setTimeline(timeline);

        return dto;
    }

    /**
     * 要货单主表转详情 DTO，只搬运基础字段，明细与时间轴由调用方补充
     */
    private PurchaseRequestDetailDTO convertToDetailDTO(PurchaseRequest request) {
        PurchaseRequestDetailDTO dto = new PurchaseRequestDetailDTO();
        dto.setId(request.getId());
        dto.setRequestNo(request.getRequestNo());
        dto.setStoreId(request.getStoreId());
        // 直接使用已存储的 storeName，避免重复查询
        dto.setStoreName(request.getStoreName() != null ? request.getStoreName() : "");
        dto.setExpectedArrivalTime(request.getExpectedArrivalTime());
        dto.setUrgentLevel(request.getUrgentLevel());
        dto.setStatus(request.getStatus());
        dto.setRemark(request.getRemark());
        dto.setSubmitTime(request.getSubmitTime());
        dto.setCreateTime(request.getCreateTime());
        return dto;
    }

    /**
     * 使用缓存Map转换DTO，避免逐条查询门店
     */
    private PurchaseRequestDetailDTO convertToDetailDTOWithCache(PurchaseRequest request, Map<Long, String> storeNameMap) {
        PurchaseRequestDetailDTO dto = new PurchaseRequestDetailDTO();
        dto.setId(request.getId());
        dto.setRequestNo(request.getRequestNo());
        dto.setStoreId(request.getStoreId());
        dto.setStoreName(storeNameMap.getOrDefault(request.getStoreId(), request.getStoreName() != null ? request.getStoreName() : ""));
        dto.setExpectedArrivalTime(request.getExpectedArrivalTime());
        dto.setUrgentLevel(request.getUrgentLevel());
        dto.setStatus(request.getStatus());
        dto.setRemark(request.getRemark());
        dto.setSubmitTime(request.getSubmitTime());
        dto.setCreateTime(request.getCreateTime());
        return dto;
    }

    /**
     * 要货明细实体转 DTO，供应商名称由后续填充逻辑补上
     */
    private PurchaseRequestItemDTO convertToItemDTO(PurchaseRequestItem item) {
        PurchaseRequestItemDTO dto = new PurchaseRequestItemDTO();
        dto.setId(item.getId());
        dto.setRequestId(item.getRequestId());
        dto.setProductId(item.getProductId());
        dto.setProductName(item.getProductName());
        dto.setProductCode(item.getProductCode());
        dto.setQuantity(item.getQuantity());
        dto.setUnit(item.getUnit());
        dto.setReferencePrice(item.getReferencePrice());
        dto.setSpecification(item.getSpecification());
        dto.setRemark(item.getRemark());
        return dto;
    }

    /**
     * 按商品查询启用的供货绑定（supplierType 为 0 的一级供货），
     * 为明细填充首个绑定供应商名称，并统计去重后的供应商数量
     */
    private void fillSupplierInfoForDTO(PurchaseRequestDetailDTO dto, List<PurchaseRequestItem> items) {
        if (items.isEmpty()) {
            dto.setSupplierCount(0);
            return;
        }

        List<Long> productIds = items.stream()
                .map(PurchaseRequestItem::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());

        if (productIds.isEmpty()) {
            dto.setSupplierCount(0);
            return;
        }

        List<ProductSupplierBinding> bindings = productSupplierBindingMapper.selectList(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .in(ProductSupplierBinding::getProductId, productIds)
                        .eq(ProductSupplierBinding::getStatus, StatusEnum.CommontStatus.ENABLED.getValue())
                        .eq(ProductSupplierBinding::getSupplierType, 0));

        if (bindings.isEmpty()) {
            dto.setSupplierCount(0);
            return;
        }

        List<Long> supplierIds = bindings.stream()
                .map(ProductSupplierBinding::getSupplierId)
                .collect(Collectors.toList());
        List<Supplier> suppliers = supplierMapper.selectList(
                new LambdaQueryWrapper<Supplier>()
                        .in(Supplier::getId, supplierIds));

        Map<Long, String> supplierNameMap = suppliers.stream()
                .collect(Collectors.toMap(Supplier::getId, Supplier::getSupplierName));

        // 构建商品ID到供应商名称的映射（取第一个绑定）
        Map<Long, String> productSupplierMap = new HashMap<>();
        for (ProductSupplierBinding binding : bindings) {
            productSupplierMap.putIfAbsent(binding.getProductId(), supplierNameMap.get(binding.getSupplierId()));
        }

        for (PurchaseRequestItemDTO itemDTO : dto.getItems()) {
            String supplierName = productSupplierMap.get(itemDTO.getProductId());
            if (supplierName != null) {
                itemDTO.setSupplierName(supplierName);
            }
        }

        dto.setSupplierCount((int) supplierIds.stream().distinct().count());
    }

    /**
     * 从登录 Session 取当前门店账号，未登录时抛出业务异常
     */
    private StoreAccount getCurrentAccount() {
        StoreAccount account = (StoreAccount) StpUtil.getTokenSession().get("account");
        if (account == null) {
            throw new BusinessException("NOT_LOGGED_IN", "未登录或登录已过期");
        }
        return account;
    }

    /**
     * 取当前门店账号所属的门店 ID
     */
    private Long getCurrentStoreId() {
        return getCurrentAccount().getStoreId();
    }

    /**
     * 门店撤回待审核的要货单，总部已审核的单据不允许撤回
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void withdraw(Long id) {
        Long storeId = getCurrentStoreId();
        PurchaseRequest request = purchaseRequestMapper.selectById(id);
        if (request == null) {
            throw new BusinessException("RESOURCE_NOT_FOUND", "要货单不存在");
        }
        if (!storeId.equals(request.getStoreId())) {
            throw new BusinessException("FORBIDDEN", "无权操作其他门店的要货单");
        }
        if (!StatusEnum.AuditStatus.PENDING_AUDIT.getValue().equals(request.getStatus())) {
            throw new BusinessException("OPERATION_NOT_ALLOWED", "仅待审核状态的要货单可以撤回");
        }
        // 条件更新防并发：总部刚好审核通过时撤回不得生效
        int affected = purchaseRequestMapper.update(null, new LambdaUpdateWrapper<PurchaseRequest>()
                .eq(PurchaseRequest::getId, id)
                .eq(PurchaseRequest::getStatus, StatusEnum.AuditStatus.PENDING_AUDIT.getValue())
                .set(PurchaseRequest::getStatus, StatusEnum.AuditStatus.WITHDRAWN.getValue()));
        if (affected != 1) {
            throw new BusinessException("OPERATION_NOT_ALLOWED", "要货单状态已变更，请刷新后重试");
        }
        log.info("[门店要货] 撤回要货单成功, id: {}, requestNo: {}, storeId: {}", id, request.getRequestNo(), storeId);
        // 撤回后这张单不再有既成事实可比：已采纳的建议行退回待处置，待执行的串联行由兜底任务按原因跳过
        replenishmentSuggestionService.invalidateByRequest(storeId, id, "要货单已撤回");
        aiAdoptionSupport.invalidate(AiBizType.PURCHASE_REQUEST, id, "要货单已撤回");
    }

    /**
     * 门店确认已查看驳回原因，用于清零首页待办里的驳回提醒
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void ackRejected(Long id) {
        Long storeId = getCurrentStoreId();
        PurchaseRequest request = purchaseRequestMapper.selectById(id);
        if (request == null) {
            throw new BusinessException("RESOURCE_NOT_FOUND", "要货单不存在");
        }
        if (!storeId.equals(request.getStoreId())) {
            throw new BusinessException("FORBIDDEN", "无权操作其他门店的要货单");
        }
        // 非驳回单直接忽略：待办清零只针对驳回，误调不该留下标记
        String rejected = StatusEnum.AuditStatus.REJECTED.getValue();
        if (!rejected.equals(request.getStatus())) {
            return;
        }
        // 条件更新保幂等：重复确认不覆盖首次查看时间，也就没有「再次已读」这件事可记
        int rows = purchaseRequestMapper.update(null, new LambdaUpdateWrapper<PurchaseRequest>()
                .eq(PurchaseRequest::getId, id)
                .eq(PurchaseRequest::getStatus, rejected)
                .isNull(PurchaseRequest::getRejectAckTime)
                .set(PurchaseRequest::getRejectAckTime, LocalDateTime.now()));
        if (rows > 0) {
            log.info("[门店要货] 门店已读驳回提醒, id: {}, requestNo: {}, storeId: {}", id, request.getRequestNo(), storeId);
        }
    }

    /**
     * 构建要货单流程时间轴
     * 批量查询流程数据；状态统一按枚举 code 比较
     */
    private List<PurchaseRequestTimelineDTO> buildTimelineOptimized(PurchaseRequest request, List<PurchaseRequestItem> items) {
        List<PurchaseRequestTimelineDTO> timeline = new ArrayList<>();

        //要货单提交
        timeline.add(PurchaseRequestTimelineDTO.builder()
                .title("提交要货申请")
                .detail("门店提交了要货申请")
                .time(formatDateTime(request.getSubmitTime() != null
                        ? request.getSubmitTime() : request.getCreateTime()))
                .active(true)
                .type("request")
                .relatedId(request.getId())
                .relatedNo(request.getRequestNo())
                .build());

        //审核状态（使用正确的枚举值，逐个状态显式匹配，避免未知状态被当成审核通过）
        if (StatusEnum.AuditStatus.REJECTED.getValue().equals(request.getStatus())) {
            String rejectReason = getLatestRejectReason(request.getId());
            String detail = "要货申请审核未通过";
            if (rejectReason != null && !rejectReason.isEmpty()) {
                detail += "，原因：" + rejectReason;
            }
            timeline.add(PurchaseRequestTimelineDTO.builder()
                    .title("审核驳回")
                    .detail(detail)
                    .time(formatDateTime(request.getUpdateTime()))
                    .active(true)
                    .type("audit")
                    .build());
        } else if (StatusEnum.AuditStatus.WITHDRAWN.getValue().equals(request.getStatus())) {
            timeline.add(PurchaseRequestTimelineDTO.builder()
                    .title("撤回要货申请")
                    .detail("门店主动撤回了要货申请")
                    .time(formatDateTime(request.getUpdateTime()))
                    .active(true)
                    .type("audit")
                    .build());
        } else if (StatusEnum.AuditStatus.APPROVED.getValue().equals(request.getStatus())) {
            timeline.add(PurchaseRequestTimelineDTO.builder()
                    .title("审核通过")
                    .detail("后台审核通过，进入需求汇总")
                    .time(formatDateTime(request.getUpdateTime()))
                    .active(true)
                    .type("audit")
                    .build());
        }

        //批量查询流程数据
        FlowData flowData = batchQueryFlowData(items);

        //添加询价节点
        for (InquiryOrder inquiry : flowData.inquiries) {
            String detail = String.format("已发起询价，涉及%d个商品", flowData.inquiryItemCountMap.getOrDefault(inquiry.getId(), 0));
            timeline.add(PurchaseRequestTimelineDTO.builder()
                    .title("发起询价")
                    .detail(detail)
                    .time(formatDateTime(inquiry.getCreateTime()))
                    .active(true)
                    .type("inquiry")
                    .relatedId(inquiry.getId())
                    .relatedNo(inquiry.getInquiryNo())
                    .build());
        }

        //添加报价节点
        for (Quote quote : flowData.quotes) {
            if (quote.getQuoteSubmitTime() != null) {
                String supplierName = flowData.supplierNameMap.getOrDefault(quote.getSupplierId(), "未知供应商");
                String detail = String.format("%s 已提交报价", supplierName);
                timeline.add(PurchaseRequestTimelineDTO.builder()
                        .title("供应商报价")
                        .detail(detail)
                        .time(formatDateTime(quote.getQuoteSubmitTime()))
                        .active(true)
                        .type("quote")
                        .relatedId(quote.getId())
                        .build());
            }
        }

        //添加采购节点
        for (PurchaseOrder order : flowData.purchaseOrders) {
            String detail = String.format("已生成采购单，总金额￥%.2f",
                    order.getTotalAmount() != null ? order.getTotalAmount() : BigDecimal.ZERO);
            timeline.add(PurchaseRequestTimelineDTO.builder()
                    .title("生成采购单")
                    .detail(detail)
                    .time(formatDateTime(order.getCreateTime()))
                    .active(true)
                    .type("purchase")
                    .relatedId(order.getId())
                    .relatedNo(order.getOrderNo())
                    .build());
        }

        //正确获取关联的采购单状态（而非使用 PurchaseRequest 的状态）
        if (!flowData.purchaseOrders.isEmpty()) {
            // 获取最新的采购单状态作为流程状态
            PurchaseOrder latestOrder = flowData.purchaseOrders.stream()
                    .max(Comparator.comparing(PurchaseOrder::getCreateTime))
                    .orElse(null);

            if (latestOrder != null) {
                String status = latestOrder.getStatus();

                if (StatusEnum.PurchaseOrderStatus.PICKING.getValue().equals(status)) {
                    timeline.add(PurchaseRequestTimelineDTO.builder()
                            .title("待配货")
                            .detail("等待供应商配货")
                            .time("")
                            .active(true)
                            .type("delivery")
                            .build());
                }
                if (StatusEnum.PurchaseOrderStatus.PICKED.getValue().equals(status)) {
                    timeline.add(PurchaseRequestTimelineDTO.builder()
                            .title("配货完成")
                            .detail("供应商配货完成")
                            .time("")
                            .active(true)
                            .type("delivery")
                            .build());
                }
                if (StatusEnum.PurchaseOrderStatus.SHIPPED.getValue().equals(status) ||
                        StatusEnum.PurchaseOrderStatus.STORE_PENDING_RECEIVE.getValue().equals(status)) {
                    timeline.add(PurchaseRequestTimelineDTO.builder()
                            .title("已发货")
                            .detail("供应商已发货，等待门店收货")
                            .time("")
                            .active(true)
                            .type("delivery")
                            .build());
                }
                if (StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue().equals(status)) {
                    timeline.add(PurchaseRequestTimelineDTO.builder()
                            .title("履约异常")
                            .detail("采购订单异常")
                            .time(formatDateTime(latestOrder.getUpdateTime()))
                            .active(true)
                            .type("receipt")
                            .build());
                }
                if (StatusEnum.PurchaseOrderStatus.RECEIVED.getValue().equals(status)) {
                    timeline.add(PurchaseRequestTimelineDTO.builder()
                            .title("已收货")
                            .detail("门店已签收，流程完成")
                            .time(formatDateTime(latestOrder.getUpdateTime()))
                            .active(true)
                            .type("receipt")
                            .build());
                }
            }
        }

        // 按时间排序
        timeline.sort((t1, t2) -> {
            String time1 = t1.getTime();
            String time2 = t2.getTime();
            if ((time1 == null || time1.isEmpty()) && (time2 == null || time2.isEmpty())) return 0;
            if (time1 == null || time1.isEmpty()) return 1;
            if (time2 == null || time2.isEmpty()) return -1;
            return time1.compareTo(time2);
        });

        return timeline;
    }

    /**
     * 批量查询流程数据（不加载 InquiryOrderItem 全量数据）
     */
    private FlowData batchQueryFlowData(List<PurchaseRequestItem> items) {
        FlowData flowData = new FlowData();
    
        List<Long> requestItemIds = items.stream()
                .map(PurchaseRequestItem::getId)
                .collect(Collectors.toList());
    
        if (requestItemIds.isEmpty()) {
            return flowData;
        }
    
        //批量查询汇总明细
        List<DemandAggregateItem> aggregateItems = demandAggregateItemMapper.selectList(
                new LambdaQueryWrapper<DemandAggregateItem>()
                        .in(DemandAggregateItem::getRequestItemId, requestItemIds));
    
        if (aggregateItems.isEmpty()) {
            return flowData;
        }

        //通过 aggregateId 批量查询询价单
        Set<Long> aggregateIds = aggregateItems.stream()
                .map(DemandAggregateItem::getAggregateId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        if (aggregateIds.isEmpty()) {
            return flowData;
        }

        // 按 aggregateId 查询询价单（只查询相关询价单，不全量查询）
        List<InquiryOrder> relatedInquiries = inquiryOrderMapper.selectList(
                new LambdaQueryWrapper<InquiryOrder>()
                        .in(InquiryOrder::getAggregateId, aggregateIds));

        if (relatedInquiries.isEmpty()) {
            return flowData;
        }

        flowData.inquiries = relatedInquiries;

        //通过 inquiryId 批量查询询价明细
        Set<Long> inquiryIds = relatedInquiries.stream()
                .map(InquiryOrder::getId)
                .collect(Collectors.toSet());

        Set<Long> aggregateItemIds = aggregateItems.stream()
                .map(DemandAggregateItem::getId)
                .collect(Collectors.toSet());

        List<InquiryOrderItem> allInquiryItems = inquiryOrderItemMapper.selectList(
                new LambdaQueryWrapper<InquiryOrderItem>()
                        .in(InquiryOrderItem::getInquiryId, inquiryIds));

        Map<Long, Integer> inquiryItemCountMap = new HashMap<>();
        Map<Long, List<Long>> inquiryItemToQuoteItemIds = new HashMap<>();

        for (InquiryOrderItem inquiryItem : allInquiryItems) {
            if (inquiryItem.getAggregateItemIds() != null && !inquiryItem.getAggregateItemIds().isEmpty()) {
                try {
                    List<Long> ids = JSONUtil.toList(inquiryItem.getAggregateItemIds(), Long.class);
                    boolean containsAny = ids.stream().anyMatch(aggregateItemIds::contains);

                    if (containsAny) {
                        inquiryItemCountMap.merge(inquiryItem.getInquiryId(), 1, Integer::sum);
                        inquiryItemToQuoteItemIds.put(inquiryItem.getId(), new ArrayList<>());
                    }
                } catch (Exception e) {
                    log.warn("解析 JSON 失败: {}", inquiryItem.getAggregateItemIds(), e);
                }
            }
        }

        flowData.inquiryItemCountMap = inquiryItemCountMap;

        //批量查询报价明细和报价单
        List<Long> inquiryItemIdList = new ArrayList<>(inquiryItemToQuoteItemIds.keySet());
        if (!inquiryItemIdList.isEmpty()) {
            List<QuoteItem> quoteItems = quoteItemMapper.selectList(
                    new LambdaQueryWrapper<QuoteItem>()
                            .in(QuoteItem::getInquiryItemId, inquiryItemIdList));

            Set<Long> quoteIds = quoteItems.stream()
                    .map(QuoteItem::getQuoteId)
                    .collect(Collectors.toSet());

            if (!quoteIds.isEmpty()) {
                flowData.quotes = quoteMapper.selectList(
                        new LambdaQueryWrapper<Quote>()
                                .in(Quote::getId, quoteIds));

                Set<Long> supplierIds = flowData.quotes.stream()
                        .map(Quote::getSupplierId)
                        .collect(Collectors.toSet());

                if (!supplierIds.isEmpty()) {
                    List<Supplier> suppliers = supplierMapper.selectList(
                            new LambdaQueryWrapper<Supplier>()
                                    .in(Supplier::getId, supplierIds));
                    flowData.supplierNameMap = suppliers.stream()
                            .collect(Collectors.toMap(Supplier::getId, Supplier::getSupplierName));
                }

                //批量查询采购明细和采购单
                List<Long> quoteItemIds = quoteItems.stream()
                        .map(QuoteItem::getId)
                        .collect(Collectors.toList());

                if (!quoteItemIds.isEmpty()) {
                    List<PurchaseOrderItem> purchaseItems = purchaseOrderItemMapper.selectList(
                            new LambdaQueryWrapper<PurchaseOrderItem>()
                                    .in(PurchaseOrderItem::getQuoteItemId, quoteItemIds));

                    Set<Long> orderIds = purchaseItems.stream()
                            .map(PurchaseOrderItem::getOrderId)
                            .collect(Collectors.toSet());

                    if (!orderIds.isEmpty()) {
                        flowData.purchaseOrders = purchaseOrderMapper.selectList(
                                new LambdaQueryWrapper<PurchaseOrder>()
                                        .in(PurchaseOrder::getId, orderIds));
                    }
                }
            }
        }

        return flowData;
    }

    /**
     * 内部类：流程数据缓存
     */
    private static class FlowData {
        List<InquiryOrder> inquiries = new ArrayList<>();
        List<Quote> quotes = new ArrayList<>();
        List<PurchaseOrder> purchaseOrders = new ArrayList<>();
        Map<Long, Integer> inquiryItemCountMap = new HashMap<>();
        Map<Long, String> supplierNameMap = new HashMap<>();
    }

    /**
     * 统计指定询价单下的明细条数，无数据时返回 0
     */
    private int countInquiryItemsForInquiry(Long inquiryId) {
        Long count = inquiryOrderItemMapper.selectCount(
                new LambdaQueryWrapper<InquiryOrderItem>()
                        .eq(InquiryOrderItem::getInquiryId, inquiryId));
        return count != null ? count.intValue() : 0;
    }

    /**
     * 按 yyyy-MM-dd HH:mm 格式化时间轴时间，入参为空时返回空字符串
     */
    private String formatDateTime(LocalDateTime dateTime) {
        if (dateTime == null) {
            return "";
        }
        return dateTime.format(TIMELINE_FORMATTER);
    }

    /**
     * 获取最新的驳回原因
     */
    private String getLatestRejectReason(Long requestId) {
        PurchaseRequestReviewLog latestLog = purchaseRequestReviewLogMapper.selectOne(
                new LambdaQueryWrapper<PurchaseRequestReviewLog>()
                        .eq(PurchaseRequestReviewLog::getRequestId, requestId)
                        .eq(PurchaseRequestReviewLog::getReviewResult, 1)  // 1-驳回
                        .orderByDesc(PurchaseRequestReviewLog::getCreateTime)
                        .last("LIMIT 1"));
        return latestLog != null ? latestLog.getRejectReason() : null;
    }

    /**
     * 管理后台按门店分页查询要货记录，不校验登录门店，额外补商品摘要与明细条数
     *
     * @param storeId 门店 ID
     * @param param 分页参数
     * @return 要货单分页结果
     */
    @Override
    public PageResult<PurchaseRequestDetailDTO> getListForAdmin(Long storeId, PageParam param) {
        log.info("[管理后台-门店要货记录] 查询门店ID: {}, 页码: {}, 每页数量: {}", storeId, param.getPageNum(), param.getPageSize());

        Page<PurchaseRequest> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<PurchaseRequest> wrapper = new LambdaQueryWrapper<PurchaseRequest>()
                .eq(PurchaseRequest::getStoreId, storeId)
                .orderByDesc(PurchaseRequest::getCreateTime);
        Page<PurchaseRequest> result = purchaseRequestMapper.selectPage(page, wrapper);

        if (result.getRecords().isEmpty()) {
            return PageResult.of(Collections.emptyList(), result.getTotal(), param.getPageNum(), param.getPageSize());
        }

        // 批量查询所有要货单的明细，避免N+1查询
        List<Long> requestIds = result.getRecords().stream().map(PurchaseRequest::getId).collect(Collectors.toList());
        Map<Long, List<PurchaseRequestItem>> itemsByRequestId = purchaseRequestItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseRequestItem>().in(PurchaseRequestItem::getRequestId, requestIds))
                .stream().collect(Collectors.groupingBy(PurchaseRequestItem::getRequestId));

        List<PurchaseRequestDetailDTO> dtoList = result.getRecords().stream()
                .map(pr -> {
                    PurchaseRequestDetailDTO dto = convertToDetailDTO(pr);
                    List<PurchaseRequestItem> items = itemsByRequestId.getOrDefault(pr.getId(), Collections.emptyList());

                    List<PurchaseRequestItemDTO> itemDTOs = items.stream()
                            .map(this::convertToItemDTO)
                            .collect(Collectors.toList());
                    dto.setItems(itemDTOs);

                    dto.setItemCount(items.size());
                    String productSummary = items.stream()
                            .map(PurchaseRequestItem::getProductName)
                            .distinct()
                            .limit(3)
                            .collect(Collectors.joining("、"));
                    if (items.size() > 3) {
                        productSummary += " 等";
                    }
                    dto.setProductSummary(productSummary);

                    fillSupplierInfoForDTO(dto, items);
                    return dto;
                })
                .collect(Collectors.toList());

        return PageResult.of(dtoList, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 管理后台查看要货单详情，不做门店归属校验，返回明细、商品摘要、供应商与流程时间轴
     *
     * @param id 要货单 ID
     * @return 要货单详情
     */
    @Override
    public PurchaseRequestDetailDTO getDetailForAdmin(Long id) {
        log.info("[管理后台-要货单详情] 查询要货单ID: {}", id);
        PurchaseRequest request = purchaseRequestMapper.selectById(id);
        if (request == null) {
            throw new BusinessException("REQUEST_NOT_FOUND", "要货单不存在");
        }

        PurchaseRequestDetailDTO dto = convertToDetailDTO(request);

        List<PurchaseRequestItem> items = purchaseRequestItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseRequestItem>()
                        .eq(PurchaseRequestItem::getRequestId, id));

        List<PurchaseRequestItemDTO> itemDTOs = items.stream()
                .map(this::convertToItemDTO)
                .collect(Collectors.toList());
        dto.setItems(itemDTOs);
        dto.setItemCount(items.size());

        String productSummary = items.stream()
                .map(PurchaseRequestItem::getProductName)
                .distinct()
                .limit(3)
                .collect(Collectors.joining("、"));
        if (items.size() > 3) {
            productSummary += " 等";
        }
        dto.setProductSummary(productSummary);

        fillSupplierInfoForDTO(dto, items);

        List<PurchaseRequestTimelineDTO> timeline = buildTimelineOptimized(request, items);
        dto.setTimeline(timeline);

        return dto;
    }

    private LocalDateTime parseQueryTime(String value) {
        try {
            return LocalDateTime.parse(value);
        } catch (DateTimeParseException e) {
            throw new BusinessException("时间格式不正确");
        }
    }
}