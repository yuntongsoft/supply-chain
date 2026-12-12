package com.supplychain.module.supplier.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.purchase.dto.PurchaseOrderDetailDTO;
import com.supplychain.module.supplier.dto.SupplierFulfillmentDTO;
import com.supplychain.module.supplier.dto.SupplierLedgerDTO;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderFulfillment;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.purchase.mapper.PurchaseOrderFulfillmentMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.support.PurchaseOrderCompletionSupport;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.supplier.mapper.SupplierAccountMapper;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.supplier.service.SupplierFulfillmentService;
import com.supplychain.module.supplier.vo.SupplierPickingVO;
import com.supplychain.module.supplier.vo.SupplierShippingVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 供应商履约 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-26
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierFulfillmentServiceImpl implements SupplierFulfillmentService {

    /** 列表时间展示格式，兼容前端 replace('T',' ').substring(0,16) */
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 采购单 Mapper，按供应商查询履约单并更新采购单状态 */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /** 采购单明细 Mapper，用于按门店聚合商品并回写配货状态 */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    /** 履约记录 Mapper，登记配货与发货节点 */
    private final PurchaseOrderFulfillmentMapper fulfillmentMapper;
    /** 供应商账号 Mapper，用于获取当前登录账号 */
    private final SupplierAccountMapper supplierAccountMapper;
    /** 报价单 Mapper，用于取报价中的配送方式 */
    private final QuoteMapper quoteMapper;
    /** 系统通知服务，发货后通知对应门店 */
    private final SysNotificationService sysNotificationService;
    /** 采购单完结事件，供应商业绩按完结时刻归月而不是按最后一次改动 */
    private final PurchaseOrderCompletionSupport purchaseOrderCompletionSupport;

    /**
     * 分页查询当前供应商的履约单列表，按创建时间倒序，并批量带出明细生成门店与商品摘要
     *
     * @param param 分页参数
     * @param status 采购单状态过滤，为空时不过滤
     * @return 履约单分页结果
     */
    @Override
    public PageResult<SupplierFulfillmentDTO> getOrderList(PageParam param, String status) {
        Long supplierId = getCurrentSupplierId();

        Page<PurchaseOrder> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<PurchaseOrder> wrapper = new LambdaQueryWrapper<PurchaseOrder>()
                // MyBatis-Plus 自动添加 WHERE deleted = 0，无需手动指定
                .eq(PurchaseOrder::getSupplierId, supplierId)
                // 待审核的单子总部还没批，供应商此时既不该看到也不该配货
                .notIn(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.INACTIVE_VALUES)
                .orderByDesc(PurchaseOrder::getCreateTime);
        // 「待配货」Tab 需要同时匹配待配送(0)与待配货(1)，按逗号拆分后多状态查询
        if (status != null && !status.isBlank()) {
            List<String> statusList = Arrays.stream(status.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
            if (!statusList.isEmpty()) {
                wrapper.in(PurchaseOrder::getStatus, statusList);
            }
        }
        
        Page<PurchaseOrder> result = purchaseOrderMapper.selectPage(page, wrapper);

        // 批量查询本页所有订单的明细，避免convertToFulfillmentDTO中的N+1
        List<Long> orderIds = result.getRecords().stream().map(PurchaseOrder::getId).collect(Collectors.toList());
        Map<Long, List<PurchaseOrderItem>> itemsByOrderId = new HashMap<>();
        if (!orderIds.isEmpty()) {
            purchaseOrderItemMapper.selectList(
                    new LambdaQueryWrapper<PurchaseOrderItem>()
                            .in(PurchaseOrderItem::getOrderId, orderIds))
                    .forEach(item -> itemsByOrderId
                            .computeIfAbsent(item.getOrderId(), k -> new ArrayList<>())
                            .add(item));
        }

        // 转换为 DTO（使用预加载的明细缓存）
        List<SupplierFulfillmentDTO> dtoList = result.getRecords().stream()
                .map(order -> convertToFulfillmentDTOWithCache(order, itemsByOrderId.getOrDefault(order.getId(), new ArrayList<>())))
                .collect(Collectors.toList());

        return PageResult.of(dtoList, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 查询采购单详情，按门店分组明细并附带报价中的配送方式
     *
     * @param id 采购单 ID
     * @return 采购单详情，含各门店商品与配送状态
     */
    @Override
    public PurchaseOrderDetailDTO getOrderDetail(Long id) {
        PurchaseOrder order = getOwnedOrder(id);

        String quoteDeliveryMode = null;
        if (order.getQuoteId() != null) {
            Quote quote = quoteMapper.selectById(order.getQuoteId());
            if (quote != null) {
                quoteDeliveryMode = quote.getDeliveryMode();
            }
        }

        // 加载明细
        List<PurchaseOrderItem> items = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, id));

        // 按门店分组
        Map<Long, List<PurchaseOrderItem>> itemsByStore = items.stream()
                .collect(Collectors.groupingBy(item -> item.getStoreId() != null ? item.getStoreId() : 0L));

        // 已发货的门店履约记录，用于回填门店发货状态与物流信息
        Map<Long, PurchaseOrderFulfillment> shippedByStore = fulfillmentMapper.selectList(
                        new LambdaQueryWrapper<PurchaseOrderFulfillment>()
                                .eq(PurchaseOrderFulfillment::getOrderId, id)
                                .eq(PurchaseOrderFulfillment::getStage, StatusEnum.StageStatus.SHIPPED.getValue())
                                .isNotNull(PurchaseOrderFulfillment::getStoreId))
                .stream()
                .collect(Collectors.toMap(PurchaseOrderFulfillment::getStoreId, f -> f, (a, b) -> a));

        List<PurchaseOrderDetailDTO.StoreShipmentDTO> storeShipments = new ArrayList<>();
        for (Map.Entry<Long, List<PurchaseOrderItem>> entry : itemsByStore.entrySet()) {
            Long storeId = entry.getKey();
            List<PurchaseOrderItem> storeItems = entry.getValue();
            
            // 获取门店信息（从第一条记录获取）
            PurchaseOrderItem firstItem = storeItems.get(0);
            String storeName = firstItem.getStoreName() != null ? firstItem.getStoreName() : "未知门店";
            String storeAddress = firstItem.getStoreAddress() != null ? firstItem.getStoreAddress() : "";

            // 构建商品列表
            List<PurchaseOrderDetailDTO.StoreProductDTO> products = storeItems.stream()
                    .map(item -> {
                        PurchaseOrderDetailDTO.StoreProductDTO product = PurchaseOrderDetailDTO.StoreProductDTO.builder()
                                .itemId(item.getId())
                                .productId(item.getProductId())
                                .productName(item.getProductName())
                                .specification(item.getSpecification())
                                .unit(item.getUnit())
                                .quantity(item.getQuantity())
                                .price(item.getUnitPrice())
                                .subtotal(item.getQuantity() != null && item.getUnitPrice() != null ? 
                                        item.getQuantity().multiply(item.getUnitPrice()) : BigDecimal.ZERO)
                                .pickingStatus(item.getPickingStatus() != null ? item.getPickingStatus() : StatusEnum.PickingStatus.UNPICKED.getValue())
                                .pickedQuantity(item.getPickedQuantity())
                                .actualShippedQuantity(item.getActualShippedQuantity())
                                .build();
                        return product;
                    })
                    .collect(Collectors.toCollection(ArrayList::new));

            PurchaseOrderFulfillment shipped = shippedByStore.get(storeId);
            PurchaseOrderDetailDTO.StoreShipmentDTO storeShipment = PurchaseOrderDetailDTO.StoreShipmentDTO.builder()
                    .storeId(storeId)
                    .storeName(storeName)
                    .storeAddress(storeAddress)
                    .products(products)
                    .shipStatus(shipped != null ? 1 : 0)
                    .trackingNo(shipped != null ? shipped.getTrackingNo() : null)
                    .logisticsCompany(shipped != null ? shipped.getCourierCompany() : null)
                    .deliveryType(shipped != null ? shipped.getDeliveryType() : null)
                    .build();

            storeShipments.add(storeShipment);
        }

        return PurchaseOrderDetailDTO.builder()
                .id(order.getId())
                .orderNo(order.getOrderNo())
                .status(order.getStatus())
                .totalAmount(order.getTotalAmount())
                .createTime(order.getCreateTime() != null ? order.getCreateTime().toString() : "")
                .storeShipments(storeShipments)
                .quoteDeliveryMode(quoteDeliveryMode)
                .deliveryMode(order.getDeliveryMode() != null ? String.valueOf(order.getDeliveryMode()) : null)
                .build();
    }

    /**
     * 配货完成登记：仅待配送、待配货状态可操作，写入配货阶段履约记录并把采购单置为已配货
     *
     * @param id 采购单 ID
     * @param vo 配货登记参数，含备注
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void picking(Long id, SupplierPickingVO vo) {
        Long supplierId = getCurrentSupplierId();
        SupplierAccount account = (SupplierAccount) StpUtil.getTokenSession().get("account");

        PurchaseOrder order = getOwnedOrderForUpdate(id);
        // 允许待配送(0)和待配货(1)状态进行配货
        String currentStatus = order.getStatus();
        if (!StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue().equals(currentStatus) &&
            !StatusEnum.PurchaseOrderStatus.PICKING.getValue().equals(currentStatus)) {
            throw new BusinessException("INVALID_STATUS", "采购单当前状态不允许配货登记，当前状态：" + currentStatus);
        }

        PurchaseOrderFulfillment fulfillment = new PurchaseOrderFulfillment();
        fulfillment.setOrderId(id);
        fulfillment.setStage(StatusEnum.StageStatus.PICKED.getValue());
        fulfillment.setStockoutRemark(vo.getRemark() != null ? vo.getRemark() : "");
        fulfillment.setOperatorId(StpUtil.getLoginIdAsLong());
        fulfillment.setOperatorName(account.getContactName());
        fulfillmentMapper.insert(fulfillment);

        // 回写每条明细的实际发货数量与配货状态
        List<PurchaseOrderItem> orderItems = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, id));
        if (vo.getItems() == null || vo.getItems().isEmpty()) {
            throw new BusinessException("PICKING_ITEMS_REQUIRED", "请提交全部商品的配货数量");
        }
        Map<Long, PurchaseOrderItem> itemMap = orderItems.stream()
                .collect(Collectors.toMap(PurchaseOrderItem::getId, item -> item, (a, b) -> a));
        Set<Long> submittedItemIds = vo.getItems().stream()
                .map(SupplierPickingVO.PickingItemVO::getPurchaseOrderItemId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (submittedItemIds.size() != vo.getItems().size()
                || submittedItemIds.size() != itemMap.size()
                || !itemMap.keySet().containsAll(submittedItemIds)) {
            throw new BusinessException("PICKING_ITEMS_INCOMPLETE", "请提交全部商品的配货数量");
        }
        for (SupplierPickingVO.PickingItemVO itemVO : vo.getItems()) {
            PurchaseOrderItem orderItem = itemMap.get(itemVO.getPurchaseOrderItemId());
            if (orderItem == null) {
                throw new BusinessException("PICKING_ITEM_INVALID", "配货明细不属于当前采购单：" + itemVO.getPurchaseOrderItemId());
            }
            BigDecimal shippedQty = itemVO.getActualShippedQuantity() != null
                    ? itemVO.getActualShippedQuantity() : orderItem.getQuantity();
            if (shippedQty == null || shippedQty.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException("PICKING_QUANTITY_INVALID",
                        "实际发货数量必须大于 0：" + orderItem.getProductName());
            }
            // 超发会被门店收货环节拦截并误判为短缺，配货侧直接限制在采购数量内
            if (orderItem.getQuantity() != null && shippedQty.compareTo(orderItem.getQuantity()) > 0) {
                throw new BusinessException("PICKING_QUANTITY_EXCEEDS_ORDERED",
                        String.format("商品[%s]实际发货数量(%s)不能超过采购数量(%s)",
                                orderItem.getProductName(), shippedQty.toPlainString(),
                                orderItem.getQuantity().toPlainString()));
            }
            PurchaseOrderItem itemUpdate = new PurchaseOrderItem();
            itemUpdate.setId(orderItem.getId());
            // 配货状态列与收货字典共用（0-待收货），避免与“已配货”枚举值冲突
            itemUpdate.setPickingStatus(StatusEnum.ReceivingStatus.PENDING_RECEIVE.getValue());
            itemUpdate.setPickedQuantity(shippedQty);
            itemUpdate.setActualShippedQuantity(shippedQty);
            purchaseOrderItemMapper.updateById(itemUpdate);
        }

        PurchaseOrder orderUpdate = new PurchaseOrder();
        orderUpdate.setId(id);
        orderUpdate.setStatus(StatusEnum.PurchaseOrderStatus.PICKED.getValue());
        purchaseOrderMapper.updateById(orderUpdate);

        log.info("供应商配货完成, orderId: {}, supplierId: {}", id, supplierId);
    }

    /**
     * 发货登记：仅已配货状态可操作，按门店逐条写入发货履约记录、
     * 将明细置为待收货、采购单置为已发货，并通知各门店
     *
     * @param id 采购单 ID
     * @param vo 发货参数，含各门店的物流单号、物流公司与配送方式
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void ship(Long id, SupplierShippingVO vo) {
        Long supplierId = getCurrentSupplierId();
        SupplierAccount account = (SupplierAccount) StpUtil.getTokenSession().get("account");

        PurchaseOrder order = getOwnedOrderForUpdate(id);
        // 只允许配货完成(2)状态进行发货
        String currentStatus = order.getStatus();
        if (!StatusEnum.PurchaseOrderStatus.PICKED.getValue().equals(currentStatus)) {
            throw new BusinessException("INVALID_STATUS", "采购单当前状态不允许发货登记，当前状态：" + currentStatus);
        }

        List<SupplierShippingVO.ShipDetail> shipDetails = vo.getShipDetails();
        if (shipDetails == null || shipDetails.isEmpty()) {
            throw new BusinessException("SHIP_DETAILS_REQUIRED", "请至少为一家门店登记发货信息");
        }

        // 一次发货必须覆盖订单下所有门店，否则未发货门店将无法再次登记
        List<PurchaseOrderItem> orderItems = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, id));
        if (orderItems.stream().anyMatch(item -> item.getStoreId() == null)) {
            throw new BusinessException("ORDER_ITEM_STORE_MISSING", "采购单明细缺少门店信息，无法发货");
        }
        Map<Long, List<PurchaseOrderItem>> itemsByStoreId = orderItems.stream()
                .collect(Collectors.groupingBy(PurchaseOrderItem::getStoreId));
        Set<Long> detailStoreIds = shipDetails.stream()
                .map(SupplierShippingVO.ShipDetail::getStoreId)
                .collect(Collectors.toSet());
        if (detailStoreIds.size() != shipDetails.size()) {
            throw new BusinessException("SHIP_STORE_DUPLICATED", "同一门店不能重复登记发货信息");
        }
        if (!itemsByStoreId.keySet().equals(detailStoreIds)) {
            throw new BusinessException("SHIP_STORES_INCOMPLETE", "请为采购单下的全部门店登记发货信息");
        }

        // 为每家门店创建发货记录
        for (SupplierShippingVO.ShipDetail detail : shipDetails) {
            PurchaseOrderFulfillment fulfillment = new PurchaseOrderFulfillment();
            fulfillment.setOrderId(id);
            fulfillment.setStage(StatusEnum.StageStatus.SHIPPED.getValue());
            fulfillment.setStoreId(detail.getStoreId());
            fulfillment.setTrackingNo(detail.getTrackingNo());
            fulfillment.setCourierCompany(detail.getLogisticsCompany());
            fulfillment.setDeliveryType(detail.getDeliveryType()); // 直接使用字符串类型
            fulfillment.setDeliveryTime(LocalDateTime.now());
            fulfillment.setDeliveryProof(detail.getRemark() != null ? detail.getRemark() : "");
            fulfillment.setPackingVideo("");
            fulfillment.setOperatorId(StpUtil.getLoginIdAsLong());
            fulfillment.setOperatorName(account.getContactName());
            fulfillmentMapper.insert(fulfillment);

            log.info("供应商发货登记, orderId: {}, storeId: {}, trackingNo: {}", 
                    id, detail.getStoreId(), detail.getTrackingNo());
            
            // 使用预加载明细，批量更新该门店采购单明细的配货状态
            List<PurchaseOrderItem> storeItems = itemsByStoreId.getOrDefault(detail.getStoreId(), new ArrayList<>());
            if (!storeItems.isEmpty()) {
                List<Long> itemIds = storeItems.stream().map(PurchaseOrderItem::getId).collect(Collectors.toList());
                PurchaseOrderItem updateItem = new PurchaseOrderItem();
                updateItem.setPickingStatus(StatusEnum.ReceivingStatus.PENDING_RECEIVE.getValue());
                purchaseOrderItemMapper.update(updateItem,
                        new LambdaQueryWrapper<PurchaseOrderItem>()
                                .in(PurchaseOrderItem::getId, itemIds));
            }
        }

        PurchaseOrder orderUpdate = new PurchaseOrder();
        orderUpdate.setId(id);
        orderUpdate.setStatus(StatusEnum.PurchaseOrderStatus.SHIPPED.getValue());
        purchaseOrderMapper.updateById(orderUpdate);

        // 通知各门店供应商已发货
        for (SupplierShippingVO.ShipDetail detail : shipDetails) {
            sysNotificationService.notifyShipped(detail.getStoreId(), order.getOrderNo(), order.getSupplierName());
        }

        log.info("采购单发货完成, orderId: {}, totalStores: {}", id, shipDetails.size());
    }

    /**
     * 汇总当前供应商的台账：订单总数、已完结与未完结数量、累计销售额（元）
     *
     * @return 台账汇总数据
     */
    @Override
    public SupplierLedgerDTO getLedger() {
        Long supplierId = getCurrentSupplierId();

        // 中标采购单
        List<PurchaseOrder> orders = purchaseOrderMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrder>()
                        // MyBatis-Plus 自动添加 WHERE deleted = 0，无需手动指定
                        .eq(PurchaseOrder::getSupplierId, supplierId)
                        // 未生效与已终止的单子不计入订单总数、未完成数与累计销售额
                        .notIn(PurchaseOrder::getStatus, StatusEnum.PurchaseOrderStatus.INACTIVE_VALUES));

        long completedOrders = orders.stream()
                .filter(o -> StatusEnum.PurchaseOrderStatus.RECEIVED.getValue().equals(o.getStatus()))
                .count();

        long pendingOrders = orders.size() - completedOrders;

        BigDecimal totalSalesAmount = orders.stream()
                .map(PurchaseOrder::getTotalAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // 本月销售额：按订单进入已收货的时刻归月，改备注、走异常都不会把上月业绩挪进本月
        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        List<Long> completedOrderIds = orders.stream()
                .filter(o -> StatusEnum.PurchaseOrderStatus.RECEIVED.getValue().equals(o.getStatus()))
                .map(PurchaseOrder::getId)
                .collect(Collectors.toList());
        Map<Long, LocalDateTime> completionTimes = purchaseOrderCompletionSupport.completionTimes(completedOrderIds);
        BigDecimal monthlySalesAmount = orders.stream()
                .filter(o -> StatusEnum.PurchaseOrderStatus.RECEIVED.getValue().equals(o.getStatus()))
                .filter(o -> completionTimes.get(o.getId()) != null
                        && !completionTimes.get(o.getId()).isBefore(monthStart))
                .map(PurchaseOrder::getTotalAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return SupplierLedgerDTO.builder()
                .totalOrders(orders.size())
                .completedOrders((int) completedOrders)
                .pendingOrders((int) pendingOrders)
                .totalSalesAmount(totalSalesAmount)
                .monthlySalesAmount(monthlySalesAmount)
                .build();
    }

    /**
     * 从登录 Session 取当前供应商账号所属的供应商 ID，未登录时抛出异常
     */
    private Long getCurrentSupplierId() {
        SupplierAccount account = (SupplierAccount) StpUtil.getTokenSession().get("account");
        if (account == null) {
            throw new BusinessException("NOT_LOGIN", "未登录或登录已过期");
        }
        return account.getSupplierId();
    }

    /**
     * 查询采购单并校验归属当前供应商，防止跨供应商查看或操作
     */
    private PurchaseOrder getOwnedOrder(Long id) {
        return validateOwnership(purchaseOrderMapper.selectById(id));
    }

    /**
     * 查询并锁定当前供应商名下的采购单，用于配货、发货等状态迁移
     */
    private PurchaseOrder getOwnedOrderForUpdate(Long id) {
        return validateOwnership(purchaseOrderMapper.selectByIdForUpdate(id));
    }

    private PurchaseOrder validateOwnership(PurchaseOrder order) {
        if (order == null) {
            throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
        }
        if (!Objects.equals(order.getSupplierId(), getCurrentSupplierId())) {
            throw new BusinessException("ORDER_NOT_OWNED", "无权操作该采购单");
        }
        // 列表里已经排除这三态，详情按同口径处理，否则知道单号就能读出总部还没批的采购内容
        if (StatusEnum.PurchaseOrderStatus.isInactive(order.getStatus())) {
            throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
        }
        return order;
    }

    /**
     * 将 PurchaseOrder 转换为 SupplierFulfillmentDTO（带预加载明细缓存，避免N+1）
     */
    private SupplierFulfillmentDTO convertToFulfillmentDTOWithCache(PurchaseOrder order, List<PurchaseOrderItem> items) {
        SupplierFulfillmentDTO dto = new SupplierFulfillmentDTO();
        dto.setId(order.getId());
        dto.setOrderNo(order.getOrderNo());
        dto.setStatus(order.getStatus());
        dto.setCreateTime(order.getCreateTime() != null
                ? order.getCreateTime().format(DATE_TIME_FORMATTER) : "");

        // 从预加载的明细中取第一个商品名称
        if (!items.isEmpty()) {
            dto.setProductName(items.get(0).getProductName());
        } else {
            dto.setProductName("未知商品");
        }

        dto.setAmount(order.getTotalAmount());

        // 从预加载的明细构建门店明细列表（无额外查询）
        List<SupplierFulfillmentDTO.StoreDetail> storeDetails = buildStoreDetailsFromItems(items);
        dto.setStoreDetails(storeDetails);

        List<String> stores = storeDetails.stream()
                .map(SupplierFulfillmentDTO.StoreDetail::getName)
                .collect(Collectors.toList());
        dto.setStores(stores);

        return dto;
    }

    /**
     * 从预加载的明细列表构建门店明细信息（不发起额外查询）
     */
    private List<SupplierFulfillmentDTO.StoreDetail> buildStoreDetailsFromItems(List<PurchaseOrderItem> items) {
        Map<Long, List<PurchaseOrderItem>> itemsByStore = items.stream()
                .collect(Collectors.groupingBy(
                        item -> item.getStoreId() != null ? item.getStoreId() : 0L,
                        LinkedHashMap::new, Collectors.toList()));

        List<SupplierFulfillmentDTO.StoreDetail> result = new ArrayList<>();
        for (Map.Entry<Long, List<PurchaseOrderItem>> entry : itemsByStore.entrySet()) {
            Long storeId = entry.getKey();
            List<PurchaseOrderItem> storeItems = entry.getValue();

            SupplierFulfillmentDTO.StoreDetail detail = new SupplierFulfillmentDTO.StoreDetail();
            detail.setStoreId(storeId);
            String storeName = storeItems.get(0).getStoreName();
            detail.setName(storeName != null ? storeName : "未知门店");

            List<SupplierFulfillmentDTO.ProductDetail> products = new ArrayList<>();
            BigDecimal totalQty = BigDecimal.ZERO;
            for (PurchaseOrderItem item : storeItems) {
                SupplierFulfillmentDTO.ProductDetail product = new SupplierFulfillmentDTO.ProductDetail();
                product.setProductId(item.getProductId());
                product.setProductName(item.getProductName());
                product.setSpecification(item.getSpecification());
                product.setUnit(item.getUnit());
                product.setQuantity(item.getQuantity() != null ? item.getQuantity().toString() : "0");
                products.add(product);
                if (item.getQuantity() != null) {
                    totalQty = totalQty.add(item.getQuantity());
                }
            }
            detail.setProducts(products);
            detail.setQuantity(totalQty.toString());
            result.add(detail);
        }
        return result;
    }

}
