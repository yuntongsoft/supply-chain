package com.supplychain.module.purchase.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.ai.AiAdoptionSupport;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.purchase.dto.ManualPurchaseCandidateDTO;
import com.supplychain.module.purchase.dto.ManualPurchaseRequestDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderAdminDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderFulfillmentDTO;
import com.supplychain.module.purchase.dto.PurchaseOrderStatisticsDTO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderFulfillment;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderFulfillmentMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.service.PurchaseOrderService;
import com.supplychain.module.purchase.support.DirectPurchaseOrderCreator;
import com.supplychain.module.purchase.support.ManualPurchaseSupport;
import com.supplychain.module.purchase.support.PurchaseOrderConverter;
import com.supplychain.module.purchase.support.PurchaseOrderCreationSupport;
import com.supplychain.module.purchase.support.PurchaseOrderFromWonQuotesCreator;
import com.supplychain.module.purchase.vo.DirectPurchaseOrderCreateVO;
import com.supplychain.module.purchase.vo.ManualPurchaseOrderVO;
import com.supplychain.module.purchase.vo.PurchaseOrderAuditVO;
import com.supplychain.module.purchase.vo.PurchaseOrderCreateVO;
import com.supplychain.module.purchase.vo.PurchaseOrderPreEditVO;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
     * 门店 Mapper，用于回填门店名称
     */
    private final StoreMapper storeMapper;
    /**
     * 采购单管理端 DTO 转换
     */
    private final PurchaseOrderConverter purchaseOrderConverter;
    /**
     * 采购单创建公共支撑
     */
    private final PurchaseOrderCreationSupport creationSupport;
    /**
     * 按中标报价自动生成采购单
     */
    private final PurchaseOrderFromWonQuotesCreator wonQuotesCreator;
    /**
     * 直接询价模式生成采购单
     */
    private final DirectPurchaseOrderCreator directPurchaseOrderCreator;
    /**
     * 总部直接采购的建单、审核与作废
     */
    private final ManualPurchaseSupport manualPurchaseSupport;
    /** AI 草稿的采纳回写 */
    private final AiAdoptionSupport aiAdoptionSupport;

    // 分页查询

    /**
     * 采购单分页查询，支持单状态、多状态、单号关键字、时间区间与供应商过滤，
     * 并批量加载明细后转换为管理端 DTO
     *
     * @param param           分页参数
     * @param status          单个状态值，可为空
     * @param statuses        逗号分隔的多个状态值，可为空
     * @param keyword         采购单号关键字，可为空
     * @param createTimeStart 创建时间起（yyyy-MM-dd），可为空
     * @param createTimeEnd   创建时间止（yyyy-MM-dd），可为空
     * @param supplierId      供应商 ID，可为空；结算登记按供应商筛单时用
     * @return 采购单分页结果
     */
    @Override
    public PageResult<PurchaseOrderAdminDTO> page(PageParam param, String status, String statuses, String keyword, String createTimeStart, String createTimeEnd, Long supplierId) {
        log.info("[采购单分页查询] 开始查询，参数: pageNum={}, pageSize={}, status={}, statuses={}, keyword={}, supplierId={}",
                param.getPageNum(), param.getPageSize(), status, statuses, keyword, supplierId);

        Page<PurchaseOrder> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<PurchaseOrder> wrapper = purchaseOrderConverter.buildPurchaseOrderWrapper(status, statuses, keyword, createTimeStart, createTimeEnd, supplierId);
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
                    .map(order -> purchaseOrderConverter.convertToAdminDTO(order, itemsByOrderId.getOrDefault(order.getId(), Collections.emptyList())))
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

        PurchaseOrderAdminDTO dto = purchaseOrderConverter.convertToAdminDTO(order, items);
        log.info("[采购单详情查询] 查询完成，订单号: {}", order.getOrderNo());
        return dto;
    }

    // 履约进度

    /**
     * 查询采购单履约进度，按阶段升序返回并批量回填门店名称
     *
     * @param id 采购单 ID
     * @return 履约记录列表，无记录时返回空列表
     */
    @Override
    public List<PurchaseOrderFulfillmentDTO> getFulfillmentProgress(Long id) {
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

        Map<Long, String> finalStoreNameMap = storeNameMap;
        for (PurchaseOrderFulfillmentDTO fulfillment : fulfillments) {
            if (fulfillment.getStoreId() != null) {
                fulfillment.setStoreName(finalStoreNameMap.get(fulfillment.getStoreId()));
            }
        }

        return fulfillments;
    }

    // 履约看板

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
                .map(order -> purchaseOrderConverter.convertToAdminDTO(order, itemsByOrderId.getOrDefault(order.getId(), Collections.emptyList())))
                .collect(Collectors.toList());

        log.info("[履约看板查询] 查询完成，订单数: {}", dtoList.size());
        return dtoList;
    }

    // 采购单统计

    /**
     * 采购单统计：用一条聚合 SQL 统计各状态数量，再归并为待配货、配货、已发货、
     * 待收货、已完成、异常六类履约指标，待审核单独一档不计入履约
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
        // 待审核单独一档：六类履约指标都是生效后的单据，混进去会让「待配货」虚高
        long pendingAudit = countByStatus.getOrDefault(StatusEnum.PurchaseOrderStatus.PENDING_AUDIT.getValue(), 0L);

        PurchaseOrderStatisticsDTO statistics = PurchaseOrderStatisticsDTO.builder()
                .pendingPicking(pendingPicking)
                .picking(picking)
                .shipped(shipped)
                .pendingReceive(pendingReceive)
                .completed(completed)
                .abnormal(abnormal)
                .pendingAudit(pendingAudit)
                .build();

        log.info("[采购单统计查询] 查询完成");
        return statistics;
    }

    // 多供应商采购下单

    /**
     * 自动择优下单入口：以询价单 ID 加分布式锁，防止重复点击或并发下重复建单
     */
    @Override
    public void autoCreateFromWonQuotes(PurchaseOrderCreateVO vo) {
        wonQuotesCreator.createFromWonQuotes(vo);
    }

    // 预编辑更新

    /**
     * 采购单预编辑：仅待配货、配货中、配货完成状态可用，更新预计到货时间与备注，
     * 并按新单价重算对应明细的小计
     *
     * @param vo 预编辑参数，含订单 ID、预计到货时间、备注与明细单价
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void preEditUpdate(PurchaseOrderPreEditVO vo) {
        doPreEditUpdate(vo);
        // 预编辑保存就是人在这版草稿上确认过，回写采纳；不带 aiTaskId 时这一步不动任何行
        aiAdoptionSupport.adopt(AiTaskType.PURCHASE_ORDER_DRAFT, AiBizType.PURCHASE_ORDER, vo.getOrderId(),
                vo.getAiTaskId(), LoginUserUtil.getOperatorId());
    }

    private void doPreEditUpdate(PurchaseOrderPreEditVO vo) {
        log.info("[采购单预编辑] 开始更新，订单ID: {}", vo.getOrderId());

        PurchaseOrder order = purchaseOrderMapper.selectById(vo.getOrderId());
        if (order == null) {
            throw new BusinessException("PURCHASE_ORDER_NOT_FOUND", "采购单不存在");
        }

        //校验状态（只有待配货、配货中、配货完成可以预编辑）
        if (!StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue().equals(order.getStatus()) &&
            !StatusEnum.PurchaseOrderStatus.PICKING.getValue().equals(order.getStatus()) &&
            !StatusEnum.PurchaseOrderStatus.PICKED.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "当前状态不允许预编辑");
        }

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

        boolean priceChanged = false;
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
                    if (itemVO.getUnitPrice().compareTo(BigDecimal.ZERO) < 0) {
                        throw new BusinessException("PARAM_INVALID", "采购单价不能为负数");
                    }
                    PurchaseOrderItem updateItem = new PurchaseOrderItem();
                    updateItem.setId(itemVO.getId());
                    updateItem.setUnitPrice(DecimalScale.price(itemVO.getUnitPrice()));
                    // 重新计算小计 = 落库口径的单价 × 数量
                    updateItem.setSubtotal(DecimalScale.subtotal(itemVO.getUnitPrice(), existItem.getQuantity()));
                    purchaseOrderItemMapper.updateById(updateItem);
                    priceChanged = true;
                    
                    log.debug("[采购单预编辑] 更新明细单价，明细ID: {}, 原单价: {}, 新单价: {}, 小计: {}",
                            itemVO.getId(), existItem.getUnitPrice(), itemVO.getUnitPrice(), updateItem.getSubtotal());
                }
            }
            
            log.info("[采购单预编辑] 更新明细成功，订单ID: {}, 更新明细数: {}", vo.getOrderId(), vo.getItems().size());
        }

        //单价变动后重算订单总额，保证主表金额与明细小计一致
        if (priceChanged) {
            List<PurchaseOrderItem> orderItems = purchaseOrderItemMapper.selectList(
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .eq(PurchaseOrderItem::getOrderId, vo.getOrderId()));
            BigDecimal totalAmount = orderItems.stream()
                    .map(item -> item.getSubtotal() != null ? item.getSubtotal() : BigDecimal.ZERO)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            PurchaseOrder totalUpdate = new PurchaseOrder();
            totalUpdate.setId(vo.getOrderId());
            totalUpdate.setTotalAmount(totalAmount);
            purchaseOrderMapper.updateById(totalUpdate);
            // 承诺分录跟着新小计重述，否则台账页仍按改价前的金额算下单承诺
            creationSupport.syncOrderCommitment(vo.getOrderId(), "采购单预编辑改价，按新单价重述下单承诺");
            log.info("[采购单预编辑] 重算订单总额，订单ID: {}, 总额: {}", vo.getOrderId(), totalAmount);
        }

        log.info("[采购单预编辑] 更新完成，订单ID: {}", vo.getOrderId());
    }

    // 直接询价下单

    /**
     * 直接询价模式下按门店要货数量生成采购单
     * <p>
     * 以询价单 ID 加分布式锁，防止重复点击或并发下重复下单
     * </p>
     *
     * @param vo 直接下单参数，含询价单 ID、门店要货数量、配送模式与越库标记
     */
    @Override
    public void createFromDirectInquiry(DirectPurchaseOrderCreateVO vo) {
        directPurchaseOrderCreator.createFromDirectInquiry(vo);
    }

    // 总部直接采购

    /**
     * 可直接采购的要货单下拉
     */
    @Override
    public List<ManualPurchaseRequestDTO> manualRequests() {
        return manualPurchaseSupport.requestOptions();
    }

    /**
     * 直接采购候选行，范围不足以界定时返回空列表
     */
    @Override
    public List<ManualPurchaseCandidateDTO> manualCandidates(List<Long> requestIds, Long supplierId, Long orderId) {
        return manualPurchaseSupport.candidates(requestIds, supplierId, orderId);
    }

    @Override
    public List<ManualPurchaseCandidateDTO> manualOrderRows(Long id) {
        return manualPurchaseSupport.orderRows(id);
    }

    /**
     * 直接采购建单：锁与事务的编排在建单支撑内完成
     */
    @Override
    public Long manualCreate(ManualPurchaseOrderVO vo) {
        return manualPurchaseSupport.create(vo);
    }

    @Override
    public void manualUpdate(Long id, ManualPurchaseOrderVO vo) {
        manualPurchaseSupport.update(id, vo);
    }

    @Override
    public void manualAudit(Long id, PurchaseOrderAuditVO vo) {
        manualPurchaseSupport.audit(id, vo);
    }

    @Override
    public void manualVoid(Long id) {
        manualPurchaseSupport.voidOrder(id);
    }
}
