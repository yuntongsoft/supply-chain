package com.supplychain.module.purchase.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.InquiryModeEnum;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.dto.QuoteItemDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderAdminDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderFulfillmentDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderItemAdminDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderStatisticsDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.inquiry.service.InquiryOrderService;
import com.supplychain.module.purchase.entity.*;
import com.supplychain.module.purchase.mapper.*;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.purchase.service.PurchaseOrderService;
import com.supplychain.module.supplier.service.SupplierManagementService;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.purchase.vo.DirectPurchaseOrderCreateVO;
import com.supplychain.module.purchase.vo.PurchaseOrderCreateVO;
import com.supplychain.module.purchase.vo.PurchaseOrderPreEditVO;
import com.supplychain.module.purchase.vo.PurchasePriceUpdateItem;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 采购单 Service 实现。
 *
 * @author supply-chain
 * @since 2026-06-02
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PurchaseOrderServiceImpl implements PurchaseOrderService {

    /**
     * 采购单 Mapper
     */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /**
     * 采购单明细 Mapper，按订单与门店维度维护商品明细
     */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    /**
     * 采购单履约记录 Mapper
     */
    private final PurchaseOrderFulfillmentMapper fulfillmentMapper;
    /**
     * 采购单异常 Mapper
     */
    private final PurchaseOrderAbnormalMapper abnormalMapper;
    /**
     * 报价单 Mapper
     */
    private final QuoteMapper quoteMapper;
    /**
     * 报价明细 Mapper，择优下单时按报价明细创建采购明细
     */
    private final QuoteItemMapper quoteItemMapper;
    /**
     * 询价单 Mapper
     */
    private final InquiryOrderMapper inquiryOrderMapper;
    /**
     * 询价单明细 Mapper
     */
    private final InquiryOrderItemMapper inquiryOrderItemMapper;
    /**
     * 要货单 Mapper
     */
    private final PurchaseRequestMapper purchaseRequestMapper;
    /**
     * 要货单明细 Mapper，追溯采购明细的门店来源
     */
    private final PurchaseRequestItemMapper purchaseRequestItemMapper;
    /**
     * 门店 Mapper，用于回填门店名称与地址
     */
    private final StoreMapper storeMapper;
    /**
     * 需求汇总明细 Mapper，无门店分配信息时按需求比例分摊
     */
    private final DemandAggregateItemMapper demandAggregateItemMapper;
    /**
     * 供应商管理服务，下单或异常后重算供应商统计指标
     */
    private final SupplierManagementService supplierManagementService;
    /**
     * 系统通知服务，发送中标、未中标与采购单下达通知
     */
    private final SysNotificationService sysNotificationService;
    /**
     * 分布式锁，防止同一询价单重复生成采购单
     */
    private final DistributedLock distributedLock;
    /**
     * 询价单服务，下单前在同一事务内同步采购价
     */
    private final InquiryOrderService inquiryOrderService;

    // ==================== 分页查询 ====================

    /**
     * 采购单分页查询，支持单状态、多状态、单号关键字、时间区间与是否包含已完成过滤，
     * 并批量加载明细后转换为管理端 DTO
     *
     * @param param           分页参数
     * @param status          单个状态值，可为空
     * @param statuses        逗号分隔的多个状态值，可为空
     * @param keyword         采购单号关键字，可为空
     * @param includeCompleted 是否包含已完结订单，可为空
     * @param createTimeStart 创建时间起（yyyy-MM-dd），可为空
     * @param createTimeEnd   创建时间止（yyyy-MM-dd），可为空
     * @return 采购单分页结果
     */
    @Override
    public PageResult<PurchaseOrderAdminDTO> page(PageParam param, String status, String statuses, String keyword, Boolean includeCompleted, String createTimeStart, String createTimeEnd) {
        log.info("[采购单分页查询] 开始查询，参数: pageNum={}, pageSize={}, status={}, statuses={}, keyword={}",
                param.getPageNum(), param.getPageSize(), status, statuses, keyword);

        Page<PurchaseOrder> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<PurchaseOrder> wrapper = buildPurchaseOrderWrapper(status, statuses, keyword, includeCompleted, createTimeStart, createTimeEnd);
        Page<PurchaseOrder> result = purchaseOrderMapper.selectPage(page, wrapper);

        // 批量加载所有采购单的明细
        List<PurchaseOrderAdminDTO> dtoList = Collections.emptyList();
        if (!result.getRecords().isEmpty()) {
            List<Long> orderIds = result.getRecords().stream()
                    .map(PurchaseOrder::getId)
                    .collect(Collectors.toList());

            List<PurchaseOrderItem> allItems = purchaseOrderItemMapper.selectList(
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .in(PurchaseOrderItem::getOrderId, orderIds));

            // 按订单ID分组
            Map<Long, List<PurchaseOrderItem>> itemsByOrderId = allItems.stream()
                    .collect(Collectors.groupingBy(PurchaseOrderItem::getOrderId));

            // 转换为DTO
            dtoList = result.getRecords().stream()
                    .map(order -> convertToAdminDTO(order, itemsByOrderId.getOrDefault(order.getId(), Collections.emptyList())))
                    .collect(Collectors.toList());
        }

        log.info("[采购单分页查询] 查询完成，总数: {}, 当前页记录数: {}", result.getTotal(), dtoList.size());
        return PageResult.of(dtoList, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 查询采购单详情，连同全部明细一起转换为管理端 DTO
     *
     * @param id 采购单 ID
     * @return 采购单详情，不存在时抛出业务异常
     */
    @Override
    public PurchaseOrderAdminDTO getById(Long id) {
        log.info("[采购单详情查询] 开始查询，ID: {}", id);

        PurchaseOrder order = purchaseOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("PURCHASE_ORDER_NOT_FOUND", "采购单不存在");
        }

        List<PurchaseOrderItem> items = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, id));

        PurchaseOrderAdminDTO dto = convertToAdminDTO(order, items);
        log.info("[采购单详情查询] 查询完成，订单号: {}", order.getOrderNo());
        return dto;
    }

    // ==================== 择优下单 ====================

    /**
     * 按选中的报价明细下单：依次完成参数校验、数据准备、创建采购单与明细、
     * 生成履约记录并回写询价单和报价单状态
     *
     * @param quoteItemIds 选中的报价明细 ID 列表
     */
    @Override
    @Transactional(rollbackFor = Exception.class, timeout = 30)
    public void createFromQuotes(List<Long> quoteItemIds) {
        log.info("[采购单创建-择优下单] 开始处理，选中的报价明细IDs: {}", quoteItemIds);

        try {
            // 参数校验
            validateQuoteItems(quoteItemIds);

            // 数据准备
            PurchaseOrderServiceImpl.QuoteData quoteData = prepareQuoteData(quoteItemIds);

            // 创建采购单
            PurchaseOrder purchaseOrder = createPurchaseOrder(quoteData);

            // 创建采购明细
            createPurchaseOrderItems(purchaseOrder, quoteData);

            // 创建履约记录
            createFulfillmentRecord(purchaseOrder.getId());

            // 更新相关状态
            updateRelatedStatus(quoteData);

            log.info("[采购单创建-择优下单] 成功创建采购单，订单号: {}, 供应商: {}",
                    purchaseOrder.getOrderNo(), quoteData.getQuote().getSupplierName());
        } catch (BusinessException e) {
            log.error("[采购单创建-择优下单] 业务异常: {}", e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("[采购单创建-择优下单] 系统异常: {}", e.getMessage(), e);
            throw new BusinessException("CREATE_PURCHASE_ORDER_FAILED", "创建采购单失败，请稍后重试", e);
        }
    }

    // ==================== 多供应商采购下单 ====================


    /**
     * 校验询价单是否存在
     */
    private InquiryOrder validateInquiryExists(Long inquiryId) {
        InquiryOrder inquiry = inquiryOrderMapper.selectById(inquiryId);
        if (inquiry == null) {
            throw new BusinessException("INQUIRY_NOT_FOUND", "询价单不存在");
        }
        return inquiry;
    }

    // ==================== 异常标记 ====================

    /**
     * 手动标记采购单异常：已完结订单不允许标记，写入异常记录并将订单状态改为异常，
     * 同时生成履约异常记录、重算供应商指标并发送通知
     *
     * @param id          采购单 ID
     * @param type        异常类型
     * @param description 异常描述
     * @param action      处理动作，等于终止重采时记为终止重采，否则记为线上沟通
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markAbnormal(Long id, String type, String description, String action) {
        log.warn("[标记异常] 准备标记采购单{}异常，异常类型: {}", id, type);

        PurchaseOrder order = purchaseOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("PURCHASE_ORDER_NOT_FOUND", "采购单不存在");
        }

        // 使用枚举判断状态
        if (StatusEnum.PurchaseOrderStatus.RECEIVED.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "采购单已完结，无法标记异常");
        }

        // 创建异常记录
        PurchaseOrderAbnormal abnormal = new PurchaseOrderAbnormal();
        abnormal.setOrderId(id);
        abnormal.setAbnormalType(type);
        abnormal.setDescription(description);
        abnormal.setHandleMethod(StatusEnum.AbnormalHandleMethod.TERMINATE_REPURCHASE.getCode().equals(action) ?
                StatusEnum.AbnormalHandleMethod.TERMINATE_REPURCHASE.getCode() :
                StatusEnum.AbnormalHandleMethod.ONLINE_COMMUNICATION.getCode());
        abnormal.setOperatorId(LoginUserUtil.getUserId());
        abnormal.setOperatorName(Optional.ofNullable(LoginUserUtil.getUser())
                .map(SysUser::getRealName).orElse("系统"));
        abnormalMapper.insert(abnormal);

        // 更新采购单状态为履约异常
        PurchaseOrder orderUpdate = new PurchaseOrder();
        orderUpdate.setId(id);
        orderUpdate.setStatus(StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue());
        purchaseOrderMapper.updateById(orderUpdate);

        // 创建履约异常记录
        PurchaseOrderFulfillment fulfillment = new PurchaseOrderFulfillment();
        fulfillment.setOrderId(id);
        fulfillment.setStage(StatusEnum.StageStatus.EXCEPTION.getValue());
        fulfillment.setOperatorId(LoginUserUtil.getUserId());
        fulfillment.setOperatorName(Optional.ofNullable(LoginUserUtil.getUser())
                .map(SysUser::getRealName).orElse("系统"));
        fulfillmentMapper.insert(fulfillment);

        log.warn("[标记异常] 采购单{}标记异常完成，类型: {}, 处理方式: {}", id, type, action);

        // 重新计算供应商统计指标（履约评分等）
        if (order.getSupplierId() != null) {
            supplierManagementService.recalculateSupplierStats(order.getSupplierId());
            // 发送履约异常通知（供应商 + 管理员）
            sysNotificationService.notifyAbnormal(order.getSupplierId(), order.getOrderNo());
        }
    }

    // ==================== 履约进度 ====================

    /**
     * 查询采购单履约进度，按阶段升序返回并批量回填门店名称
     *
     * @param id 采购单 ID
     * @return 履约记录列表，无记录时返回空列表
     */
    @Override
    public List<PurchaseOrderFulfillmentDTO> getFulfillmentProgress(Long id) {
        // 查询履约记录
        List<PurchaseOrderFulfillmentDTO> fulfillments = fulfillmentMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderFulfillment>()
                        .eq(PurchaseOrderFulfillment::getOrderId, id)
                        .orderByAsc(PurchaseOrderFulfillment::getStage)).stream().map(fulfillment -> {
                            PurchaseOrderFulfillmentDTO dto = new PurchaseOrderFulfillmentDTO();
                            BeanUtils.copyProperties(fulfillment, dto);
                            return dto;
        }).collect(Collectors.toList());

        if (fulfillments.isEmpty()) {
            return Collections.emptyList();
        }

        // 批量查询门店信息
        Set<Long> storeIds = fulfillments.stream()
                .map(PurchaseOrderFulfillmentDTO::getStoreId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, String> storeNameMap = Collections.emptyMap();
        if (!storeIds.isEmpty()) {
            List<Store> stores = storeMapper.selectBatchIds(storeIds);
            storeNameMap = stores.stream()
                    .collect(Collectors.toMap(Store::getId, Store::getStoreName));
        }

        // 设置门店名称
        Map<Long, String> finalStoreNameMap = storeNameMap;
        for (PurchaseOrderFulfillmentDTO fulfillment : fulfillments) {
            if (fulfillment.getStoreId() != null) {
                fulfillment.setStoreName(finalStoreNameMap.get(fulfillment.getStoreId()));
            }
        }

        return fulfillments;
    }

    // ==================== 履约看板 ====================

    /**
     * 履约看板数据：取待配货、配货中、配货完成、已发货、门店待收货等履约中订单，
     * 批量加载明细后转换为管理端 DTO，按创建时间倒序
     *
     * @return 履约中采购单列表
     */
    @Override
    public List<PurchaseOrderAdminDTO> getFulfillmentDashboard() {
        log.info("[履约看板查询] 开始查询履约中的订单");

        // 使用枚举值，避免硬编码中文
        List<String> dashboardStatuses = Arrays.asList(
                StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue(),
                StatusEnum.PurchaseOrderStatus.PICKING.getValue(),
                StatusEnum.PurchaseOrderStatus.PICKED.getValue(),
                StatusEnum.PurchaseOrderStatus.SHIPPED.getValue(),
                StatusEnum.PurchaseOrderStatus.STORE_PENDING_RECEIVE.getValue()
        );

        List<PurchaseOrder> orders = purchaseOrderMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrder>()
                        .in(PurchaseOrder::getStatus, dashboardStatuses)
                        .orderByDesc(PurchaseOrder::getCreateTime));

        if (orders.isEmpty()) {
            log.info("[履约看板查询] 无数据");
            return Collections.emptyList();
        }

        // 批量加载所有采购单的明细
        List<Long> orderIds = orders.stream()
                .map(PurchaseOrder::getId)
                .collect(Collectors.toList());

        List<PurchaseOrderItem> allItems = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .in(PurchaseOrderItem::getOrderId, orderIds));

        // 按订单ID分组
        Map<Long, List<PurchaseOrderItem>> itemsByOrderId = allItems.stream()
                .collect(Collectors.groupingBy(PurchaseOrderItem::getOrderId));

        // 转换为DTO
        List<PurchaseOrderAdminDTO> dtoList = orders.stream()
                .map(order -> convertToAdminDTO(order, itemsByOrderId.getOrDefault(order.getId(), Collections.emptyList())))
                .collect(Collectors.toList());

        log.info("[履约看板查询] 查询完成，订单数: {}", dtoList.size());
        return dtoList;
    }

    // ==================== 采购单统计 ====================

    /**
     * 采购单统计：用一条聚合 SQL 统计各状态数量，再归并为待配货、配货、已发货、
     * 待收货、已完成、异常六类指标
     *
     * @return 采购单统计数据
     */
    @Override
    public PurchaseOrderStatisticsDTO getStatistics() {
        log.info("[采购单统计查询] 开始查询");

        // 一条聚合 SQL 统计各状态数量，避免逐状态查询
        List<Map<String, Object>> statsList = purchaseOrderMapper.selectStatusStatistics();
        Map<String, Long> countByStatus = statsList.stream()
                .collect(Collectors.toMap(
                        m -> (String) m.get("status"),
                        m -> ((Number) m.get("cnt")).longValue()));

        long pendingPicking = countByStatus.getOrDefault(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue(), 0L)
                + countByStatus.getOrDefault(StatusEnum.PurchaseOrderStatus.PICKING.getValue(), 0L);
        long picking = countByStatus.getOrDefault(StatusEnum.PurchaseOrderStatus.PICKED.getValue(), 0L);
        long shipped = countByStatus.getOrDefault(StatusEnum.PurchaseOrderStatus.SHIPPED.getValue(), 0L);
        long pendingReceive = countByStatus.getOrDefault(StatusEnum.PurchaseOrderStatus.STORE_PENDING_RECEIVE.getValue(), 0L)
                + countByStatus.getOrDefault(StatusEnum.PurchaseOrderStatus.PARTIALLY_RECEIVED.getValue(), 0L);
        long completed = countByStatus.getOrDefault(StatusEnum.PurchaseOrderStatus.RECEIVED.getValue(), 0L);
        long abnormal = countByStatus.getOrDefault(StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue(), 0L)
                + countByStatus.getOrDefault(StatusEnum.PurchaseOrderStatus.PARTIALLY_ABNORMAL.getValue(), 0L);

        PurchaseOrderStatisticsDTO statistics = PurchaseOrderStatisticsDTO.builder()
                .pendingPicking(pendingPicking)
                .picking(picking)
                .shipped(shipped)
                .pendingReceive(pendingReceive)
                .completed(completed)
                .abnormal(abnormal)
                .build();

        log.info("[采购单统计查询] 查询完成");
        return statistics;
    }

    // ==================== 私有方法 ====================

    /**
     * 构建采购单查询条件
     */
    private LambdaQueryWrapper<PurchaseOrder> buildPurchaseOrderWrapper(String status, String statuses, String keyword,
                                                                        Boolean includeCompleted,
                                                                        String createTimeStart, String createTimeEnd) {
        List<String> statusList = statuses == null || statuses.isBlank()
                ? Collections.emptyList()
                : Arrays.stream(statuses.split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .collect(Collectors.toList());
        return new LambdaQueryWrapper<PurchaseOrder>()
                .eq(status != null && !status.isEmpty(), PurchaseOrder::getStatus, status)
                .in(!statusList.isEmpty(), PurchaseOrder::getStatus, statusList)
                .like(keyword != null && !keyword.isEmpty(), PurchaseOrder::getOrderNo, keyword)
                .ge(createTimeStart != null && !createTimeStart.isEmpty(), PurchaseOrder::getCreateTime, createTimeStart)
                .le(createTimeEnd != null && !createTimeEnd.isEmpty(), PurchaseOrder::getCreateTime, createTimeEnd + " 23:59:59")
                .orderByDesc(PurchaseOrder::getCreateTime);
    }

    /**
     * 校验报价明细参数
     */
    private void validateQuoteItems(List<Long> quoteItemIds) {
        if (quoteItemIds == null || quoteItemIds.isEmpty()) {
            throw new BusinessException("QUOTE_ITEMS_EMPTY", "请选择至少一个报价明细");
        }
    }

    /**
     * 准备报价数据
     */
    private PurchaseOrderServiceImpl.QuoteData prepareQuoteData(List<Long> quoteItemIds) {
        List<QuoteItem> selectedItems = quoteItemMapper.selectBatchIds(quoteItemIds);
        if (selectedItems.isEmpty()) {
            throw new BusinessException("QUOTE_ITEMS_NOT_FOUND", "报价明细不存在");
        }

        QuoteItem firstItem = selectedItems.get(0);
        Quote quote = quoteMapper.selectById(firstItem.getQuoteId());
        if (quote == null) {
            throw new BusinessException("QUOTE_NOT_FOUND", "报价单不存在");
        }

        InquiryOrder inquiry = inquiryOrderMapper.selectById(quote.getInquiryId());
        if (inquiry == null) {
            throw new BusinessException("INQUIRY_NOT_FOUND", "询价单不存在");
        }

        List<InquiryOrderItem> inquiryItems = inquiryOrderItemMapper.selectList(
                new LambdaQueryWrapper<InquiryOrderItem>()
                        .eq(InquiryOrderItem::getInquiryId, inquiry.getId()));

        BigDecimal totalAmount = selectedItems.stream()
                .map(qi -> qi.getSubtotal() != null ? qi.getSubtotal() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new PurchaseOrderServiceImpl.QuoteData(selectedItems, quote, inquiry, inquiryItems, totalAmount);
    }

    /**
     * 创建采购单
     */
    private PurchaseOrder createPurchaseOrder(PurchaseOrderServiceImpl.QuoteData quoteData) {
        PurchaseOrder purchaseOrder = new PurchaseOrder();
        purchaseOrder.setOrderNo("PO" + IdUtil.fastSimpleUUID().substring(0, 16).toUpperCase());
        purchaseOrder.setInquiryId(quoteData.getInquiry().getId());
        purchaseOrder.setQuoteId(quoteData.getQuote().getId());
        purchaseOrder.setSupplierId(quoteData.getQuote().getSupplierId());
        purchaseOrder.setSupplierName(quoteData.getQuote().getSupplierName());
        purchaseOrder.setTotalAmount(quoteData.getTotalAmount());
        purchaseOrder.setStatus(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue());
        // 当前业务仅支持直配
        purchaseOrder.setDeliveryMode(0);
        purchaseOrder.setCrossDock(0);
        purchaseOrderMapper.insert(purchaseOrder);
        log.info("[采购单创建] 已创建采购单: {}, 供应商: {}", purchaseOrder.getOrderNo(), quoteData.getQuote().getSupplierName());
        return purchaseOrder;
    }

    /**
     * 创建采购单明细
     */
    private void createPurchaseOrderItems(PurchaseOrder purchaseOrder, PurchaseOrderServiceImpl.QuoteData quoteData) {
        List<QuoteItem> selectedItems = quoteData.getSelectedItems();
        if (selectedItems == null || selectedItems.isEmpty()) {
            return;
        }

        // 批量查询询价单明细，避免循环内逐条查询
        List<Long> inquiryItemIds = selectedItems.stream()
                .map(QuoteItem::getInquiryItemId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, InquiryOrderItem> inquiryItemMap = inquiryOrderItemMapper.selectBatchIds(inquiryItemIds)
                .stream().collect(Collectors.toMap(InquiryOrderItem::getId, i -> i));

        // 批量查询商品对应的要货明细（一次性按所有productId查询）
        Set<Long> productIds = inquiryItemMap.values().stream()
                .map(InquiryOrderItem::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, List<PurchaseRequestItem>> requestItemsByProductId = Collections.emptyMap();
        if (!productIds.isEmpty()) {
            requestItemsByProductId = purchaseRequestItemMapper.selectList(
                    new LambdaQueryWrapper<PurchaseRequestItem>()
                            .in(PurchaseRequestItem::getProductId, productIds))
                    .stream().collect(Collectors.groupingBy(PurchaseRequestItem::getProductId));
        }

        // 批量查询要货单主表（一次性查询所有requestId）
        Set<Long> requestIds = requestItemsByProductId.values().stream()
                .flatMap(List::stream)
                .map(PurchaseRequestItem::getRequestId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, PurchaseRequest> purchaseRequestMap = Collections.emptyMap();
        if (!requestIds.isEmpty()) {
            purchaseRequestMap = purchaseRequestMapper.selectBatchIds(requestIds)
                    .stream().collect(Collectors.toMap(PurchaseRequest::getId, pr -> pr));
        }

        final Map<Long, List<PurchaseRequestItem>> finalRequestItemsByProductId = requestItemsByProductId;
        final Map<Long, PurchaseRequest> finalPurchaseRequestMap = purchaseRequestMap;

        for (QuoteItem selectedItem : selectedItems) {
            InquiryOrderItem inquiryItem = inquiryItemMap.get(selectedItem.getInquiryItemId());
            if (inquiryItem == null) {
                continue;
            }

            List<PurchaseRequestItem> requestItems = finalRequestItemsByProductId
                    .getOrDefault(inquiryItem.getProductId(), Collections.emptyList());

            for (PurchaseRequestItem pri : requestItems) {
                PurchaseRequest pr = finalPurchaseRequestMap.get(pri.getRequestId());

                PurchaseOrderItem orderItem = new PurchaseOrderItem();
                orderItem.setOrderId(purchaseOrder.getId());
                orderItem.setQuoteItemId(selectedItem.getId()); // 填充上游明细ID
                orderItem.setStoreId(pr != null ? pr.getStoreId() : null);
                orderItem.setStoreName(pr != null ? pr.getStoreName() : "");
                orderItem.setProductId(inquiryItem.getProductId());
                orderItem.setProductName(inquiryItem.getProductName());
                orderItem.setProductCode(inquiryItem.getProductCode());
                orderItem.setSpecification(inquiryItem.getSpecification());
                orderItem.setUnit(inquiryItem.getUnit());
                orderItem.setQuantity(pri.getQuantity());
                orderItem.setUnitPrice(selectedItem.getUnitPrice() != null ? selectedItem.getUnitPrice() : BigDecimal.ZERO);
                orderItem.setSubtotal(orderItem.getUnitPrice().multiply(pri.getQuantity()));
                purchaseOrderItemMapper.insert(orderItem);
            }
        }
    }

    /**
     * 创建履约记录
     */
    private void createFulfillmentRecord(Long orderId) {
        PurchaseOrderFulfillment fulfillment = new PurchaseOrderFulfillment();
        fulfillment.setOrderId(orderId);
        fulfillment.setStage(StatusEnum.StageStatus.PICKING.getValue());
        fulfillment.setOperatorId(LoginUserUtil.getUserId());
        fulfillment.setOperatorName(Optional.ofNullable(LoginUserUtil.getUser())
                .map(SysUser::getRealName).orElse("系统"));
        fulfillmentMapper.insert(fulfillment);
    }

    /**
     * 更新相关状态（询价单、报价单、要货单）
     */
    private void updateRelatedStatus(PurchaseOrderServiceImpl.QuoteData quoteData) {
        // 更新询价单状态为已完成
        InquiryOrder inquiryUpdate = new InquiryOrder();
        inquiryUpdate.setId(quoteData.getInquiry().getId());
        inquiryUpdate.setStatus(StatusEnum.InquiryStatus.COMPLETED.getValue());
        inquiryOrderMapper.updateById(inquiryUpdate);

        // 更新报价单状态为已中标
        Quote quoteUpdate = new Quote();
        quoteUpdate.setId(quoteData.getQuote().getId());
        quoteUpdate.setStatus(StatusEnum.QuoteStatus.WON.getValue());
        quoteMapper.updateById(quoteUpdate);

    }

    /**
     * 转换为管理端DTO
     */
    private PurchaseOrderAdminDTO convertToAdminDTO(PurchaseOrder order, List<PurchaseOrderItem> items) {
        List<PurchaseOrderItemAdminDTO> itemDTOs = items.stream()
                .map(this::convertToItemAdminDTO)
                .collect(Collectors.toList());

        return PurchaseOrderAdminDTO.builder()
                .id(order.getId())
                .orderNo(order.getOrderNo())
                .inquiryId(order.getInquiryId())
                .quoteId(order.getQuoteId())
                .supplierId(order.getSupplierId())
                .supplierName(order.getSupplierName())
                .totalAmount(order.getTotalAmount())
                .status(order.getStatus())
                .createTime(order.getCreateTime() != null ? order.getCreateTime() : LocalDateTime.now()) // NPE保护
                .updateTime(order.getUpdateTime() != null ? order.getUpdateTime() : LocalDateTime.now()) // NPE保护
                .remark(order.getRemark())
                .items(itemDTOs)
                .build();
    }

    /**
     * 转换采购单明细为DTO
     */
    private PurchaseOrderItemAdminDTO convertToItemAdminDTO(PurchaseOrderItem item) {
        return PurchaseOrderItemAdminDTO.builder()
                .id(item.getId())
                .orderId(item.getOrderId())
                .storeId(item.getStoreId())
                .storeName(item.getStoreName())
                .storeAddress(item.getStoreAddress())
                .productId(item.getProductId())
                .productName(item.getProductName())
                .productCode(item.getProductCode())
                .specification(item.getSpecification())
                .unit(item.getUnit())
                .quantity(item.getQuantity())
                .unitPrice(item.getUnitPrice())
                .subtotal(item.getSubtotal())
                .pickingStatus(item.getPickingStatus())
                .build();
    }

    // ==================== 内部类 ====================

    /**
     * 内部类：封装报价相关数据
     */
    @lombok.Data
    @lombok.AllArgsConstructor
    private static class QuoteData {
        /**
         * 选中的报价明细
         */
        private List<QuoteItem> selectedItems;
        /**
         * 报价单
         */
        private Quote quote;
        /**
         * 报价所属询价单
         */
        private InquiryOrder inquiry;
        /**
         * 询价单明细
         */
        private List<InquiryOrderItem> inquiryItems;
        /**
         * 采购总金额（元），为选中报价明细小计之和
         */
        private BigDecimal totalAmount;
    }

    private void applyPriceUpdates(Long inquiryId, List<PurchasePriceUpdateItem> priceUpdates) {
        if (priceUpdates == null || priceUpdates.isEmpty()) {
            return;
        }
        log.info("[下单合并] 同步采购价 {} 条，询价单ID: {}", priceUpdates.size(), inquiryId);
        for (PurchasePriceUpdateItem item : priceUpdates) {
            QuoteItem quoteItem = quoteItemMapper.selectById(item.getQuoteItemId());
            if (quoteItem == null) {
                throw new BusinessException("RESOURCE_NOT_FOUND", "报价明细不存在");
            }
            Quote quote = quoteMapper.selectById(quoteItem.getQuoteId());
            if (quote == null || !inquiryId.equals(quote.getInquiryId())) {
                throw new BusinessException("PARAM_INVALID", "报价明细不属于当前询价单，无法调整采购价");
            }
            inquiryOrderService.updateQuoteItemPurchasePrice(item.getQuoteItemId(), item.getPurchasePrice());
        }
    }

    /**
     * 自动择优下单：先同步采购价，再按中标状态生成采购单
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void autoCreateFromWonQuotes(PurchaseOrderCreateVO vo) {
        Long inquiryId = vo.getInquiryId();
        log.info("[自动择优下单] 开始，询价单ID: {}", inquiryId);

        // 1. 校验询价单是否存在
        InquiryOrder inquiry = validateInquiryExists(inquiryId);
        // 采购价与建单同一事务，建单失败时价格一并回滚
        applyPriceUpdates(inquiryId, vo.getPriceUpdates());

        // 2. 查询该询价单的所有报价及明细（含中标状态）
        List<QuoteDTO> quotes = quoteMapper.selectByInquiryId(inquiryId);
        if (quotes == null || quotes.isEmpty()) {
            throw new BusinessException("NO_QUOTES_FOUND", "该询价单还没有供应商报价");
        }

        // 3. 筛选出中标的报价明细，按供应商分组
        Map<Long, List<QuoteItemDTO>> wonItemsBySupplier = new HashMap<>();
        Map<Long, QuoteDTO> quoteBySupplier = new HashMap<>(); // 记录每个供应商的报价单
        
        for (QuoteDTO quote : quotes) {
            if (quote.getItems() == null || quote.getItems().isEmpty()) {
                continue;
            }

            // 筛选中标的明细（status = 3）
            List<QuoteItemDTO> wonItems = quote.getItems().stream()
                    .filter(item -> StatusEnum.QuoteStatus.WON.getValue().equals(item.getStatus()))
                    .collect(Collectors.toList());

            if (!wonItems.isEmpty()) {
                wonItemsBySupplier.put(quote.getSupplierId(), wonItems);
                quoteBySupplier.put(quote.getSupplierId(), quote); // 保存报价单引用
            }
        }

        if (wonItemsBySupplier.isEmpty()) {
            throw new BusinessException("NO_WON_ITEMS", "没有找到中标的商品，请先进行评标");
        }

        log.info("[自动择优下单] 找到 {} 个供应商的中标商品", wonItemsBySupplier.size());

        // 4. 为每个有中标商品的供应商创建采购单
        Map<Long, String> createdOrderNos = new HashMap<>(); // 记录创建的采购单号
        for (Map.Entry<Long, List<QuoteItemDTO>> entry : wonItemsBySupplier.entrySet()) {
            Long supplierId = entry.getKey();
            List<QuoteItemDTO> wonItems = entry.getValue();
            QuoteDTO quote = quoteBySupplier.get(supplierId); // 直接使用已查询的报价单

            if (quote == null) {
                log.warn("[自动择优下单] 未找到供应商 {} 的报价单，跳过", supplierId);
                continue;
            }

            // 创建单个供应商的采购单
            String orderNo = createPurchaseOrderFromWonItems(inquiry, quote, wonItems);
            createdOrderNos.put(supplierId, orderNo);
        }

        // 5. 更新所有报价明细的状态（中标/未中标）
        updateAllQuoteItemStatus(inquiryId, wonItemsBySupplier);

        // 6. 更新所有报价单的状态（中标/未中标）
        updateAllQuoteStatus(inquiryId, wonItemsBySupplier.keySet());

        // 7. 更新询价单状态为"已完成"
        inquiry.setStatus(StatusEnum.InquiryStatus.COMPLETED.getValue());
        inquiryOrderMapper.updateById(inquiry);
        log.info("[自动择优下单] 询价单 {} 状态已更新为\"已完成\"", inquiry.getInquiryNo());

        // 重新计算所有涉及供应商的统计指标（中标次数、中标率等）
        for (Long supplierId : wonItemsBySupplier.keySet()) {
            supplierManagementService.recalculateSupplierStats(supplierId);
        }
        // 也要更新未中标的供应商的统计
        for (QuoteDTO quote : quotes) {
            if (!wonItemsBySupplier.containsKey(quote.getSupplierId())) {
                supplierManagementService.recalculateSupplierStats(quote.getSupplierId());
            }
        }

        // 发送通知：中标 + 采购单下达 / 未中标
        for (Map.Entry<Long, String> entry : createdOrderNos.entrySet()) {
            sysNotificationService.notifyBidWon(entry.getKey(), inquiry.getInquiryNo());
            sysNotificationService.notifyPoCreated(entry.getKey(), entry.getValue());
        }
        for (QuoteDTO quote : quotes) {
            if (!wonItemsBySupplier.containsKey(quote.getSupplierId())) {
                sysNotificationService.notifyBidLost(quote.getSupplierId(), inquiry.getInquiryNo());
            }
        }

        log.info("[自动择优下单] 完成，询价单ID: {}", inquiryId);
    }

    /**
     * 更新所有报价明细的状态（中标/未中标）
     */
    private void updateAllQuoteItemStatus(Long inquiryId, Map<Long, List<QuoteItemDTO>> wonItemsBySupplier) {
        // 1. 查询该询价单的所有报价明细
        List<QuoteDTO> allQuotes = quoteMapper.selectByInquiryId(inquiryId);
        if (allQuotes == null || allQuotes.isEmpty()) {
            return;
        }

        // 2. 收集中标的明细ID
        Set<Long> wonItemIds = wonItemsBySupplier.values().stream()
                .flatMap(List::stream)
                .map(QuoteItemDTO::getId)
                .collect(Collectors.toSet());

        // 3. 收集所有明细ID，分为中标和未中标两组
        Set<Long> lostItemIds = allQuotes.stream()
                .filter(q -> q.getItems() != null)
                .flatMap(q -> q.getItems().stream())
                .map(QuoteItemDTO::getId)
                .filter(id -> !wonItemIds.contains(id))
                .collect(Collectors.toSet());

        // 批量更新中标明细状态
        if (!wonItemIds.isEmpty()) {
            quoteItemMapper.update(null,
                    new LambdaUpdateWrapper<QuoteItem>()
                            .set(QuoteItem::getStatus, StatusEnum.QuoteStatus.WON.getValue())
                            .in(QuoteItem::getId, wonItemIds));
        }

        // 批量更新未中标明细状态
        if (!lostItemIds.isEmpty()) {
            quoteItemMapper.update(null,
                    new LambdaUpdateWrapper<QuoteItem>()
                            .set(QuoteItem::getStatus, StatusEnum.QuoteStatus.LOST.getValue())
                            .in(QuoteItem::getId, lostItemIds));
        }

        log.info("[更新报价明细状态] 中标: {} 个, 未中标: {} 个", wonItemIds.size(), lostItemIds.size());
    }

    /**
     * 更新所有报价单的状态（中标/未中标/部分中标）
     * 
     * 业务规则：
     * - 所有商品都中标 → 报价单状态 = "3-已中标"
     * - 所有商品都未中标 → 报价单状态 = "4-未中标"
     * - 部分商品中标、部分未中标 → 报价单状态 = "6-部分中标"
     */
    private void updateAllQuoteStatus(Long inquiryId, Set<Long> wonQuoteIds) {
        // 1. 查询该询价单的所有报价单
        List<Quote> allQuotes = quoteMapper.selectList(
                new LambdaQueryWrapper<Quote>()
                        .eq(Quote::getInquiryId, inquiryId));

        if (allQuotes == null || allQuotes.isEmpty()) {
            return;
        }

        // 批量查询所有报价单的明细，避免循环内逐条查询
        List<Long> allQuoteIds = allQuotes.stream().map(Quote::getId).collect(Collectors.toList());
        Map<Long, List<QuoteItem>> itemsByQuoteId = quoteItemMapper.selectList(
                new LambdaQueryWrapper<QuoteItem>()
                        .in(QuoteItem::getQuoteId, allQuoteIds))
                .stream().collect(Collectors.groupingBy(QuoteItem::getQuoteId));

        // 按新状态分组，分批次批量更新，减少UPDATE语句数量
        Map<String, List<Long>> quoteIdsByNewStatus = new HashMap<>();
        quoteIdsByNewStatus.put(StatusEnum.QuoteStatus.WON.getValue(), new ArrayList<>());
        quoteIdsByNewStatus.put(StatusEnum.QuoteStatus.LOST.getValue(), new ArrayList<>());
        quoteIdsByNewStatus.put(StatusEnum.QuoteStatus.PARTIALLY_WON.getValue(), new ArrayList<>());

        for (Quote quote : allQuotes) {
            List<QuoteItem> items = itemsByQuoteId.getOrDefault(quote.getId(), Collections.emptyList());
            if (items.isEmpty()) {
                continue;
            }

            long wonCount = items.stream()
                    .filter(item -> StatusEnum.QuoteStatus.WON.getValue().equals(item.getStatus()))
                    .count();
            long lostCount = items.stream()
                    .filter(item -> StatusEnum.QuoteStatus.LOST.getValue().equals(item.getStatus()))
                    .count();

            String newStatus;
            if (wonCount == items.size()) {
                newStatus = StatusEnum.QuoteStatus.WON.getValue();
            } else if (lostCount == items.size()) {
                newStatus = StatusEnum.QuoteStatus.LOST.getValue();
            } else {
                newStatus = StatusEnum.QuoteStatus.PARTIALLY_WON.getValue();
            }

            quoteIdsByNewStatus.computeIfAbsent(newStatus, k -> new ArrayList<>()).add(quote.getId());
            log.info("[更新报价单状态] quoteId={}, 总明细={}, 中标={}, 未中标={}, 新状态={}",
                    quote.getId(), items.size(), wonCount, lostCount, newStatus);
        }

        // 按状态分组批量更新
        for (Map.Entry<String, List<Long>> entry : quoteIdsByNewStatus.entrySet()) {
            List<Long> ids = entry.getValue();
            if (!ids.isEmpty()) {
                quoteMapper.update(null,
                        new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Quote>()
                                .set(Quote::getStatus, entry.getKey())
                                .in(Quote::getId, ids));
            }
        }
    }

    /**
     * 从中标商品创建采购单
     * 优先使用评标时保存的门店分配信息
     */
    private String createPurchaseOrderFromWonItems(InquiryOrder inquiry, QuoteDTO quote, List<QuoteItemDTO> wonItems) {
        log.info("[创建采购单] 供应商: {}, 中标商品数: {}", quote.getSupplierName(), wonItems.size());

        // 1. 创建采购单主记录
        PurchaseOrder purchaseOrder = new PurchaseOrder();
        purchaseOrder.setOrderNo("PO" + IdUtil.fastSimpleUUID().substring(0, 16).toUpperCase());
        purchaseOrder.setInquiryId(inquiry.getId());
        purchaseOrder.setQuoteId(quote.getId());
        purchaseOrder.setSupplierId(quote.getSupplierId());
        purchaseOrder.setSupplierName(quote.getSupplierName());
        purchaseOrder.setStatus(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue());
        // 当前业务仅支持直配，必须显式写入，否则会走库默认值导致供应商端进入集采集配发货分支
        purchaseOrder.setDeliveryMode(0);
        purchaseOrder.setCrossDock(0);
        purchaseOrderMapper.insert(purchaseOrder);

        // 2. 使用评标时保存的门店分配信息创建采购单明细
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (QuoteItemDTO quoteItem : wonItems) {
            // 优先使用评标时保存的门店分配信息
            List<StoreAllocationInfo> storeAllocations;
            
            if (quoteItem.getStoreAllocations() != null && !quoteItem.getStoreAllocations().isEmpty()) {
                // 使用保存的分配信息
                storeAllocations = parseStoreAllocationsFromJson(quoteItem.getStoreAllocations());
                log.info("[创建采购单] 商品: {}, 使用评标时保存的门店分配", quoteItem.getProductName());
            } else {
                // 如果没有保存的分配信息，则自动按比例分配（兼容旧数据）
                storeAllocations = getStoreAllocationsForQuoteItem(quoteItem);
                log.warn("[创建采购单] 商品: {}, 未找到评标时的门店分配，使用自动分配", quoteItem.getProductName());
            }
            
            if (storeAllocations.isEmpty()) {
                log.warn("[创建采购单] 商品 {} 未找到门店分配信息，跳过", quoteItem.getProductName());
                continue;
            }
            
            // 同一门店可能出现在多条分配记录里，先合并数量，保证一个门店只有一条采购明细
            Map<Long, StoreAllocationInfo> mergedAllocations = new LinkedHashMap<>();
            for (StoreAllocationInfo allocation : storeAllocations) {
                Long storeId = allocation.getStoreId();
                StoreAllocationInfo existing = mergedAllocations.get(storeId);
                if (existing != null) {
                    existing.setQuantity(existing.getQuantity().add(allocation.getQuantity()));
                } else {
                    mergedAllocations.put(storeId, allocation);
                }
            }
            
            // 总部核定过采购价时优先使用，未定价才回退到供应商报价
            BigDecimal effectivePrice = quoteItem.getPurchasePrice() != null
                    && quoteItem.getPurchasePrice().signum() > 0
                    ? quoteItem.getPurchasePrice()
                    : quoteItem.getUnitPrice();
            if (effectivePrice == null || effectivePrice.signum() <= 0) {
                throw new BusinessException("PARAM_INVALID",
                        "商品「" + quoteItem.getProductName() + "」采购价与报价单价均无效，无法生成采购单，请核实报价数据");
            }

            // 为每个合并后的门店创建一条采购单明细
            for (StoreAllocationInfo allocation : mergedAllocations.values()) {
                PurchaseOrderItem orderItem = new PurchaseOrderItem();
                orderItem.setOrderId(purchaseOrder.getId());
                orderItem.setQuoteItemId(quoteItem.getId()); // 填充上游明细ID
                
                // 填充门店信息
                orderItem.setStoreId(allocation.getStoreId());
                orderItem.setStoreName(allocation.getStoreName());
                orderItem.setStoreAddress(allocation.getStoreAddress());
                
                // 填充商品信息
                orderItem.setProductId(quoteItem.getProductId());
                orderItem.setProductName(quoteItem.getProductName());
                orderItem.setProductCode(quoteItem.getProductCode());
                orderItem.setSpecification(quoteItem.getSpecification());
                orderItem.setUnit(quoteItem.getUnit());
                
                // 使用汇总后的门店要货数量
                orderItem.setQuantity(allocation.getQuantity());
                orderItem.setUnitPrice(effectivePrice);
                orderItem.setSubtotal(effectivePrice.multiply(allocation.getQuantity()));
                
                // 初始化配货状态
                orderItem.setPickingStatus(StatusEnum.PickingStatus.UNPICKED.getValue()); // 0-未配货
                orderItem.setPickedQuantity(BigDecimal.ZERO);
                
                purchaseOrderItemMapper.insert(orderItem);
                totalAmount = totalAmount.add(orderItem.getSubtotal());
            }
        }

        // 3. 更新采购单总金额
        purchaseOrder.setTotalAmount(totalAmount);
        purchaseOrderMapper.updateById(purchaseOrder);

        // 4. 创建履约记录
        createFulfillmentRecord(purchaseOrder.getId());

        // 5. 更新报价单状态为“已中标”
        quote.setStatus(StatusEnum.QuoteStatus.WON.getValue());
        quoteMapper.updateById(BeanUtil.copyProperties(quote, Quote.class));
        log.info("[创建采购单] 订单号: {}, 供应商: {}, 总金额: {}",
                purchaseOrder.getOrderNo(), purchaseOrder.getSupplierName(), totalAmount);

        return purchaseOrder.getOrderNo();
    }

    /**
     * 通过报价明细追溯到门店分配信息
     * 追溯链路：QuoteItem → InquiryOrderItem → DemandAggregateItem → Store
     */
    private List<StoreAllocationInfo> getStoreAllocationsForQuoteItem(QuoteItemDTO quoteItem) {
        List<StoreAllocationInfo> allocations = new ArrayList<>();
        
        try {
            // 1. 查询询价单明细
            InquiryOrderItem inquiryItem = inquiryOrderItemMapper.selectById(quoteItem.getInquiryItemId());
            if (inquiryItem == null) {
                log.warn("[追溯门店分配] 询价单明细不存在，inquiryItemId: {}", quoteItem.getInquiryItemId());
                return allocations;
            }
            
            // 2. 解析需求汇总明细ID列表（JSON数组）
            String aggregateItemIdsJson = inquiryItem.getAggregateItemIds();
            if (aggregateItemIdsJson == null || aggregateItemIdsJson.isEmpty()) {
                log.warn("[追溯门店分配] 询价单明细未关联需求汇总，inquiryItemId: {}", inquiryItem.getId());
                return allocations;
            }
            
            // 解析JSON数组: "[1, 2, 3]"
            String cleaned = aggregateItemIdsJson.replaceAll("[\\[\\]]", "");
            String[] idArray = cleaned.split(",");
            
            // 收集所有ID，批量查询
            List<Long> aggregateItemIds = new ArrayList<>();
            for (String idStr : idArray) {
                try {
                    aggregateItemIds.add(Long.parseLong(idStr.trim()));
                } catch (NumberFormatException e) {
                    log.warn("[追溯门店分配] 解析ID失败: {}", idStr);
                }
            }
            if (aggregateItemIds.isEmpty()) {
                return allocations;
            }
            // 一次性批量查询所有 DemandAggregateItem
            List<DemandAggregateItem> allAggregateItems = demandAggregateItemMapper.selectBatchIds(aggregateItemIds);

            BigDecimal totalDemand = allAggregateItems.stream()
                    .map(DemandAggregateItem::getTotalQuantity)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            
            if (totalDemand.compareTo(BigDecimal.ZERO) == 0) {
                log.warn("[追溯门店分配] 商品 {} 总需求为0", quoteItem.getProductName());
                return allocations;
            }

            // 批量查询门店地址，避免循环内逐条查询
            Set<Long> storeIds = allAggregateItems.stream()
                    .map(DemandAggregateItem::getStoreId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Map<Long, String> storeAddressMap = Collections.emptyMap();
            if (!storeIds.isEmpty()) {
                storeAddressMap = storeMapper.selectBatchIds(storeIds).stream()
                        .collect(Collectors.toMap(Store::getId, s -> s.getAddress() != null ? s.getAddress() : ""));
            }
            
            // 4. 没有保存分配信息时，按中标数量比例分配门店需求
            BigDecimal wonQuantity = quoteItem.getQuantity(); // 该供应商中标的数量
            BigDecimal allocationRatio = wonQuantity.divide(totalDemand, 4, BigDecimal.ROUND_HALF_UP);
            
            log.info("[追溯门店分配] 商品: {}, 总需求: {}, 中标数量: {}, 分配比例: {}",
                    quoteItem.getProductName(), totalDemand, wonQuantity, allocationRatio);
            
            // 5. 按比例分配到各门店
            BigDecimal allocatedTotal = BigDecimal.ZERO;
            final Map<Long, String> finalStoreAddressMap = storeAddressMap;
            for (int i = 0; i < allAggregateItems.size(); i++) {
                DemandAggregateItem aggregateItem = allAggregateItems.get(i);
                String storeAddress = finalStoreAddressMap.getOrDefault(aggregateItem.getStoreId(), "");
                
                // 按比例计算该门店的分配数量
                BigDecimal allocatedQuantity;
                if (i == allAggregateItems.size() - 1) {
                    allocatedQuantity = wonQuantity.subtract(allocatedTotal);
                } else {
                    allocatedQuantity = aggregateItem.getTotalQuantity()
                            .multiply(allocationRatio)
                            .setScale(2, BigDecimal.ROUND_HALF_UP);
                    allocatedTotal = allocatedTotal.add(allocatedQuantity);
                }
                
                if (allocatedQuantity.compareTo(BigDecimal.ZERO) > 0) {
                    StoreAllocationInfo allocation = new StoreAllocationInfo();
                    allocation.setStoreId(aggregateItem.getStoreId());
                    allocation.setStoreName(aggregateItem.getStoreName());
                    allocation.setStoreAddress(storeAddress);
                    allocation.setQuantity(allocatedQuantity);
                    allocations.add(allocation);
                    
                    log.debug("[追溯门店分配] 商品: {}, 门店: {}, 原始需求: {}, 分配数量: {}",
                            quoteItem.getProductName(), aggregateItem.getStoreName(), 
                            aggregateItem.getTotalQuantity(), allocatedQuantity);
                }
            }
            
        } catch (Exception e) {
            log.error("[追溯门店分配] 异常，quoteItemId: {}, error: {}", quoteItem.getId(), e.getMessage(), e);
        }
        
        return allocations;
    }
    
    /**
     * 从 JSON 格式解析门店分配信息
     * JSON格式: [{"storeId":1,"storeName":"门店A","quantity":30}]
     */
    private List<StoreAllocationInfo> parseStoreAllocationsFromJson(String allocationsJson) {
        List<StoreAllocationInfo> allocations = new ArrayList<>();
        
        try {
            cn.hutool.json.JSONArray jsonArray = cn.hutool.json.JSONUtil.parseArray(allocationsJson);
            
            // 先解析所有基本信息，收集所有storeId
            for (Object obj : jsonArray) {
                cn.hutool.json.JSONObject jsonObj = (cn.hutool.json.JSONObject) obj;
                StoreAllocationInfo allocation = new StoreAllocationInfo();
                allocation.setStoreId(jsonObj.getLong("storeId"));
                allocation.setStoreName(jsonObj.getStr("storeName"));
                allocation.setQuantity(jsonObj.getBigDecimal("quantity"));
                allocation.setStoreAddress(""); // 先置空，后面批量填充
                allocations.add(allocation);
            }

            // 批量查询门店地址，避免循环内逐条查询
            Set<Long> storeIds = allocations.stream()
                    .map(StoreAllocationInfo::getStoreId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            if (!storeIds.isEmpty()) {
                Map<Long, String> addressMap = storeMapper.selectBatchIds(storeIds).stream()
                        .collect(Collectors.toMap(Store::getId, s -> s.getAddress() != null ? s.getAddress() : ""));
                allocations.forEach(a -> a.setStoreAddress(addressMap.getOrDefault(a.getStoreId(), "")));
            }
            
            log.debug("[解析门店分配] 成功，门店数: {}", allocations.size());
        } catch (Exception e) {
            log.error("[解析门店分配] 异常，json: {}, error: {}", allocationsJson, e.getMessage(), e);
        }
        
        return allocations;
    }
    
    /**
     * 内部类：门店分配信息
     */
    @lombok.Data
    private static class StoreAllocationInfo {
        /**
         * 门店 ID
         */
        private Long storeId;
        /**
         * 门店名称
         */
        private String storeName;
        /**
         * 门店地址
         */
        private String storeAddress;
        /**
         * 分配给该门店的数量
         */
        private BigDecimal quantity;
    }

    // ==================== 预编辑更新 ====================

    /**
     * 采购单预编辑：仅待配货、配货中、配货完成状态可用，更新预计到货时间与备注，
     * 并按新单价重算对应明细的小计
     *
     * @param vo 预编辑参数，含订单 ID、预计到货时间、备注与明细单价
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void preEditUpdate(PurchaseOrderPreEditVO vo) {
        log.info("[采购单预编辑] 开始更新，订单ID: {}", vo.getOrderId());

        // 1. 校验采购单是否存在
        PurchaseOrder order = purchaseOrderMapper.selectById(vo.getOrderId());
        if (order == null) {
            throw new BusinessException("PURCHASE_ORDER_NOT_FOUND", "采购单不存在");
        }

        // 2. 校验状态（只有待配货、配货中、配货完成可以预编辑）
        if (!StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue().equals(order.getStatus()) &&
            !StatusEnum.PurchaseOrderStatus.PICKING.getValue().equals(order.getStatus()) &&
            !StatusEnum.PurchaseOrderStatus.PICKED.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "当前状态不允许预编辑");
        }

        // 3. 更新采购单主表（预计到货日、备注）
        PurchaseOrder updateOrder = new PurchaseOrder();
        updateOrder.setId(vo.getOrderId());
        
        boolean hasUpdate = false;
        if (vo.getExpectedDate() != null && !vo.getExpectedDate().trim().isEmpty()) {
            try {
                // 将 ISO 8601 格式字符串转换为 LocalDateTime
                // 前端发送格式: "2026-06-29T16:00:00.000Z" (UTC时间)
                String dateString = vo.getExpectedDate();
                
                // 移除末尾的 'Z' (UTC标识)，转换为本地时间
                if (dateString.endsWith("Z")) {
                    dateString = dateString.substring(0, dateString.length() - 1);
                }
                
                // 解析为 LocalDateTime
                DateTimeFormatter formatter = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
                LocalDateTime deliveryTime = LocalDateTime.parse(dateString, formatter);
                
                updateOrder.setDeliveryTime(deliveryTime);
                hasUpdate = true;
                log.debug("[采购单预编辑] 日期转换成功: {} -> {}", vo.getExpectedDate(), deliveryTime);
            } catch (Exception e) {
                log.error("[采购单预编辑] 日期格式解析失败: {}", vo.getExpectedDate(), e);
                throw new BusinessException("INVALID_DATE_FORMAT", "日期格式错误，请使用 ISO 8601 格式");
            }
        }
        if (vo.getRemark() != null) {
            updateOrder.setRemark(vo.getRemark());
            hasUpdate = true;
        }
        
        if (hasUpdate) {
            purchaseOrderMapper.updateById(updateOrder);
            log.info("[采购单预编辑] 更新主表成功，订单ID: {}", vo.getOrderId());
        }

        // 4. 更新商品明细单价
        if (vo.getItems() != null && !vo.getItems().isEmpty()) {
            // 批量查询明细，避免循环内逐条查询，并校验明细归属
            List<Long> itemIds = vo.getItems().stream()
                    .map(PurchaseOrderPreEditVO.ItemVO::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            Map<Long, PurchaseOrderItem> existingItemMap = itemIds.isEmpty() ? Collections.emptyMap()
                    : purchaseOrderItemMapper.selectBatchIds(itemIds).stream()
                            .collect(Collectors.toMap(PurchaseOrderItem::getId, item -> item, (a, b) -> a));

            for (PurchaseOrderPreEditVO.ItemVO itemVO : vo.getItems()) {
                if (itemVO.getId() == null) {
                    continue;
                }
                
                PurchaseOrderItem existItem = existingItemMap.get(itemVO.getId());
                if (existItem == null || !vo.getOrderId().equals(existItem.getOrderId())) {
                    log.warn("[采购单预编辑] 明细不存在或不属于当前订单，跳过，明细ID: {}", itemVO.getId());
                    continue;
                }
                
                // 只更新单价，重新计算小计
                if (itemVO.getUnitPrice() != null) {
                    PurchaseOrderItem updateItem = new PurchaseOrderItem();
                    updateItem.setId(itemVO.getId());
                    updateItem.setUnitPrice(itemVO.getUnitPrice());
                    // 重新计算小计 = 单价 × 数量
                    updateItem.setSubtotal(itemVO.getUnitPrice().multiply(existItem.getQuantity()));
                    purchaseOrderItemMapper.updateById(updateItem);
                    
                    log.debug("[采购单预编辑] 更新明细单价，明细ID: {}, 原单价: {}, 新单价: {}, 小计: {}",
                            itemVO.getId(), existItem.getUnitPrice(), itemVO.getUnitPrice(), updateItem.getSubtotal());
                }
            }
            
            log.info("[采购单预编辑] 更新明细成功，订单ID: {}, 更新明细数: {}", vo.getOrderId(), vo.getItems().size());
        }

        log.info("[采购单预编辑] 更新完成，订单ID: {}", vo.getOrderId());
    }

    // ==================== 直接询价下单 ====================

    /**
     * 直接询价模式下按门店要货数量生成采购单
     * <p>
     * 以询价单 ID 加分布式锁，防止重复点击或并发下重复下单
     * </p>
     *
     * @param vo 直接下单参数，含询价单 ID、门店要货数量、配送模式与越库标记
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void createFromDirectInquiry(DirectPurchaseOrderCreateVO vo) {
        log.info("[直接询价下单] 开始，询价单ID: {}, 配送模式: {}, 是否越库: {}, 门店数量明细数: {}",
                vo.getInquiryId(), vo.getDeliveryMode(), vo.getCrossDock(),
                vo.getStoreQuantities() != null ? vo.getStoreQuantities().size() : 0);

        String lockKey = "purchase_order:direct_create:" + vo.getInquiryId();
        if (!distributedLock.tryLock(lockKey, 60)) {
            throw new BusinessException("OPERATION_NOT_ALLOWED", "该询价单正在生成采购单，请稍后重试");
        }
        try {
            // 采购价与建单同一事务，建单失败时价格一并回滚
            applyPriceUpdates(vo.getInquiryId(), vo.getPriceUpdates());
            doCreateFromDirectInquiry(vo);
        } finally {
            distributedLock.unlock(lockKey);
        }
    }

    /**
     * 直接询价下单的实际执行逻辑：校验询价模式、重复下单与门店数量，
     * 按供应商分别建单、回写报价与询价状态、回填询价明细数量并发送通知
     *
     * @param vo 直接下单参数
     */
    private void doCreateFromDirectInquiry(DirectPurchaseOrderCreateVO vo) {
        InquiryOrder inquiry = validateInquiryExists(vo.getInquiryId());
        if (!InquiryModeEnum.DIRECT.getCode().equals(inquiry.getInquiryMode())) {
            throw new BusinessException("PARAM_INVALID", "该询价单不是直接询价模式，请使用择优下单");
        }
        if (vo.getStoreQuantities() == null || vo.getStoreQuantities().isEmpty()) {
            throw new BusinessException("PARAM_MISSING", "请至少填写一个门店的要货数量");
        }
        Long createdCount = purchaseOrderMapper.selectCount(new LambdaQueryWrapper<PurchaseOrder>()
                .eq(PurchaseOrder::getInquiryId, vo.getInquiryId()));
        if (createdCount != null && createdCount > 0) {
            throw new BusinessException("OPERATION_NOT_ALLOWED",
                    "该询价单已生成采购单，请勿重复下单；如需调整请先作废原采购单");
        }

        List<QuoteDTO> quotes = quoteMapper.selectByInquiryId(vo.getInquiryId());
        if (quotes == null || quotes.isEmpty()) {
            throw new BusinessException("RESOURCE_NOT_FOUND", "该询价单还没有供应商报价");
        }

        Map<Long, List<QuoteItemDTO>> wonItemsBySupplier = new HashMap<>();
        Map<Long, QuoteDTO> quoteBySupplier = new HashMap<>();
        for (QuoteDTO quote : quotes) {
            if (quote.getItems() == null || quote.getItems().isEmpty()) {
                continue;
            }
            List<QuoteItemDTO> wonItems = quote.getItems().stream()
                    .filter(item -> StatusEnum.QuoteStatus.WON.getValue().equals(item.getStatus()))
                    .collect(Collectors.toList());
            if (!wonItems.isEmpty()) {
                wonItemsBySupplier.put(quote.getSupplierId(), wonItems);
                quoteBySupplier.put(quote.getSupplierId(), quote);
            }
        }
        if (wonItemsBySupplier.isEmpty()) {
            throw new BusinessException("OPERATION_NOT_ALLOWED", "没有找到中标的商品，请先进行评标");
        }

        Map<Long, List<DirectPurchaseOrderCreateVO.StoreQuantityItem>> storeQtyByQuoteItemId = new HashMap<>();
        for (DirectPurchaseOrderCreateVO.StoreQuantityItem sqi : vo.getStoreQuantities()) {
            storeQtyByQuoteItemId
                    .computeIfAbsent(sqi.getQuoteItemId(), k -> new ArrayList<>())
                    .add(sqi);
        }

        Set<Long> allStoreIds = vo.getStoreQuantities().stream()
                .map(DirectPurchaseOrderCreateVO.StoreQuantityItem::getStoreId)
                .collect(Collectors.toSet());
        Map<Long, Store> storeMap = new HashMap<>();
        if (!allStoreIds.isEmpty()) {
            for (Store s : storeMapper.selectBatchIds(allStoreIds)) {
                storeMap.put(s.getId(), s);
            }
        }

        Map<Long, QuoteItemDTO> wonQuoteItemMap = new HashMap<>();
        for (List<QuoteItemDTO> items : wonItemsBySupplier.values()) {
            for (QuoteItemDTO item : items) {
                wonQuoteItemMap.put(item.getId(), item);
            }
        }
        for (DirectPurchaseOrderCreateVO.StoreQuantityItem sqi : vo.getStoreQuantities()) {
            if (!storeMap.containsKey(sqi.getStoreId())) {
                throw new BusinessException("RESOURCE_NOT_FOUND", "门店不存在：" + sqi.getStoreId());
            }
            QuoteItemDTO wonItem = wonQuoteItemMap.get(sqi.getQuoteItemId());
            if (wonItem == null) {
                throw new BusinessException("RESOURCE_NOT_FOUND", "报价明细不存在或未中标：" + sqi.getQuoteItemId());
            }
            BigDecimal qty = sqi.getQuantity();
            if (qty == null || qty.signum() <= 0) {
                throw new BusinessException("PARAM_INVALID", "要货数量必须大于 0");
            }
            if (wonItem.getMaxSupplyQuantity() != null && wonItem.getMaxSupplyQuantity().signum() > 0
                    && qty.compareTo(wonItem.getMaxSupplyQuantity()) > 0) {
                throw new BusinessException("PARAM_INVALID",
                        "商品「" + wonItem.getProductName() + "」要货数量 " + qty.toPlainString()
                                + " 超过供应商可供量 " + wonItem.getMaxSupplyQuantity().toPlainString());
            }
            if (sqi.getPurchasePrice() != null && sqi.getPurchasePrice().signum() <= 0) {
                throw new BusinessException("PARAM_INVALID",
                        "商品「" + wonItem.getProductName() + "」协商单价必须大于 0");
            }
        }

        Map<Long, String> createdOrderNos = new HashMap<>();
        for (Map.Entry<Long, List<QuoteItemDTO>> entry : wonItemsBySupplier.entrySet()) {
            Long supplierId = entry.getKey();
            List<QuoteItemDTO> wonItems = entry.getValue();
            QuoteDTO quote = quoteBySupplier.get(supplierId);
            if (quote == null) {
                continue;
            }
            boolean hasStoreQty = wonItems.stream().anyMatch(w -> {
                List<DirectPurchaseOrderCreateVO.StoreQuantityItem> q = storeQtyByQuoteItemId.get(w.getId());
                return q != null && !q.isEmpty();
            });
            if (!hasStoreQty) {
                log.warn("[直接询价下单] 供应商 {} 的中标商品没有门店要货数量，跳过建单", supplierId);
                continue;
            }

            String orderNo = createPurchaseOrderFromDirectInquiryItems(
                    inquiry, quote, wonItems, storeQtyByQuoteItemId, storeMap,
                    vo.getDeliveryMode() != null ? vo.getDeliveryMode() : 0,
                    vo.getCrossDock() != null ? vo.getCrossDock() : 0);
            createdOrderNos.put(supplierId, orderNo);
        }
        if (createdOrderNos.isEmpty()) {
            throw new BusinessException("PARAM_INVALID", "没有匹配到可下单的中标明细，未生成采购单");
        }

        updateAllQuoteItemStatus(vo.getInquiryId(), wonItemsBySupplier);
        updateAllQuoteStatus(vo.getInquiryId(), wonItemsBySupplier.keySet());

        inquiry.setStatus(StatusEnum.InquiryStatus.COMPLETED.getValue());
        inquiryOrderMapper.updateById(inquiry);
        log.info("[直接询价下单] 询价单 {} 状态已更新为\"已完成\"", inquiry.getInquiryNo());

        Map<Long, BigDecimal> inquiryItemQtyMap = new HashMap<>();
        for (List<QuoteItemDTO> items : wonItemsBySupplier.values()) {
            for (QuoteItemDTO wonItem : items) {
                Long inquiryItemId = wonItem.getInquiryItemId();
                if (inquiryItemId == null) continue;
                List<DirectPurchaseOrderCreateVO.StoreQuantityItem> storeQties =
                        storeQtyByQuoteItemId.get(wonItem.getId());
                if (storeQties == null || storeQties.isEmpty()) continue;
                BigDecimal itemTotal = storeQties.stream()
                        .map(DirectPurchaseOrderCreateVO.StoreQuantityItem::getQuantity)
                        .filter(q -> q != null && q.compareTo(BigDecimal.ZERO) > 0)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                inquiryItemQtyMap.merge(inquiryItemId, itemTotal, BigDecimal::add);
            }
        }
        if (!inquiryItemQtyMap.isEmpty()) {
            for (Map.Entry<Long, BigDecimal> entry : inquiryItemQtyMap.entrySet()) {
                InquiryOrderItem qtyUpdate = new InquiryOrderItem();
                qtyUpdate.setId(entry.getKey());
                qtyUpdate.setQuantity(entry.getValue());
                inquiryOrderItemMapper.updateById(qtyUpdate);
            }
            log.info("[直接询价下单] 已回写 {} 条询价明细数量", inquiryItemQtyMap.size());
        }

        for (QuoteDTO quote : quotes) {
            if (quote.getSupplierId() != null) {
                supplierManagementService.recalculateSupplierStats(quote.getSupplierId());
            }
        }
        String inquiryNo = inquiry.getInquiryNo();
        for (Map.Entry<Long, String> entry : createdOrderNos.entrySet()) {
            sysNotificationService.notifyBidWon(entry.getKey(), inquiryNo);
            sysNotificationService.notifyPoCreated(entry.getKey(), entry.getValue());
        }
        for (QuoteDTO quote : quotes) {
            if (quote.getSupplierId() != null && !wonItemsBySupplier.containsKey(quote.getSupplierId())) {
                sysNotificationService.notifyBidLost(quote.getSupplierId(), inquiryNo);
            }
        }

        log.info("[直接询价下单] 完成，询价单ID: {}, 生成采购单数: {}", vo.getInquiryId(), createdOrderNos.size());
    }

    /**
     * 按门店要货明细为单个供应商生成采购单，并把协商单价、门店分配回写到报价明细
     *
     * @param inquiry                询价单
     * @param quote                  供应商报价单
     * @param wonItems               该供应商中标的报价明细
     * @param storeQtyByQuoteItemId  报价明细到门店要货数量的映射
     * @param storeMap               门店 ID 到门店信息的映射
     * @param deliveryMode           配送模式
     * @param crossDock              是否越库，0-否 1-是
     * @return 生成的采购单号
     */
    private String createPurchaseOrderFromDirectInquiryItems(
            InquiryOrder inquiry, QuoteDTO quote, List<QuoteItemDTO> wonItems,
            Map<Long, List<DirectPurchaseOrderCreateVO.StoreQuantityItem>> storeQtyByQuoteItemId,
            Map<Long, Store> storeMap, Integer deliveryMode, Integer crossDock) {
        log.info("[创建采购单(直接询价)] 供应商: {}, 中标商品数: {}, 配送模式: {}, 是否越库: {}",
                quote.getSupplierName(), wonItems.size(), deliveryMode, crossDock);

        Set<Long> inquiryItemIds = wonItems.stream()
                .map(QuoteItemDTO::getInquiryItemId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, InquiryOrderItem> inquiryItemMap = Collections.emptyMap();
        if (!inquiryItemIds.isEmpty()) {
            inquiryItemMap = inquiryOrderItemMapper.selectBatchIds(inquiryItemIds).stream()
                    .collect(Collectors.toMap(InquiryOrderItem::getId, i -> i));
        }

        List<PurchaseOrderItem> orderItems = new ArrayList<>();
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (QuoteItemDTO quoteItem : wonItems) {
            List<DirectPurchaseOrderCreateVO.StoreQuantityItem> storeQties =
                    storeQtyByQuoteItemId.get(quoteItem.getId());
            if (storeQties == null || storeQties.isEmpty()) {
                continue;
            }

            InquiryOrderItem inquiryItem = quoteItem.getInquiryItemId() != null
                    ? inquiryItemMap.get(quoteItem.getInquiryItemId()) : null;
            String productName = preferText(quoteItem.getProductName(),
                    inquiryItem != null ? inquiryItem.getProductName() : null);
            String productCode = preferText(quoteItem.getProductCode(),
                    inquiryItem != null ? inquiryItem.getProductCode() : null);
            String specification = preferText(quoteItem.getSpecification(),
                    inquiryItem != null ? inquiryItem.getSpecification() : null);
            String unit = preferText(quoteItem.getUnit(),
                    inquiryItem != null ? inquiryItem.getUnit() : null);

            BigDecimal itemTotalQty = BigDecimal.ZERO;
            BigDecimal itemTotalAmount = BigDecimal.ZERO;

            for (DirectPurchaseOrderCreateVO.StoreQuantityItem sqi : storeQties) {
                Store store = storeMap.get(sqi.getStoreId());
                if (store == null) {
                    continue;
                }
                if (sqi.getQuantity() == null || sqi.getQuantity().compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }

                PurchaseOrderItem orderItem = new PurchaseOrderItem();
                orderItem.setQuoteItemId(quoteItem.getId());
                orderItem.setStoreId(sqi.getStoreId());
                orderItem.setStoreName(store.getStoreName());
                orderItem.setStoreAddress(store.getAddress());
                orderItem.setProductId(quoteItem.getProductId());
                orderItem.setProductName(productName);
                orderItem.setProductCode(productCode);
                orderItem.setSpecification(specification);
                orderItem.setUnit(unit);
                orderItem.setQuantity(sqi.getQuantity());

                if (sqi.getPurchasePrice() != null && sqi.getPurchasePrice().signum() <= 0) {
                    throw new BusinessException("PARAM_INVALID",
                            "商品「" + quoteItem.getProductName() + "」协商单价必须大于 0");
                }
                BigDecimal effectivePrice = sqi.getPurchasePrice() != null
                        ? sqi.getPurchasePrice() : quoteItem.getUnitPrice();
                if (effectivePrice == null || effectivePrice.signum() <= 0) {
                    throw new BusinessException("PARAM_INVALID",
                            "商品「" + quoteItem.getProductName() + "」报价单价异常，无法生成采购单，请核实报价数据");
                }
                orderItem.setUnitPrice(effectivePrice);
                orderItem.setSubtotal(effectivePrice.multiply(sqi.getQuantity())
                        .setScale(2, java.math.RoundingMode.HALF_UP));
                orderItem.setPickingStatus(StatusEnum.PickingStatus.UNPICKED.getValue());
                orderItem.setPickedQuantity(BigDecimal.ZERO);

                orderItems.add(orderItem);
                totalAmount = totalAmount.add(orderItem.getSubtotal());
                itemTotalQty = itemTotalQty.add(sqi.getQuantity());
                itemTotalAmount = itemTotalAmount.add(orderItem.getSubtotal());
            }

            if (itemTotalQty.compareTo(BigDecimal.ZERO) > 0) {
                List<Map<String, Object>> storeAllocations = storeQties.stream()
                        .filter(sqi -> sqi.getQuantity() != null && sqi.getQuantity().compareTo(BigDecimal.ZERO) > 0)
                        .map(sqi -> {
                            Map<String, Object> map = new HashMap<>();
                            map.put("storeId", sqi.getStoreId());
                            Store s = storeMap.get(sqi.getStoreId());
                            map.put("storeName", s != null ? s.getStoreName() : null);
                            map.put("quantity", sqi.getQuantity());
                            return map;
                        })
                        .collect(Collectors.toList());

                QuoteItem updateItem = new QuoteItem();
                updateItem.setId(quoteItem.getId());
                updateItem.setPurchaseQuantity(itemTotalQty);
                updateItem.setStoreAllocations(JSONUtil.toJsonStr(storeAllocations));
                updateItem.setSubtotal(itemTotalAmount);
                if (quoteItemMapper.updateById(updateItem) == 0) {
                    throw new BusinessException("RESOURCE_NOT_FOUND", "报价明细不存在或已被删除");
                }
            }
        }

        if (orderItems.isEmpty()) {
            throw new BusinessException("PARAM_INVALID",
                    "供应商[" + quote.getSupplierName() + "]没有有效的门店要货数量，无法生成采购单");
        }

        PurchaseOrder purchaseOrder = new PurchaseOrder();
        purchaseOrder.setOrderNo("PO" + IdUtil.fastSimpleUUID().substring(0, 16).toUpperCase());
        purchaseOrder.setInquiryId(inquiry.getId());
        purchaseOrder.setQuoteId(quote.getId());
        purchaseOrder.setSupplierId(quote.getSupplierId());
        purchaseOrder.setSupplierName(quote.getSupplierName());
        purchaseOrder.setStatus(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue());
        purchaseOrder.setDeliveryMode(deliveryMode);
        purchaseOrder.setCrossDock(crossDock != null ? crossDock : 0);
        purchaseOrder.setTotalAmount(totalAmount);
        purchaseOrderMapper.insert(purchaseOrder);

        for (PurchaseOrderItem orderItem : orderItems) {
            orderItem.setOrderId(purchaseOrder.getId());
            purchaseOrderItemMapper.insert(orderItem);
        }

        createFulfillmentRecord(purchaseOrder.getId());

        quote.setStatus(StatusEnum.QuoteStatus.WON.getValue());
        quoteMapper.updateById(BeanUtil.copyProperties(quote, Quote.class));

        log.info("[创建采购单(直接询价)] 订单号: {}, 供应商: {}, 明细数: {}, 总金额: {}",
                purchaseOrder.getOrderNo(), purchaseOrder.getSupplierName(), orderItems.size(), totalAmount);
        return purchaseOrder.getOrderNo();
    }

    /**
     * 取第一个非空文本，两者都为空时返回空字符串
     *
     * @param primary  首选文本
     * @param fallback 备用文本
     * @return 非空文本或空字符串
     */
    private static String preferText(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        if (fallback != null && !fallback.isBlank()) {
            return fallback;
        }
        return "";
    }
}
