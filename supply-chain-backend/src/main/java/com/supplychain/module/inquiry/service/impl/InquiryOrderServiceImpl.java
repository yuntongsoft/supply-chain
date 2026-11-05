package com.supplychain.module.inquiry.service.impl;

import cn.hutool.core.util.IdUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.enums.InquiryModeEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.inquiry.dto.InquiryOrderDetailDTO;
import com.supplychain.module.inquiry.dto.InquiryOrderItemDTO;
import com.supplychain.module.inquiry.dto.InquiryStatisticsDTO;
import com.supplychain.module.inquiry.dto.ProductPriceHistoryDTO;
import com.supplychain.module.inquiry.dto.QuoteComparisonReportDTO;
import com.supplychain.module.inquiry.dto.QuoteDTO;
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
import com.supplychain.module.purchase.entity.DemandAggregateItem;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.purchase.mapper.DemandAggregateItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.inquiry.service.InquiryOrderService;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.supplier.service.SupplierManagementService;
import com.supplychain.module.inquiry.vo.QuoteItemStoreAllocationVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 询价单 Service 实现
 * 提供询价单的查询、创建、状态管理等功能
 *
 * @author supply-chain
 * @since 2026-06-02
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InquiryOrderServiceImpl implements InquiryOrderService {

    /** 综合评分中价格得分权重 */
    private static final BigDecimal WEIGHT_PRICE = new BigDecimal("0.5");
    /** 综合评分中履约评分权重 */
    private static final BigDecimal WEIGHT_PERFORMANCE = new BigDecimal("0.3");
    /** 综合评分中供货周期得分权重 */
    private static final BigDecimal WEIGHT_CYCLE = new BigDecimal("0.2");
    /** 供应商未提供供货周期时采用的交期中性分（0-100） */
    private static final int NEUTRAL_CYCLE_SCORE = 60;
    /** 商品历史价格翻页查询允许的最大偏移量，防止深分页拖慢查询 */
    private static final int MAX_PRICE_HISTORY_OFFSET = 20000;
    /** 日期时间格式化器，格式 yyyy-MM-dd HH:mm:ss */
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 询价单 Mapper */
    private final InquiryOrderMapper inquiryOrderMapper;
    /** 询价单明细 Mapper */
    private final InquiryOrderItemMapper inquiryOrderItemMapper;
    /** 要货汇总明细 Mapper，用于按商品汇总门店要货量 */
    private final DemandAggregateItemMapper demandAggregateItemMapper;
    /** 商品供应商绑定关系 Mapper */
    private final ProductSupplierBindingMapper productSupplierBindingMapper;
    /** 报价单 Mapper */
    private final QuoteMapper quoteMapper;
    /** 供应商 Mapper */
    private final SupplierMapper supplierMapper;
    /** 商品 Mapper */
    private final ProductMapper productMapper;
    /** 报价明细 Mapper */
    private final QuoteItemMapper quoteItemMapper;
    /** 采购单明细 Mapper，用于回写已下单数量与采购价 */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    /** 供应商管理服务，用于查询供应商等级与履约指标 */
    private final SupplierManagementService supplierManagementService;
    /** 系统通知服务，用于询价单状态变更时推送消息 */
    private final SysNotificationService sysNotificationService;
    /** 分布式锁，防止询价单并发创建与报价重复选中 */
    private final DistributedLock distributedLock; // 分布式锁
    // ==================== 分页查询 ====================

    /**
     * 分页查询询价单列表
     * 使用 XML Mapper 联表查询，避免 N+1 问题
     */
    @Override
    public PageResult<InquiryOrderDetailDTO> page(PageParam param, String status, String inquiryNo, String deadlineStart, String deadlineEnd) {
        log.info("[询价单分页查询] 开始查询，参数: pageNum={}, pageSize={}, status={}, inquiryNo={}", 
                param.getPageNum(), param.getPageSize(), status, inquiryNo);
        
        Page<InquiryOrder> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<InquiryOrder> wrapper = buildInquiryOrderWrapper(status, inquiryNo, deadlineStart, deadlineEnd);
        Page<InquiryOrder> result = inquiryOrderMapper.selectPage(page, wrapper);

        if (result.getRecords().isEmpty()) {
            log.debug("[询价单分页查询] 无数据");
            return PageResult.of(Collections.emptyList(), 0L, param.getPageNum(), param.getPageSize());
        }

        // 批量查询明细数量，避免 N+1 问题
        List<Long> inquiryIds = result.getRecords().stream()
                .map(InquiryOrder::getId)
                .collect(Collectors.toList());
        
        Map<Long, Long> itemCountMap = queryItemCountBatch(inquiryIds);

        List<InquiryOrderDetailDTO> dtoList = result.getRecords().stream()
                .map(order -> {
                    InquiryOrderDetailDTO dto = convertToDetailDTO(order);
                    dto.setProductCount(itemCountMap.getOrDefault(order.getId(), 0L).intValue());
                    return dto;
                })
                .collect(Collectors.toList());

        log.info("[询价单分页查询] 查询完成，总数: {}, 当前页记录数: {}", result.getTotal(), dtoList.size());
        return PageResult.of(dtoList, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 批量查询询价单明细数量（避免 N+1）
     *
     * @param inquiryIds 询价单ID列表
     * @return Map<询价单ID, 明细数量>
     */
    private Map<Long, Long> queryItemCountBatch(List<Long> inquiryIds) {
        if (inquiryIds.isEmpty()) {
            return Collections.emptyMap();
        }
        
        List<InquiryOrderItem> items = inquiryOrderItemMapper.selectList(
                new LambdaQueryWrapper<InquiryOrderItem>()
                        .in(InquiryOrderItem::getInquiryId, inquiryIds));
        
        return items.stream()
                .collect(Collectors.groupingBy(
                        InquiryOrderItem::getInquiryId,
                        Collectors.counting()));
    }

    // ==================== 详情查询 ====================

    /**
     * 根据ID查询询价单详情
     */
    @Override
    public InquiryOrderDetailDTO getById(Long id) {
        log.info("[询价单详情查询] 开始查询，ID: {}", id);
        
        InquiryOrder order = inquiryOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("INQUIRY_NOT_FOUND", "询价单不存在");
        }
        
        InquiryOrderDetailDTO dto = convertToDetailDTOWithItems(order);
        log.info("[询价单详情查询] 查询完成，询价单号: {}", order.getInquiryNo());
        return dto;
    }

    /**
     * 查询询价单详情（含明细）
     */
    @Override
    public InquiryOrderDetailDTO getDetailWithItems(Long id) {
        return getById(id);
    }

    /**
     * 将 InquiryOrder 转换为 InquiryOrderDetailDTO（含明细）
     */
    private InquiryOrderDetailDTO convertToDetailDTOWithItems(InquiryOrder order) {
        InquiryOrderDetailDTO dto = convertToDetailDTO(order);
        
        // 查询明细
        List<InquiryOrderItem> items = inquiryOrderItemMapper.selectList(
                new LambdaQueryWrapper<InquiryOrderItem>()
                        .eq(InquiryOrderItem::getInquiryId, order.getId()));
        
        List<InquiryOrderItemDTO> itemDTOs = items.stream()
                .map(this::convertToItemDTO)
                .collect(Collectors.toList());
        
        dto.setItems(itemDTOs);
        dto.setProductCount(items.size());
        
        // 获取报价数量
        Long quoteCount = quoteMapper.selectCount(
                new LambdaQueryWrapper<Quote>()
                        .eq(Quote::getInquiryId, order.getId()));
        dto.setQuoteCount(quoteCount.intValue());
        
        return dto;
    }

    /**
     * 将 InquiryOrder 转换为 InquiryOrderDetailDTO（不含明细）
     */
    private InquiryOrderDetailDTO convertToDetailDTO(InquiryOrder order) {
        InquiryOrderDetailDTO dto = new InquiryOrderDetailDTO();
        BeanUtils.copyProperties(order, dto);
        return dto;
    }

    /**
     * 将 InquiryOrderItem 转换为 InquiryOrderItemDTO
     */
    private InquiryOrderItemDTO convertToItemDTO(InquiryOrderItem entity) {
        InquiryOrderItemDTO dto = new InquiryOrderItemDTO();
        BeanUtils.copyProperties(entity, dto);
        return dto;
    }

    // ==================== 更新操作 ====================

    /**
     * 更新询价单备注
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateRemark(Long id, String remark) {
        log.info("[更新备注] ID: {}, remark: {}", id, remark);
        
        InquiryOrder inquiryOrder = new InquiryOrder();
        inquiryOrder.setId(id);
        inquiryOrder.setRemark(remark);
        inquiryOrderMapper.updateById(inquiryOrder);
        
        log.info("[更新备注] 更新成功");
    }

    /**
     * 关闭询价单
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void closeInquiry(Long id) {
        log.info("[关闭询价单] ID: {}", id);
        
        InquiryOrder inquiryOrder = new InquiryOrder();
        inquiryOrder.setId(id);
        inquiryOrder.setStatus(StatusEnum.InquiryStatus.CLOSED.getValue());
        inquiryOrderMapper.updateById(inquiryOrder);
        
        log.info("[关闭询价单] 关闭成功");
    }

    // ==================== 自动创建询价单 ====================


    /**
     * 创建询价单主记录
     */
    private InquiryOrder createInquiryOrder(Long aggregateId, LocalDateTime deadline, Integer validDays, 
                                            String supplyRequirement, boolean isAutoMode) {
        InquiryOrder inquiryOrder = new InquiryOrder();
        inquiryOrder.setInquiryNo("INQ" + IdUtil.fastSimpleUUID().substring(0, 16).toUpperCase());
        inquiryOrder.setAggregateId(aggregateId);
        inquiryOrder.setDeadline(deadline);
        inquiryOrder.setValidDays(validDays != null ? validDays : 7);
        inquiryOrder.setSupplyRequirement(supplyRequirement);
        inquiryOrder.setInquiryMode(isAutoMode ? InquiryModeEnum.AUTO.getCode() : InquiryModeEnum.MANUAL.getCode());
        inquiryOrder.setStatus(StatusEnum.InquiryStatus.PENDING_QUOTE.getValue());
        inquiryOrderMapper.insert(inquiryOrder);
        
        return inquiryOrder;
    }

    // ==================== 手动创建询价单 ====================
    /**
     * 按商品维度自动创建询价单。
     *
     * 先校验全部商品都有供应商绑定再落库，任一商品缺绑定直接抛异常，
     * 避免生成没有供应商可报价的询价单；整个创建过程在事务内完成。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void autoCreateByProducts(List<Long> productIds, LocalDateTime deadline, Integer validDays, String supplyRequirement) {
        log.info("[批量创建询价单] 开始，商品数量: {}, validDays: {}", productIds.size(), validDays);

        if (productIds == null || productIds.isEmpty()) {
            log.warn("[批量创建询价单] 商品列表为空，跳过处理");
            return;
        }

        // 使用分布式锁，防止并发创建
        String lockKey = "autoCreateInquiry:" + productIds.stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
        boolean locked = distributedLock.tryLock(lockKey, 60);
        if (!locked) {
            log.warn("[批量创建询价单] 获取锁失败，可能并发创建，跳过处理");
            return;
        }

        try {
            // 1. 批量查询所有商品的明细
            List<DemandAggregateItem> allItems = demandAggregateItemMapper.selectList(
                    new LambdaQueryWrapper<DemandAggregateItem>()
                            .in(DemandAggregateItem::getProductId, productIds)
                            .eq(DemandAggregateItem::getInquiryStatus, StatusEnum.DemandAggregateStatus.PENDING.getValue()));

            if (allItems.isEmpty()) {
                log.warn("[批量创建询价单] 未找到任何待询价商品明细");
                return;
            }

            // 2. 按商品ID分组
            Map<Long, List<DemandAggregateItem>> itemsByProductId = allItems.stream()
                    .collect(Collectors.groupingBy(DemandAggregateItem::getProductId));

            // 3. 检查所有商品是否都有待询价明细和供应商绑定
            List<Long> missingProducts = new ArrayList<>();
            List<Long> noBindingProducts = new ArrayList<>();

            for (Long productId : productIds) {
                List<DemandAggregateItem> items = itemsByProductId.get(productId);
                if (items == null || items.isEmpty()) {
                    missingProducts.add(productId);
                    continue;
                }

                // 检查是否有启用的供应商绑定
                Long bindingCount = productSupplierBindingMapper.selectCount(
                        new LambdaQueryWrapper<ProductSupplierBinding>()
                                .eq(ProductSupplierBinding::getProductId, productId)
                                .eq(ProductSupplierBinding::getStatus, 0));

                if (bindingCount == 0) {
                    noBindingProducts.add(productId);
                }
            }

            // 4. 如果有商品没有供应商绑定，直接抛出异常（避免创建孤儿询价单）
            if (!noBindingProducts.isEmpty()) {
                throw new BusinessException("NO_SUPPLIER_BINDING",
                        "以下商品未绑定任何供应商，无法创建询价单: " + noBindingProducts);
            }

            if (!missingProducts.isEmpty()) {
                throw new BusinessException("NO_PENDING_ITEMS",
                        "以下商品没有待询价需求: " + missingProducts);
            }

            log.debug("[批量创建询价单] 待处理商品数: {}", itemsByProductId.size());

            // 5. 获取第一个商品的汇总ID
            Long firstAggregateId = allItems.get(0).getAggregateId();

            // 6. 创建1个询价单
            InquiryOrder inquiryOrder = createInquiryOrder(firstAggregateId, deadline, validDays, supplyRequirement, true);
            log.info("[批量创建询价单] 已创建询价单，ID: {}, 单号: {}", inquiryOrder.getId(), inquiryOrder.getInquiryNo());

            // 7. 为每个商品创建询价单明细并初始化报价单
            for (Long productId : productIds) {
                List<DemandAggregateItem> items = itemsByProductId.get(productId);
                if (items == null || items.isEmpty()) {
                    continue;
                }

                // 直接调用，异常交由外层事务统一回滚
                addProductToInquiry(inquiryOrder.getId(), productId, items);
            }

            log.info("[批量创建询价单] 完成，询价单ID: {}, 商品数: {}", inquiryOrder.getId(), productIds.size());

        } finally {
            distributedLock.unlock(lockKey);
        }
    }

    /**
     * 手动创建询价单（商品维度）- 标准对外接口
     * 
     * 业务逻辑：
     * 1. 校验商品与指定供应商的绑定关系
     * 2. 查询所有商品的待询价明细
     * 3. 创建1个询价单（所有商品共用）
     * 4. 为每个商品创建询价明细（汇总数量）
     * 5. 只为指定的供应商初始化报价单
     * 6. 更新明细状态为已询价
     *
     * @param productIds 商品ID列表
     * @param supplierIds 指定的供应商ID列表
     * @param deadline 截止时间（当前未使用，保留用于后续扩展）
     * @param validDays 有效天数
     * @param supplyRequirement 供应要求
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void manualCreateByProducts(List<Long> productIds, List<Long> supplierIds, LocalDateTime deadline, 
                                       Integer validDays, String supplyRequirement) {
        log.info("[手动创建询价单(商品维度)] 开始，商品数量: {}, 供应商数量: {}", productIds.size(), supplierIds.size());
        
        if (productIds.isEmpty()) {
            throw new BusinessException("INVALID_PARAMS", "商品列表不能为空");
        }
        
        if (supplierIds == null || supplierIds.isEmpty()) {
            throw new BusinessException("INVALID_PARAMS", "供应商列表不能为空");
        }
        
        // 1. 校验每个商品是否有所指定的供应商绑定
        validateProductSupplierBinding(productIds, supplierIds);
        
        // 2. 批量查询所有商品的明细
        List<DemandAggregateItem> allItems = demandAggregateItemMapper.selectList(
                new LambdaQueryWrapper<DemandAggregateItem>()
                        .in(DemandAggregateItem::getProductId, productIds));

        if (allItems.isEmpty()) {
            throw new BusinessException("NO_ITEMS_FOUND", "未找到任何商品明细");
        }

        // 3. 按商品ID分组
        Map<Long, List<DemandAggregateItem>> itemsByProductId = allItems.stream()
                .collect(Collectors.groupingBy(DemandAggregateItem::getProductId));

        // 4. 检查是否所有商品都有待询价明细
        List<Long> missingProducts = productIds.stream()
                .filter(productId -> !itemsByProductId.containsKey(productId))
                .collect(Collectors.toList());
        
        if (!missingProducts.isEmpty()) {
            throw new BusinessException("NO_PENDING_ITEMS", 
                    "以下商品没有待询价需求: " + missingProducts);
        }

        log.debug("[手动创建询价单] 待处理商品数: {}", itemsByProductId.size());

        // 5. 获取第一个商品的汇总ID（用于关联询价单）
        Long firstAggregateId = allItems.get(0).getAggregateId();
        log.info("[手动创建询价单] 关联汇总ID: {}", firstAggregateId);

        // 6. 创建1个询价单（所有商品共用）
        InquiryOrder inquiryOrder = createInquiryOrder(firstAggregateId, deadline, validDays, supplyRequirement, false);
        log.info("[手动创建询价单] 已创建询价单，ID: {}, 单号: {}",
                inquiryOrder.getId(), inquiryOrder.getInquiryNo());

        // 7. 为每个商品创建询价单明细并初始化指定供应商的报价单
        int successCount = 0;
        for (Long productId : productIds) {
            List<DemandAggregateItem> items = itemsByProductId.get(productId);
            if (items == null || items.isEmpty()) {
                log.debug("[手动创建询价单] 商品 {} 无明细，跳过", productId);
                continue;
            }

            try {
                // 为该商品创建询价单明细并为指定供应商初始化报价单
                addProductToInquiryWithSuppliers(inquiryOrder.getId(), productId, items, supplierIds);
                successCount++;
            } catch (Exception e) {
                log.error("[手动创建询价单] 商品 {} 添加到询价单失败: {}", productId, e.getMessage(), e);
                // 抛出异常让事务回滚，避免数据不一致（孤儿询价单）
                throw new BusinessException("ADD_PRODUCT_TO_INQUIRY_FAILED",
                        String.format("商品 %d 添加到询价单失败，请稍后重试", productId), e);
            }
        }

        // 8. 更新所有相关明细的状态为"已询价"（已在 addProductToInquiryWithSuppliers 中完成）
        log.info("[手动创建询价单(商品维度)] 完成，询价单ID: {}, 成功添加商品: {}/{}",
                inquiryOrder.getId(), successCount, productIds.size());
    }


    /**
     * 将单个商品添加到询价单
     * 增加供应商绑定校验
     */
    private void addProductToInquiry(Long inquiryId, Long productId, List<DemandAggregateItem> productItems) {
        log.debug("[添加商品到询价单] 询价单ID: {}, 商品ID: {}, 明细数: {}", inquiryId, productId, productItems.size());

        // 再次校验供应商绑定（防御性编程）
        Long bindingCount = productSupplierBindingMapper.selectCount(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .eq(ProductSupplierBinding::getProductId, productId)
                        .eq(ProductSupplierBinding::getStatus, 0));

        if (bindingCount == 0) {
            throw new BusinessException("NO_SUPPLIER_BINDING",
                    String.format("商品 %d 未绑定任何供应商，无法创建询价单明细", productId));
        }

        // 1. 计算汇总数量
        BigDecimal totalQuantity = productItems.stream()
                .map(DemandAggregateItem::getTotalQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // 2. 创建询价单明细
        DemandAggregateItem firstItem = productItems.get(0);

        List<Long> aggregateItemIds = productItems.stream()
                .map(DemandAggregateItem::getId)
                .collect(Collectors.toList());
        String aggregateItemIdsJson = JSONUtil.toJsonStr(aggregateItemIds);

        InquiryOrderItem inquiryItem = new InquiryOrderItem();
        inquiryItem.setInquiryId(inquiryId);
        inquiryItem.setAggregateItemIds(aggregateItemIdsJson);
        inquiryItem.setProductId(firstItem.getProductId());
        inquiryItem.setProductName(firstItem.getProductName());
        inquiryItem.setProductCode(firstItem.getProductCode());
        inquiryItem.setSpecification(firstItem.getSpecification());
        inquiryItem.setUnit(firstItem.getUnit());
        inquiryItem.setQuantity(totalQuantity);
        inquiryOrderItemMapper.insert(inquiryItem);

        // 3. 初始化报价单（如果失败会回滚整个事务）
        initializeQuotesForProduct(inquiryId, inquiryItem.getId(), productId, totalQuantity);

        // 4. 批量更新明细状态
        List<Long> productItemIds = productItems.stream().map(DemandAggregateItem::getId).collect(Collectors.toList());
        demandAggregateItemMapper.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<DemandAggregateItem>()
                        .set(DemandAggregateItem::getInquiryStatus, StatusEnum.DemandAggregateStatus.INQUIRED.getValue())
                        .in(DemandAggregateItem::getId, productItemIds));

        log.debug("[添加商品到询价单] 完成，商品: {}, 数量: {}", firstItem.getProductName(), totalQuantity);
    }



    /**
     * 根据商品找到供应商并初始化报价单
     *
     * @param inquiryId 询价单ID
     * @param inquiryItemId 询价单明细ID
     * @param productId 商品ID
     * @param quantity 数量
     */
    private void initializeQuotesForProduct(Long inquiryId, Long inquiryItemId, Long productId, BigDecimal quantity) {
        log.debug("[初始化报价单] 询价单ID: {}, 商品ID: {}", inquiryId, productId);

        List<ProductSupplierBinding> bindings = productSupplierBindingMapper.selectList(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .eq(ProductSupplierBinding::getProductId, productId)
                        .eq(ProductSupplierBinding::getStatus, 0)
                        .orderByAsc(ProductSupplierBinding::getSupplierType));

        if (bindings.isEmpty()) {
            // 抛出异常，让事务回滚，避免创建孤儿询价单
            throw new BusinessException("NO_SUPPLIER_BINDING",
                    String.format("商品 %d 未绑定任何供应商，无法创建报价单", productId));
        }

        log.debug("[初始化报价单] 商品 {} 找到 {} 个供应商", productId, bindings.size());

        // 批量查询供应商信息，避免循环内逐条查询
        List<Long> supplierIds = bindings.stream().map(ProductSupplierBinding::getSupplierId).distinct().collect(Collectors.toList());
        Map<Long, String> supplierNameMap = supplierMapper.selectBatchIds(supplierIds).stream()
                .collect(Collectors.toMap(Supplier::getId, Supplier::getSupplierName));

        // 提前查询询价单（循环外查询一次，避免循环内多次查询）
        InquiryOrder inquiryOrder = inquiryOrderMapper.selectById(inquiryId);

        for (ProductSupplierBinding binding : bindings) {
            Long supplierId = binding.getSupplierId();
            QuoteDTO existingQuote = quoteMapper.selectByInquiryAndSupplier(inquiryId, supplierId);

            Long quoteId;
            if (existingQuote != null) {
                quoteId = existingQuote.getId();
            } else {
                // 直接复用已查询的供应商名称和询价单，无需再查一次
                String supplierName = supplierNameMap.getOrDefault(supplierId, "供应商" + supplierId);
                Quote quote = new Quote();
                quote.setInquiryId(inquiryId);
                quote.setSupplierId(supplierId);
                quote.setSupplierName(supplierName);
                quote.setStatus(StatusEnum.QuoteStatus.PENDING_QUOTE.getValue());
                quoteMapper.insert(quote);
                quoteId = quote.getId();

                // 通知供应商有新询价邀请
                if (inquiryOrder != null) {
                    sysNotificationService.notifyInquiryInvite(supplierId, inquiryOrder.getInquiryNo());
                }
            }

            createQuoteItem(quoteId, inquiryItemId, productId, quantity);
        }

        log.info("[初始化报价单] 完成，商品: {}, 供应商数: {}", productId, bindings.size());
    }

    /**
     * 为供应商创建报价单
     *
     * @param inquiryId 询价单ID
     * @param supplierId 供应商ID
     * @return 创建的报价单
     */
    private Quote createQuoteForSupplier(Long inquiryId, Long supplierId) {
        // 查询供应商信息获取真实名称
        Supplier supplier = supplierMapper.selectById(supplierId);
        String supplierName = supplier != null ? supplier.getSupplierName() : "供应商" + supplierId;

        Quote quote = new Quote();
        quote.setInquiryId(inquiryId);
        quote.setSupplierId(supplierId);
        quote.setSupplierName(supplierName);
        quote.setStatus(StatusEnum.QuoteStatus.PENDING_QUOTE.getValue());  // 待报价
        quoteMapper.insert(quote);

        // 通知供应商有新询价邀请
        InquiryOrder inquiryOrder = inquiryOrderMapper.selectById(inquiryId);
        if (inquiryOrder != null) {
            sysNotificationService.notifyInquiryInvite(supplierId, inquiryOrder.getInquiryNo());
        }

        return quote;
    }

    /**
     * 创建报价单明细
     *
     * @param quoteId 报价单ID
     * @param inquiryItemId 询价单明细ID
     * @param productId 商品ID
     * @param quantity 数量
     */
    private void createQuoteItem(Long quoteId, Long inquiryItemId, Long productId, BigDecimal quantity) {
        // 查询商品信息
        Product product = productMapper.selectById(productId);
        if (product == null) {
            log.warn("[创建报价明细] 商品 {} 不存在", productId);
            return;
        }

        QuoteItem quoteItem = new QuoteItem();
        quoteItem.setQuoteId(quoteId);
        quoteItem.setInquiryItemId(inquiryItemId);
        quoteItem.setProductId(productId);
        quoteItem.setProductName(product.getProductName());
        quoteItem.setProductCode(product.getProductCode());
        quoteItem.setSpecification(product.getSpecification());
        quoteItem.setUnit(product.getUnit());
        quoteItem.setQuantity(quantity);
        // unit_price、subtotal 等字段由供应商报价时填写
        quoteItemMapper.insert(quoteItem);

        log.debug("[创建报价明细] 报价单ID: {}, 商品: {}, 数量: {}",
                quoteId, product.getProductName(), quantity);
    }
    /**
     * 将单个商品添加到询价单（手动模式 - 指定供应商）
     *
     * @param inquiryId 询价单ID
     * @param productId 商品ID
     * @param productItems 该商品的所有明细记录
     * @param supplierIds 指定的供应商ID列表
     */
    private void addProductToInquiryWithSuppliers(Long inquiryId, Long productId,
                                                  List<DemandAggregateItem> productItems,
                                                  List<Long> supplierIds) {
        log.debug("[添加商品到询价单(手动)] 询价单ID: {}, 商品ID: {}, 指定供应商数: {}",
                inquiryId, productId, supplierIds.size());

        // 1. 计算汇总数量
        BigDecimal totalQuantity = productItems.stream()
                .map(DemandAggregateItem::getTotalQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // 2. 收集需求汇总明细ID（用于后续追溯）
        List<Long> aggregateItemIds = productItems.stream()
                .map(DemandAggregateItem::getId)
                .collect(Collectors.toList());
        String aggregateItemIdsJson = JSONUtil.toJsonStr(aggregateItemIds);

        // 3. 创建1条询价单明细
        DemandAggregateItem firstItem = productItems.get(0);
        InquiryOrderItem inquiryItem = new InquiryOrderItem();
        inquiryItem.setInquiryId(inquiryId);
        inquiryItem.setAggregateItemIds(aggregateItemIdsJson);  // 设置关联的需求汇总明细ID
        inquiryItem.setProductId(firstItem.getProductId());
        inquiryItem.setProductName(firstItem.getProductName());
        inquiryItem.setProductCode(firstItem.getProductCode());
        inquiryItem.setSpecification(firstItem.getSpecification());
        inquiryItem.setUnit(firstItem.getUnit());
        inquiryItem.setQuantity(totalQuantity);
        inquiryOrderItemMapper.insert(inquiryItem);

        log.debug("[添加商品到询价单(手动)] 已创建询价单明细，数量: {}", totalQuantity);

        // 4. 过滤出与当前商品有绑定关系的供应商（手动询价的核心逻辑）
        List<Long> filteredSupplierIds = getSuppliersForProduct(productId, supplierIds);
        log.debug("[添加商品到询价单(手动)] 商品 {} 过滤后供应商数: {}", productId, filteredSupplierIds.size());

        // 5. 只为与商品有绑定关系的指定供应商初始化报价单
        initializeQuotesForProductWithSuppliers(inquiryId, inquiryItem.getId(), productId, totalQuantity, filteredSupplierIds);

        // 6. 批量更新该商品的所有明细状态为已询价
        List<Long> productItemIds = productItems.stream().map(DemandAggregateItem::getId).collect(Collectors.toList());
        demandAggregateItemMapper.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<DemandAggregateItem>()
                        .set(DemandAggregateItem::getInquiryStatus, StatusEnum.DemandAggregateStatus.INQUIRED.getValue())
                        .in(DemandAggregateItem::getId, productItemIds));

        log.debug("[添加商品到询价单(手动)] 已更新 {} 条明细状态", productItems.size());
    }

    /**
     * 根据商品找到供应商并初始化报价单（手动模式 - 指定供应商）
     *
     * @param inquiryId 询价单ID
     * @param inquiryItemId 询价单明细ID
     * @param productId 商品ID
     * @param quantity 数量
     * @param specifiedSupplierIds 指定的供应商ID列表
     */
    private void initializeQuotesForProductWithSuppliers(Long inquiryId, Long inquiryItemId, Long productId,
                                                         BigDecimal quantity, List<Long> specifiedSupplierIds) {
        log.debug("[初始化报价单(手动)] 询价单ID: {}, 商品ID: {}, 指定供应商: {}", 
                inquiryId, productId, specifiedSupplierIds);

        // 1. 查询该商品的供应商绑定关系
        List<ProductSupplierBinding> bindings = productSupplierBindingMapper.selectList(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .eq(ProductSupplierBinding::getProductId, productId)
                        .in(ProductSupplierBinding::getSupplierId, specifiedSupplierIds)  // 只查询指定的供应商
                        .eq(ProductSupplierBinding::getStatus, 0));  // 启用状态

        if (bindings.isEmpty()) {
            log.warn("[初始化报价单(手动)] 商品 {} 与指定供应商无绑定关系，跳过", productId);
            return;
        }

        log.debug("[初始化报价单(手动)] 商品 {} 找到 {} 个指定供应商", productId, bindings.size());

        // 2. 为每个指定供应商创建/更新报价单
        for (ProductSupplierBinding binding : bindings) {
            Long supplierId = binding.getSupplierId();

            // 检查是否已存在该供应商的报价单
            QuoteDTO existingQuote = quoteMapper.selectByInquiryAndSupplier(inquiryId, supplierId);

            Long quoteId;
            if (existingQuote != null) {
                quoteId = existingQuote.getId();
                log.debug("[初始化报价单(手动)] 供应商 {} 报价单已存在，ID: {}", supplierId, quoteId);
            } else {
                quoteId = createQuoteForSupplier(inquiryId, supplierId).getId();
                log.debug("[初始化报价单(手动)] 为供应商 {} 创建报价单，ID: {}", supplierId, quoteId);
            }

            // 3. 为该报价单创建报价明细
            createQuoteItem(quoteId, inquiryItemId, productId, quantity);
        }

        log.info("[初始化报价单(手动)] 完成，商品: {}, 指定供应商数: {}", productId, bindings.size());
    }

    
    /**
     * 校验商品与供应商的绑定关系
     *
     * @param productIds 商品ID列表
     * @param supplierIds 供应商ID列表
     */
    /**
     * 从指定的供应商列表中过滤出与商品有绑定关系的供应商
     * 
     * @param productId 商品ID
     * @param specifiedSupplierIds 用户指定的供应商ID列表
     * @return 与商品有绑定关系的供应商ID列表
     */
    private List<Long> getSuppliersForProduct(Long productId, List<Long> specifiedSupplierIds) {
        // 查询该商品绑定的所有供应商
        List<ProductSupplierBinding> bindings = productSupplierBindingMapper.selectList(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .eq(ProductSupplierBinding::getProductId, productId)
                        .eq(ProductSupplierBinding::getStatus, 0));  // 只查询启用的
        
        Set<Long> boundSupplierIds = bindings.stream()
                .map(ProductSupplierBinding::getSupplierId)
                .collect(Collectors.toSet());
        
        // 过滤出指定供应商中与商品有绑定关系的供应商
        return specifiedSupplierIds.stream()
                .filter(boundSupplierIds::contains)
                .collect(Collectors.toList());
    }

    /**
     * 校验商品与供应商的绑定关系
     *
     * @param productIds 商品ID列表
     * @param supplierIds 供应商ID列表
     */
    private void validateProductSupplierBinding(List<Long> productIds, List<Long> supplierIds) {
        log.debug("[校验商品供应商绑定] 商品数: {}, 供应商数: {}", productIds.size(), supplierIds.size());
        
        // 1. 查询这些商品的所有供应商绑定关系
        List<ProductSupplierBinding> bindings = productSupplierBindingMapper.selectList(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .in(ProductSupplierBinding::getProductId, productIds)
                        .eq(ProductSupplierBinding::getStatus, 0));  // 只查询启用的
        
        if (bindings.isEmpty()) {
            throw new BusinessException("NO_SUPPLIER_BINDING", "所选商品均未绑定供应商");
        }
        
        // 2. 按商品ID分组
        Map<Long, Set<Long>> suppliersByProduct = bindings.stream()
                .collect(Collectors.groupingBy(
                        ProductSupplierBinding::getProductId,
                        Collectors.mapping(ProductSupplierBinding::getSupplierId, Collectors.toSet())));
        
        // 3. 校验每个商品是否有至少一个指定的供应商
        List<String> errors = new ArrayList<>();
        for (Long productId : productIds) {
            Set<Long> boundSupplierIds = suppliersByProduct.get(productId);
            
            if (boundSupplierIds == null || boundSupplierIds.isEmpty()) {
                errors.add("商品ID=" + productId + " 未绑定任何供应商");
                continue;
            }
            
            // 检查是否有交集
            boolean hasIntersection = boundSupplierIds.stream()
                    .anyMatch(supplierIds::contains);
            
            if (!hasIntersection) {
                errors.add("商品ID=" + productId + " 与指定的供应商无绑定关系");
            }
        }
        
        if (!errors.isEmpty()) {
            String errorMsg = String.join("; ", errors);
            log.error("[校验商品供应商绑定] 失败: {}", errorMsg);
            throw new BusinessException("SUPPLIER_BINDING_MISMATCH", errorMsg);
        }
        
        log.debug("[校验商品供应商绑定] 通过");
    }

    // ==================== 报价对比 ====================

    /**
     * 获取报价对比
     */
    @Override
    public List<QuoteDTO> getQuoteComparison(Long inquiryId) {
        log.info("[报价对比] 开始，询价单ID: {}", inquiryId);
        
        // 1. 查询所有供应商的报价（含明细）
        List<QuoteDTO> quotes = quoteMapper.selectByInquiryId(inquiryId);
        
        // 2. 更新询价单状态为“评标中”
        updateInquiryStatusToEvaluating(inquiryId);
        
        log.info("[报价对比] 完成，返回 {} 个供应商的报价", quotes.size());
        return quotes;
    }

    // ==================== 统计数据 ====================

    /**
     * 获取询价单统计数据
     * 用 COUNT 代替全表加载，避免一次性载入内存
     */
    @Override
    public InquiryStatisticsDTO getStatistics() {
        log.info("[统计数据] 开始查询");
        
        // 使用 COUNT 查询，避免全表加载
        long inquiring = inquiryOrderMapper.selectCount(
                new LambdaQueryWrapper<InquiryOrder>()
                        .eq(InquiryOrder::getStatus, StatusEnum.InquiryStatus.PENDING_QUOTE.getValue()));
        
        long quoted = inquiryOrderMapper.selectCount(
                new LambdaQueryWrapper<InquiryOrder>()
                        .in(InquiryOrder::getStatus, 
                                StatusEnum.InquiryStatus.QUOTED.getValue(),
                                StatusEnum.InquiryStatus.EVALUATING.getValue()));
        
        long completed = inquiryOrderMapper.selectCount(
                new LambdaQueryWrapper<InquiryOrder>()
                        .eq(InquiryOrder::getStatus, StatusEnum.InquiryStatus.COMPLETED.getValue()));
        
        long closed = inquiryOrderMapper.selectCount(
                new LambdaQueryWrapper<InquiryOrder>()
                        .eq(InquiryOrder::getStatus, StatusEnum.InquiryStatus.CLOSED.getValue()));
        
        long expired = inquiryOrderMapper.selectCount(
                new LambdaQueryWrapper<InquiryOrder>()
                        .eq(InquiryOrder::getStatus, StatusEnum.InquiryStatus.EXPIRED.getValue()));
        
        long totalCount = inquiring + quoted + completed + closed + expired;
        
        log.info("[统计数据] 查询完成，总数: {}", totalCount);
        
        return InquiryStatisticsDTO.builder()
                .inquiringCount((int) inquiring)
                .quotedCount((int) quoted)
                .completedCount((int) completed)
                .closedCount((int) closed)
                .expiredCount((int) expired)
                .totalCount((int) totalCount)
                .build();
    }

    // ==================== 过期处理 ====================

    /**
     * 处理过期询价单
     * 使用批量更新代替循环单条更新
     * 并发安全：添加分布式锁，防止多实例重复执行
     */
    @Override
    @Scheduled(cron = "0 */10 * * * ?")
    @Transactional(rollbackFor = Exception.class)
    public void processExpiredInquiries() {
        // 使用分布式锁，防止多实例重复执行
        boolean locked = distributedLock.tryLock("processExpiredInquiries", 300); // 5分钟超时
        if (!locked) {
            log.warn("[过期检查] 其他实例正在执行，跳过本次调度");
            return;
        }

        try {
            log.info("[过期检查] 开始检查过期询价单");

            LocalDateTime now = LocalDateTime.now();

            // 直接查询已过期的询价单（使用数据库条件过滤）
            List<InquiryOrder> expiredOrders = inquiryOrderMapper.selectList(
                    new LambdaQueryWrapper<InquiryOrder>()
                            .ne(InquiryOrder::getStatus, StatusEnum.InquiryStatus.COMPLETED.getValue())
                            .ne(InquiryOrder::getStatus, StatusEnum.InquiryStatus.CLOSED.getValue())
                            .ne(InquiryOrder::getStatus, StatusEnum.InquiryStatus.EXPIRED.getValue())
                            .lt(InquiryOrder::getDeadline, now));

            if (expiredOrders.isEmpty()) {
                log.debug("[过期检查] 无过期询价单");
                return;
            }

            List<Long> expiredInquiryIds = expiredOrders.stream()
                    .map(InquiryOrder::getId)
                    .collect(Collectors.toList());

            // 批量更新询价单状态
            batchUpdateInquiryStatus(expiredInquiryIds, StatusEnum.InquiryStatus.EXPIRED.getValue(), now);

            // 批量更新报价单状态
            batchUpdateQuoteStatus(expiredInquiryIds, StatusEnum.QuoteStatus.EXPIRED.getValue());

            log.info("[过期检查] 处理完成，共 {} 张询价单过期", expiredOrders.size());
        } finally {
            // 确保释放锁
            distributedLock.unlock("processExpiredInquiries");
        }
    }

    /**
     * 批量更新询价单状态
     */
    private void batchUpdateInquiryStatus(List<Long> inquiryIds, String status, LocalDateTime expireTime) {
        if (inquiryIds.isEmpty()) {
            return;
        }
        
        inquiryOrderMapper.update(null,
                new LambdaUpdateWrapper<InquiryOrder>()
                        .set(InquiryOrder::getStatus, status)
                        .set(InquiryOrder::getExpireTime, expireTime)
                        .in(InquiryOrder::getId, inquiryIds));
    }

    /**
     * 批量更新报价单状态
     */
    private void batchUpdateQuoteStatus(List<Long> inquiryIds, String status) {
        if (inquiryIds.isEmpty()) {
            return;
        }
        
        quoteMapper.update(null,
                new LambdaUpdateWrapper<Quote>()
                        .set(Quote::getStatus, status)
                        .in(Quote::getInquiryId, inquiryIds)
                        .in(Quote::getStatus, 
                                StatusEnum.QuoteStatus.PENDING_QUOTE.getValue(),
                                StatusEnum.QuoteStatus.QUOTED.getValue()));
    }

    /**
     * 手动设置询价单为过期状态
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void expireInquiry(Long id) {
        log.info("[手动过期] 开始，询价单ID: {}", id);
        
        InquiryOrder order = inquiryOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("INQUIRY_NOT_FOUND", "询价单不存在");
        }

        String currentStatus = order.getStatus();
        if (StatusEnum.InquiryStatus.COMPLETED.getValue().equals(currentStatus) ||
            StatusEnum.InquiryStatus.CLOSED.getValue().equals(currentStatus) ||
            StatusEnum.InquiryStatus.EXPIRED.getValue().equals(currentStatus)) {
            throw new BusinessException("INVALID_STATUS", "询价单当前状态不允许设置为过期");
        }

        LocalDateTime now = LocalDateTime.now();
        
        // 更新询价单状态
        batchUpdateInquiryStatus(Collections.singletonList(id), StatusEnum.InquiryStatus.EXPIRED.getValue(), now);

        // 更新相关报价单状态
        batchUpdateQuoteStatus(Collections.singletonList(id), StatusEnum.QuoteStatus.EXPIRED.getValue());
        
        log.info("[手动过期] 询价单 {} 已设置为过期", order.getInquiryNo());
    }

    // ==================== 私有方法 ====================

    /**
     * 构建询价单查询条件
     */
    private LambdaQueryWrapper<InquiryOrder> buildInquiryOrderWrapper(String status, String inquiryNo, 
                                                                        String deadlineStart, String deadlineEnd) {
        return new LambdaQueryWrapper<InquiryOrder>()
                .eq(status != null && !status.isEmpty(), InquiryOrder::getStatus, status)
                .like(inquiryNo != null && !inquiryNo.isEmpty(), InquiryOrder::getInquiryNo, inquiryNo)
                .ge(deadlineStart != null && !deadlineStart.isEmpty(), InquiryOrder::getDeadline, deadlineStart)
                .le(deadlineEnd != null && !deadlineEnd.isEmpty(), InquiryOrder::getDeadline, deadlineEnd + " 23:59:59")
                .orderByDesc(InquiryOrder::getCreateTime);
    }

    // ==================== 报价选中 ====================

    /**
     * 选中报价（标记为已中标）。
     *
     * 中标状态记在报价明细上：同一份报价单可以部分商品中标，因此不能改报价单主状态。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void selectQuote(Long quoteId, Long productId, Integer purchaseQuantity) {
        log.info("[选中报价] 开始，报价单ID: {}, 商品ID: {}, 采购数量: {}", quoteId, productId, purchaseQuantity);
        
        // 1. 查询报价单
        Quote quote = quoteMapper.selectById(quoteId);
        if (quote == null) {
            throw new BusinessException("QUOTE_NOT_FOUND", "报价单不存在");
        }
        
        // 2. 更新报价明细状态为"已中标"（商品级别）
        int updated = quoteItemMapper.update(null,
                new LambdaUpdateWrapper<QuoteItem>()
                        .set(QuoteItem::getStatus, StatusEnum.QuoteStatus.WON.getValue()) // 3-已中标
                        .set(purchaseQuantity != null && purchaseQuantity > 0, 
                             QuoteItem::getPurchaseQuantity, purchaseQuantity)
                        .eq(QuoteItem::getQuoteId, quoteId)
                        .eq(QuoteItem::getProductId, productId));
        
        if (updated == 0) {
            throw new BusinessException("QUOTE_ITEM_NOT_FOUND", 
                    String.format("未找到对应的报价明细，报价单ID: %d, 商品ID: %d", quoteId, productId));
        }
        
        // 3. 检查该报价单是否所有商品都已评标（全部中标或未中标）
        updateQuoteStatusIfNeeded(quoteId);
        
        log.info("[选中报价] 完成，报价单ID: {}, 商品ID: {} 已标记为已中标", quoteId, productId);

        // 4. 重新计算供应商统计指标（中标次数、中标率等）
        supplierManagementService.recalculateSupplierStats(quote.getSupplierId());
    }

    /**
     * 取消选中报价（取消中标状态）。
     *
     * 同时清空采购数量，避免取消后仍按旧数量生成采购单。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelQuoteSelection(Long quoteId, Long productId) {
        log.info("[取消报价选中] 开始，报价单ID: {}, 商品ID: {}", quoteId, productId);
        
        // 1. 查询报价单
        Quote quote = quoteMapper.selectById(quoteId);
        if (quote == null) {
            throw new BusinessException("QUOTE_NOT_FOUND", "报价单不存在");
        }
        
        // 2. 更新报价明细状态为"待评标"（商品级别，0-待评标）
        int updated = quoteItemMapper.update(null,
                new LambdaUpdateWrapper<QuoteItem>()
                        .set(QuoteItem::getStatus, StatusEnum.QuoteStatus.PENDING_QUOTE.getValue())
                        .set(QuoteItem::getPurchaseQuantity, null)
                        .eq(QuoteItem::getQuoteId, quoteId)
                        .eq(QuoteItem::getProductId, productId));
        
        if (updated == 0) {
            throw new BusinessException("QUOTE_ITEM_NOT_FOUND", 
                    String.format("未找到对应的报价明细，报价单ID: %d, 商品ID: %d", quoteId, productId));
        }
        
        // 3. 检查该报价单是否所有商品都已评标
        updateQuoteStatusIfNeeded(quoteId);
        
        log.info("[取消报价选中] 完成，报价单ID: {}, 商品ID: {} 已标记为待评标", quoteId, productId);

        // 4. 重新计算供应商统计指标（中标次数、中标率等）
        supplierManagementService.recalculateSupplierStats(quote.getSupplierId());
    }

    /**
     * 根据明细状态自动更新报价单状态
     * 
     * 业务逻辑：
     * - 所有商品都中标 → 报价单状态 = "3-已中标"
     * - 所有商品都未中标 → 报价单状态 = "4-未中标"
     * - 部分商品中标、部分未中标 → 报价单状态 = "6-部分中标"
     * - 还有商品待评标 → 报价单状态 = "2-平台比价中"
     * - 还未开始评标 → 报价单状态 = "1-已报价"
     */
    private void updateQuoteStatusIfNeeded(Long quoteId) {
        // 1. 查询该报价单的所有明细
        List<QuoteItem> items = quoteItemMapper.selectList(
                new LambdaQueryWrapper<QuoteItem>()
                        .eq(QuoteItem::getQuoteId, quoteId));
            
        if (items == null || items.isEmpty()) {
            log.warn("[更新报价单状态] 报价单没有明细，quoteId={}", quoteId);
            return;
        }
            
        long totalCount = items.size();
            
        // 2. 统计各种状态的明细数量
        long wonCount = items.stream()
                .filter(item -> StatusEnum.QuoteStatus.WON.getValue().equals(item.getStatus())) // 3-已中标
                .count();
            
        long lostCount = items.stream()
                .filter(item -> StatusEnum.QuoteStatus.LOST.getValue().equals(item.getStatus())) // 4-未中标
                .count();
            
        long pendingCount = totalCount - wonCount - lostCount; // 待评标的数量
            
        // 3. 根据统计结果确定报价单状态
        String newStatus;
        if (pendingCount > 0) {
            // 还有商品待评标，保持"平台比价中"
            newStatus = StatusEnum.QuoteStatus.COMPARING.getValue();
        } else if (wonCount > 0 && lostCount > 0) {
            // 部分中标、部分未中标
            newStatus = StatusEnum.QuoteStatus.PARTIALLY_WON.getValue();
        } else if (wonCount == totalCount) {
            // 所有商品都中标
            newStatus = StatusEnum.QuoteStatus.WON.getValue();
        } else {
            // 所有商品都未中标
            newStatus = StatusEnum.QuoteStatus.LOST.getValue();
        }
            
        // 4. 更新报价单状态
        Quote quote = quoteMapper.selectById(quoteId);
        if (quote != null && !newStatus.equals(quote.getStatus())) {
            quote.setStatus(newStatus);
            quoteMapper.updateById(quote);
            log.info("[更新报价单状态] 报价单 {} 状态已更新: {} -> {}",
                    quoteId,
                    StatusEnum.QuoteStatus.getLabel(quote.getStatus()),
                    StatusEnum.QuoteStatus.getLabel(newStatus));
        }
    }

    /**
     * 更新询价单状态为“评标中”
     * 
     * 业务逻辑：
     * - 当采购方查看报价对比时，说明开始评标
     * - 只有当前状态是“已报价”时，才更新为“评标中”
     */
    private void updateInquiryStatusToEvaluating(Long inquiryId) {
        InquiryOrder inquiry = inquiryOrderMapper.selectById(inquiryId);
        if (inquiry == null) {
            log.warn("[更新询价单状态] 询价单不存在，inquiryId={}", inquiryId);
            return;
        }
        
        // 只有当前状态是“已报价(1)”时，才更新为“评标中(2)”
        if (StatusEnum.InquiryStatus.QUOTED.getValue().equals(inquiry.getStatus())) {
            inquiry.setStatus(StatusEnum.InquiryStatus.EVALUATING.getValue());
            inquiryOrderMapper.updateById(inquiry);
            log.info("[更新询价单状态] 询价单 {} 状态已更新: {} -> {}",
                    inquiry.getInquiryNo(),
                    StatusEnum.InquiryStatus.QUOTED.getLabel(),
                    StatusEnum.InquiryStatus.EVALUATING.getLabel());
        } else {
            log.debug("[更新询价单状态] 询价单 {} 当前状态为 {}，无需更新",
                    inquiry.getInquiryNo(),
                    StatusEnum.InquiryStatus.getLabel(inquiry.getStatus()));
        }
    }

    // ==================== 评标门店分配功能 ====================

    /**
     * 更新报价明细的门店分配（评标时使用）
     * 
     * 业务流程：
     * 1. 验证报价明细是否存在
     * 2. 将门店分配列表转换为JSON格式
     * 3. 保存到 quote_item.store_allocations 字段
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateQuoteItemStoreAllocation(QuoteItemStoreAllocationVO vo) {
        log.info("[评标-更新门店分配] 开始处理，quoteItemId: {}", vo.getQuoteItemId());
        
        // 1. 验证报价明细是否存在
        QuoteItem quoteItem = quoteItemMapper.selectById(vo.getQuoteItemId());
        if (quoteItem == null) {
            throw new BusinessException("QUOTE_ITEM_NOT_FOUND", "报价明细不存在");
        }
        
        // 2. 验证门店分配数据
        if (vo.getStoreAllocations() == null || vo.getStoreAllocations().isEmpty()) {
            throw new BusinessException("STORE_ALLOCATIONS_EMPTY", "门店分配列表不能为空");
        }
        
        // 3. 计算总分配数量和门店总需求
        BigDecimal totalAllocated = vo.getStoreAllocations().stream()
                .map(QuoteItemStoreAllocationVO.StoreAllocation::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        
        BigDecimal totalDemand = vo.getStoreAllocations().stream()
                .map(QuoteItemStoreAllocationVO.StoreAllocation::getDemandQuantity)
                .filter(demand -> demand != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        
        // 4. 验证总分配数量不能超过目标分配量（min(最大供货量, 门店总需求)）
        BigDecimal maxSupplyQuantity = quoteItem.getMaxSupplyQuantity();
        if (maxSupplyQuantity == null || maxSupplyQuantity.compareTo(BigDecimal.ZERO) == 0) {
            throw new BusinessException("MAX_SUPPLY_QUANTITY_ZERO", "最大供货数量为0，无法分配");
        }
        
        // 目标分配量 = min(最大供货量, 门店总需求)
        BigDecimal targetAllocationQuantity = maxSupplyQuantity.min(totalDemand);
        
        // 验证：分配数量不能超过目标分配量
        if (totalAllocated.compareTo(targetAllocationQuantity) > 0) {
            throw new BusinessException("ALLOCATION_QUANTITY_EXCEEDS_LIMIT", 
                    String.format("门店分配总量 %.2f 超过目标分配量 %.2f（最大供货量: %.2f, 门店总需求: %.2f）", 
                            totalAllocated.doubleValue(), targetAllocationQuantity.doubleValue(),
                            maxSupplyQuantity.doubleValue(), totalDemand.doubleValue()));
        }
        
        // 5. 将门店分配列表转换为JSON格式
        String allocationsJson = JSONUtil.toJsonStr(vo.getStoreAllocations());
        
        // 6. 更新报价明细的门店分配字段
        QuoteItem updateItem = new QuoteItem();
        updateItem.setId(vo.getQuoteItemId());
        updateItem.setStoreAllocations(allocationsJson);
        quoteItemMapper.updateById(updateItem);
        
        log.info("[评标-更新门店分配] 成功，quoteItemId: {}, 门店数: {}, 总数量: {}",
                vo.getQuoteItemId(), vo.getStoreAllocations().size(), totalAllocated);
    }

    /**
     * 查询某商品其他供应商已分配的数量（按门店汇总）
     * 
     * @param inquiryItemId 询价单明细ID
     * @param excludeQuoteItemId 排除的报价明细ID（当前供应商）
     * @return Map<门店ID, 已分配数量>
     */
    private Map<Long, BigDecimal> getAlreadyAllocatedQuantity(Long inquiryItemId, Long excludeQuoteItemId) {
        Map<Long, BigDecimal> allocatedByStore = new LinkedHashMap<>();
        
        // 查询同一询价单明细下的所有报价明细（即同一商品的所有供应商报价）
        LambdaQueryWrapper<QuoteItem> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(QuoteItem::getInquiryItemId, inquiryItemId);
        wrapper.ne(QuoteItem::getId, excludeQuoteItemId); // 排除当前供应商
        wrapper.isNotNull(QuoteItem::getStoreAllocations);
        
        List<QuoteItem> otherQuoteItems = quoteItemMapper.selectList(wrapper);
        
        // 解析每个供应商的门店分配信息
        for (QuoteItem item : otherQuoteItems) {
            String storeAllocationsJson = item.getStoreAllocations();
            if (storeAllocationsJson != null && !storeAllocationsJson.isEmpty()) {
                try {
                    List<QuoteItemStoreAllocationVO.StoreAllocation> allocations = 
                            JSONUtil.toList(storeAllocationsJson, QuoteItemStoreAllocationVO.StoreAllocation.class);
                    
                    for (QuoteItemStoreAllocationVO.StoreAllocation allocation : allocations) {
                        Long storeId = allocation.getStoreId();
                        BigDecimal quantity = allocation.getQuantity() != null ? allocation.getQuantity() : BigDecimal.ZERO;
                        
                        // 累加该门店的已分配数量
                        BigDecimal existing = allocatedByStore.getOrDefault(storeId, BigDecimal.ZERO);
                        allocatedByStore.put(storeId, existing.add(quantity));
                    }
                } catch (Exception e) {
                    log.warn("[评标-自动分配] 解析门店分配JSON失败: {}, error: {}", storeAllocationsJson, e.getMessage());
                }
            }
        }
        
        return allocatedByStore;
    }

    /**
     * 自动分配门店需求（按剩余需求比例）
     * 
     * 业务流程：
     * 1. 查询报价明细，获取中标数量和询价单明细ID
     * 2. 通过询价单明细追溯到需求汇总明细，获取所有门店的原始需求
     * 3. 查询该商品其他供应商已分配的数量，计算各门店剩余需求
     * 4. 按剩余需求比例分配到各门店
     * 5. 返回分配结果供前端展示和编辑
     */
    @Override
    public List<QuoteItemStoreAllocationVO.StoreAllocation> autoAllocateStores(Long quoteItemId) {
        log.info("[评标-自动分配] 开始处理，quoteItemId: {}", quoteItemId);
        
        // 1. 查询报价明细
        QuoteItem quoteItem = quoteItemMapper.selectById(quoteItemId);
        if (quoteItem == null) {
            throw new BusinessException("QUOTE_ITEM_NOT_FOUND", "报价明细不存在");
        }
        
        // 2. 查询询价单明细
        InquiryOrderItem inquiryItem = inquiryOrderItemMapper.selectById(quoteItem.getInquiryItemId());
        if (inquiryItem == null) {
            throw new BusinessException("INQUIRY_ITEM_NOT_FOUND", "询价单明细不存在");
        }
        
        // 3. 解析需求汇总明细ID列表
        String aggregateItemIdsJson = inquiryItem.getAggregateItemIds();
        if (aggregateItemIdsJson == null || aggregateItemIdsJson.isEmpty()) {
            throw new BusinessException("NO_AGGREGATE_ITEMS", "该询价单明细未关联需求汇总");
        }
        
        // 4. 收集所有门店的原始需求
        String cleaned = aggregateItemIdsJson.replaceAll("[\\[\\]]", "");
        String[] idArray = cleaned.split(",");
        
        // 收集所有ID
        List<Long> aggregateItemIds = new ArrayList<>();
        for (String idStr : idArray) {
            try {
                aggregateItemIds.add(Long.parseLong(idStr.trim()));
            } catch (NumberFormatException e) {
                log.warn("[评标-自动分配] 解析ID失败: {}", idStr);
            }
        }
        
        // 使用批量查询，一次性获取所有需求汇总明细，避免N+1查询
        List<DemandAggregateItem> allAggregateItems = demandAggregateItemMapper.selectBatchIds(aggregateItemIds);
        
        // 计算总需求
        BigDecimal totalDemand = allAggregateItems.stream()
                .map(DemandAggregateItem::getTotalQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        
        if (totalDemand.compareTo(BigDecimal.ZERO) == 0) {
            throw new BusinessException("TOTAL_DEMAND_ZERO", "总需求为0，无法分配");
        }
        
        // 5. 查询该商品其他供应商已分配的数量
        Map<Long, BigDecimal> allocatedByStore = getAlreadyAllocatedQuantity(quoteItem.getInquiryItemId(), quoteItem.getId());
        log.info("[评标-自动分配] 已分配数量: {}", allocatedByStore);
        
        // 6. 计算各门店剩余需求和总剩余需求
        Map<Long, BigDecimal> remainingDemandByStore = new LinkedHashMap<>();
        BigDecimal totalRemainingDemand = BigDecimal.ZERO;
        
        for (DemandAggregateItem aggregateItem : allAggregateItems) {
            Long storeId = aggregateItem.getStoreId();
            BigDecimal alreadyAllocated = allocatedByStore.getOrDefault(storeId, BigDecimal.ZERO);
            BigDecimal remaining = aggregateItem.getTotalQuantity().subtract(alreadyAllocated);
            if (remaining.compareTo(BigDecimal.ZERO) < 0) {
                remaining = BigDecimal.ZERO; // 防止负数
            }
            remainingDemandByStore.put(storeId, remaining);
            totalRemainingDemand = totalRemainingDemand.add(remaining);
        }
        
        log.info("[评标-自动分配] 剩余需求: {}, 总剩余需求: {}", remainingDemandByStore, totalRemainingDemand);
        
        // 7. 计算目标分配量：取最大供货数量和剩余需求的较小值
        BigDecimal maxSupplyQuantity = quoteItem.getMaxSupplyQuantity();
        if (maxSupplyQuantity == null || maxSupplyQuantity.compareTo(BigDecimal.ZERO) == 0) {
            throw new BusinessException("MAX_SUPPLY_QUANTITY_ZERO", "最大供货数量为0，无法分配");
        }
        
        // 目标分配量 = min(最大供货量, 剩余需求)
        BigDecimal targetAllocationQuantity = maxSupplyQuantity.min(totalRemainingDemand);
        
        BigDecimal allocationRatio = BigDecimal.ZERO;
        if (totalRemainingDemand.compareTo(BigDecimal.ZERO) > 0) {
            allocationRatio = targetAllocationQuantity.divide(totalRemainingDemand, 4, BigDecimal.ROUND_HALF_UP);
        }
        
        log.info("[评标-自动分配] 商品: {}, 总需求: {}, 剩余需求: {}, 最大供货量: {}, 目标分配量: {}, 分配比例: {}",
                quoteItem.getProductName(), totalDemand, totalRemainingDemand, maxSupplyQuantity, targetAllocationQuantity, allocationRatio);
        
        // 8. 按门店ID合并相同门店的需求（保留原始需求，显示给用户）
        Map<Long, QuoteItemStoreAllocationVO.StoreAllocation> storeAllocationMap = new LinkedHashMap<>();
        
        for (DemandAggregateItem aggregateItem : allAggregateItems) {
            Long storeId = aggregateItem.getStoreId();
            
            if (storeAllocationMap.containsKey(storeId)) {
                // 已存在该门店，累加数量
                QuoteItemStoreAllocationVO.StoreAllocation existing = storeAllocationMap.get(storeId);
                existing.setDemandQuantity(existing.getDemandQuantity().add(aggregateItem.getTotalQuantity()));
            } else {
                // 新建门店记录
                QuoteItemStoreAllocationVO.StoreAllocation allocation = new QuoteItemStoreAllocationVO.StoreAllocation();
                allocation.setStoreId(storeId);
                allocation.setStoreName(aggregateItem.getStoreName());
                allocation.setDemandQuantity(aggregateItem.getTotalQuantity());
                allocation.setQuantity(BigDecimal.ZERO); // 先设为0，后续计算
                storeAllocationMap.put(storeId, allocation);
            }
        }
        
        // 9. 按剩余需求比例分配到各门店
        List<QuoteItemStoreAllocationVO.StoreAllocation> mergedAllocations = new ArrayList<>(storeAllocationMap.values());
        BigDecimal allocatedTotal = BigDecimal.ZERO;
        
        for (int i = 0; i < mergedAllocations.size(); i++) {
            QuoteItemStoreAllocationVO.StoreAllocation allocation = mergedAllocations.get(i);
            
            // 获取该门店的剩余需求
            BigDecimal remainingDemand = remainingDemandByStore.getOrDefault(allocation.getStoreId(), BigDecimal.ZERO);
            
            // 按剩余需求比例计算该门店的分配数量
            BigDecimal allocatedQuantity;
            if (remainingDemand.compareTo(BigDecimal.ZERO) == 0) {
                // 该门店需求已被其他供应商满足，分配0
                allocatedQuantity = BigDecimal.ZERO;
            } else if (i == mergedAllocations.size() - 1) {
                // 最后一个门店：使用剩余数量，避免精度误差
                allocatedQuantity = targetAllocationQuantity.subtract(allocatedTotal);
            } else {
                // 其他门店：按剩余需求比例计算
                allocatedQuantity = remainingDemand
                        .multiply(allocationRatio)
                        .setScale(2, BigDecimal.ROUND_HALF_UP);
                allocatedTotal = allocatedTotal.add(allocatedQuantity);
            }
            
            allocation.setQuantity(allocatedQuantity);
            
            log.debug("[评标-自动分配] 门店: {}, 要货数量: {}, 剩余需求: {}, 分配数量: {}",
                    allocation.getStoreName(), allocation.getDemandQuantity(), remainingDemand, allocatedQuantity);
        }
        
        log.info("[评标-自动分配] 完成，quoteItemId: {}, 门店数: {}", quoteItemId, mergedAllocations.size());
        return mergedAllocations;
    }

    // ==================== 直接发起供应商询价 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void directCreate(List<Long> productIds, Map<Long, BigDecimal> productQuantities,
                             List<Long> supplierIds, LocalDateTime deadline,
                             Integer validDays, String supplyRequirement) {
        if (productIds == null || productIds.isEmpty()) {
            throw new BusinessException("PARAM_MISSING", "商品列表不能为空");
        }
        if (supplierIds == null || supplierIds.isEmpty()) {
            throw new BusinessException("PARAM_MISSING", "供应商列表不能为空");
        }
        if (validDays != null && (validDays < 1 || validDays > 365)) {
            throw new BusinessException("PARAM_INVALID", "有效天数必须在 1~365 之间");
        }
        if (deadline == null || !deadline.isAfter(LocalDateTime.now())) {
            throw new BusinessException("PARAM_INVALID", "截止时间必须晚于当前时间");
        }
        log.info("[直接发起询价] 开始，商品数: {}, 供应商数: {}, validDays: {}", productIds.size(), supplierIds.size(), validDays);

        Map<Long, Product> productMap = productMapper.selectBatchIds(productIds).stream()
                .collect(Collectors.toMap(Product::getId, p -> p, (a, b) -> a));
        List<Long> missingProductIds = productIds.stream()
                .filter(id -> !productMap.containsKey(id)).distinct().collect(Collectors.toList());
        if (!missingProductIds.isEmpty()) {
            throw new BusinessException("PARAM_INVALID", "商品不存在: " + missingProductIds);
        }
        Map<Long, Supplier> supplierMap = supplierMapper.selectBatchIds(supplierIds).stream()
                .collect(Collectors.toMap(Supplier::getId, s -> s, (a, b) -> a));
        List<Long> missingSupplierIds = supplierIds.stream()
                .filter(id -> !supplierMap.containsKey(id)).distinct().collect(Collectors.toList());
        if (!missingSupplierIds.isEmpty()) {
            throw new BusinessException("PARAM_INVALID", "供应商不存在: " + missingSupplierIds);
        }

        InquiryOrder inquiryOrder = new InquiryOrder();
        inquiryOrder.setInquiryNo("INQ" + IdUtil.fastSimpleUUID().substring(0, 16).toUpperCase());
        inquiryOrder.setAggregateId(null);
        inquiryOrder.setDeadline(deadline);
        inquiryOrder.setValidDays(validDays != null ? validDays : 7);
        inquiryOrder.setSupplyRequirement(supplyRequirement);
        inquiryOrder.setInquiryMode(InquiryModeEnum.DIRECT.getCode());
        inquiryOrder.setStatus(StatusEnum.InquiryStatus.PENDING_QUOTE.getValue());
        inquiryOrderMapper.insert(inquiryOrder);
        log.info("[直接发起询价] 已创建询价单，ID: {}, 单号: {}", inquiryOrder.getId(), inquiryOrder.getInquiryNo());

        List<ProductSupplierBinding> bindings = productSupplierBindingMapper.selectList(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .in(ProductSupplierBinding::getProductId, productIds)
                        .in(ProductSupplierBinding::getSupplierId, supplierIds)
                        .eq(ProductSupplierBinding::getStatus, 0));
        Map<Long, Set<Long>> boundSupplierIdsByProduct = bindings.stream()
                .collect(Collectors.groupingBy(
                        ProductSupplierBinding::getProductId,
                        Collectors.mapping(ProductSupplierBinding::getSupplierId, Collectors.toSet())));

        Map<Long, Long> quoteIdBySupplier = quoteMapper.selectByInquiryId(inquiryOrder.getId()).stream()
                .filter(q -> q.getSupplierId() != null)
                .collect(Collectors.toMap(QuoteDTO::getSupplierId, QuoteDTO::getId, (a, b) -> a));

        int quoteItemCount = 0;
        List<String> noBindingProducts = new ArrayList<>();
        for (Long productId : productIds) {
            Product product = productMap.get(productId);
            if (product == null) {
                log.warn("[直接发起询价] 商品 {} 已被并发删除，跳过", productId);
                continue;
            }

            BigDecimal demandQuantity = productQuantities == null ? null : productQuantities.get(productId);
            if (demandQuantity == null || demandQuantity.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException("PARAM_INVALID",
                        "商品「" + product.getProductName() + "」的要货数量必须大于 0");
            }

            InquiryOrderItem inquiryItem = new InquiryOrderItem();
            inquiryItem.setInquiryId(inquiryOrder.getId());
            inquiryItem.setAggregateItemIds(null);
            inquiryItem.setProductId(product.getId());
            inquiryItem.setProductName(product.getProductName());
            inquiryItem.setProductCode(product.getProductCode());
            inquiryItem.setSpecification(product.getSpecification());
            inquiryItem.setUnit(product.getUnit());
            inquiryItem.setQuantity(demandQuantity);
            inquiryOrderItemMapper.insert(inquiryItem);

            Set<Long> boundSupplierIds = boundSupplierIdsByProduct.getOrDefault(productId, Collections.emptySet());
            if (boundSupplierIds.isEmpty()) {
                noBindingProducts.add(product.getProductName());
                continue;
            }

            for (Long supplierId : boundSupplierIds) {
                Long quoteId = quoteIdBySupplier.get(supplierId);
                if (quoteId == null) {
                    Supplier supplier = supplierMap.get(supplierId);
                    String supplierName = supplier != null ? supplier.getSupplierName() : "供应商" + supplierId;

                    Quote quote = new Quote();
                    quote.setInquiryId(inquiryOrder.getId());
                    quote.setSupplierId(supplierId);
                    quote.setSupplierName(supplierName);
                    quote.setStatus(StatusEnum.QuoteStatus.PENDING_QUOTE.getValue());
                    quoteMapper.insert(quote);
                    quoteId = quote.getId();
                    quoteIdBySupplier.put(supplierId, quoteId);

                    sysNotificationService.notifyInquiryInvite(supplierId, inquiryOrder.getInquiryNo());
                }

                QuoteItem quoteItem = new QuoteItem();
                quoteItem.setQuoteId(quoteId);
                quoteItem.setInquiryItemId(inquiryItem.getId());
                quoteItem.setProductId(product.getId());
                quoteItem.setProductName(product.getProductName());
                quoteItem.setProductCode(product.getProductCode());
                quoteItem.setSpecification(product.getSpecification());
                quoteItem.setUnit(product.getUnit());
                quoteItem.setQuantity(demandQuantity);
                quoteItemMapper.insert(quoteItem);
                quoteItemCount++;
            }
        }

        if (quoteItemCount == 0) {
            throw new BusinessException("PARAM_INVALID",
                    "所选商品与供应商之间没有有效绑定关系，未生成任何报价单，请先维护商品-供应商绑定");
        }
        if (!noBindingProducts.isEmpty()) {
            log.warn("[直接发起询价] 以下商品与所选供应商无有效绑定，未生成报价明细: {}", noBindingProducts);
        }
        log.info("[直接发起询价] 完成，询价单ID: {}, 商品数: {}, 供应商数: {}, 报价明细数: {}",
                inquiryOrder.getId(), productIds.size(), supplierIds.size(), quoteItemCount);
    }

    /**
     * 查询报价明细对应商品的待分配要货汇总明细，按门店合并数量
     * 数据来源包含询价单明细已关联的要货汇总记录，以及同商品当前仍待询价的记录，可按创建日期过滤
     *
     * @param quoteItemId 报价明细ID
     * @param startDate   要货记录创建日期起（yyyy-MM-dd），可为空
     * @param endDate     要货记录创建日期止（yyyy-MM-dd），可为空
     * @return 按门店合并后的要货汇总明细列表
     */
    @Override
    public List<DemandAggregateItem> getDemandItemsForAllocation(Long quoteItemId, String startDate, String endDate) {
        log.info("[查询商品要货汇总] quoteItemId: {}, startDate: {}, endDate: {}", quoteItemId, startDate, endDate);

        QuoteItem quoteItem = quoteItemMapper.selectById(quoteItemId);
        if (quoteItem == null) {
            throw new BusinessException("RESOURCE_NOT_FOUND", "报价明细不存在");
        }
        Long productId = quoteItem.getProductId();
        Long inquiryItemId = quoteItem.getInquiryItemId();

        Set<Long> existingDemandIds = new HashSet<>();
        if (inquiryItemId != null) {
            InquiryOrderItem inquiryItem = inquiryOrderItemMapper.selectById(inquiryItemId);
            if (inquiryItem != null && inquiryItem.getAggregateItemIds() != null && !inquiryItem.getAggregateItemIds().isEmpty()) {
                String cleaned = inquiryItem.getAggregateItemIds().replaceAll("[\\[\\]\\s]", "");
                for (String idStr : cleaned.split(",")) {
                    try {
                        existingDemandIds.add(Long.parseLong(idStr.trim()));
                    } catch (NumberFormatException e) {
                        log.warn("[查询商品要货汇总] 解析ID失败: {}", idStr);
                    }
                }
            }
        }

        Set<Long> allIds = new HashSet<>();
        LambdaQueryWrapper<DemandAggregateItem> wrapper = new LambdaQueryWrapper<DemandAggregateItem>()
                .eq(DemandAggregateItem::getProductId, productId)
                .eq(DemandAggregateItem::getInquiryStatus, StatusEnum.DemandAggregateStatus.PENDING.getValue());

        String filterStartStr = null;
        String filterEndStr = null;
        if (startDate != null && !startDate.isEmpty()) {
            filterStartStr = startDate + " 00:00:00";
        }
        if (endDate != null && !endDate.isEmpty()) {
            filterEndStr = endDate + " 23:59:59";
        }
        if (filterStartStr != null) {
            wrapper.ge(DemandAggregateItem::getCreateTime, filterStartStr);
        }
        if (filterEndStr != null) {
            wrapper.le(DemandAggregateItem::getCreateTime, filterEndStr);
        }

        for (DemandAggregateItem item : demandAggregateItemMapper.selectList(wrapper)) {
            allIds.add(item.getId());
        }

        if (filterStartStr != null || filterEndStr != null) {
            Map<Long, DemandAggregateItem> existingItemMap = existingDemandIds.isEmpty()
                    ? Collections.emptyMap()
                    : demandAggregateItemMapper.selectBatchIds(existingDemandIds).stream()
                            .collect(Collectors.toMap(DemandAggregateItem::getId, i -> i, (a, b) -> a));
            for (Long id : existingDemandIds) {
                DemandAggregateItem item = existingItemMap.get(id);
                if (item != null && item.getCreateTime() != null) {
                    String createTimeStr = item.getCreateTime().format(DATE_TIME_FORMATTER);
                    if ((filterStartStr == null || createTimeStr.compareTo(filterStartStr) >= 0)
                            && (filterEndStr == null || createTimeStr.compareTo(filterEndStr) <= 0)) {
                        allIds.add(id);
                    }
                }
            }
        } else {
            allIds.addAll(existingDemandIds);
        }

        if (allIds.isEmpty()) {
            return new ArrayList<>();
        }

        List<DemandAggregateItem> allItems = demandAggregateItemMapper.selectBatchIds(allIds);

        Map<Long, DemandAggregateItem> mergedByStore = new LinkedHashMap<>();
        for (DemandAggregateItem item : allItems) {
            Long storeId = item.getStoreId();
            if (storeId == null) continue;
            DemandAggregateItem existing = mergedByStore.get(storeId);
            if (existing == null) {
                DemandAggregateItem merged = new DemandAggregateItem();
                merged.setStoreId(storeId);
                merged.setStoreName(item.getStoreName());
                merged.setProductId(item.getProductId());
                merged.setProductName(item.getProductName());
                merged.setProductCode(item.getProductCode());
                merged.setSpecification(item.getSpecification());
                merged.setUnit(item.getUnit());
                merged.setTotalQuantity(item.getTotalQuantity() != null ? item.getTotalQuantity() : BigDecimal.ZERO);
                merged.setInquiryStatus(item.getInquiryStatus());
                merged.setDemandItemIds(new ArrayList<>());
                merged.getDemandItemIds().add(item.getId());
                mergedByStore.put(storeId, merged);
            } else {
                BigDecimal addQty = item.getTotalQuantity() != null ? item.getTotalQuantity() : BigDecimal.ZERO;
                existing.setTotalQuantity(existing.getTotalQuantity().add(addQty));
                existing.getDemandItemIds().add(item.getId());
            }
        }

        return new ArrayList<>(mergedByStore.values());
    }

    // ==================== 采购价 / 实际供货量 ====================

    /**
     * 更新报价明细的采购价，采购价须大于 0
     *
     * @param quoteItemId   报价明细ID
     * @param purchasePrice 采购单价（元）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateQuoteItemPurchasePrice(Long quoteItemId, BigDecimal purchasePrice) {
        log.info("[更新采购价] quoteItemId: {}, purchasePrice: {}", quoteItemId, purchasePrice);
        if (quoteItemId == null || purchasePrice == null) {
            throw new BusinessException("PARAM_MISSING", "报价明细ID与采购价不能为空");
        }
        if (purchasePrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("PARAM_INVALID", "采购价必须大于0");
        }
        int affected = quoteItemMapper.update(null,
                new LambdaUpdateWrapper<QuoteItem>()
                        .set(QuoteItem::getPurchasePrice, purchasePrice)
                        .eq(QuoteItem::getId, quoteItemId));
        if (affected == 0) {
            throw new BusinessException("RESOURCE_NOT_FOUND", "报价明细不存在");
        }
    }

    /**
     * 更新报价明细的实际供货量，允许为 0 但不能为负
     *
     * @param quoteItemId          报价明细ID
     * @param actualSupplyQuantity 实际可供货数量
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateQuoteItemActualSupplyQuantity(Long quoteItemId, BigDecimal actualSupplyQuantity) {
        log.info("[更新实际供货量] quoteItemId: {}, actualSupplyQuantity: {}", quoteItemId, actualSupplyQuantity);
        if (quoteItemId == null || actualSupplyQuantity == null) {
            throw new BusinessException("PARAM_MISSING", "报价明细ID与实际供货量不能为空");
        }
        if (actualSupplyQuantity.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("PARAM_INVALID", "实际供货量不能为负数");
        }
        int affected = quoteItemMapper.update(null,
                new LambdaUpdateWrapper<QuoteItem>()
                        .set(QuoteItem::getActualSupplyQuantity, actualSupplyQuantity)
                        .eq(QuoteItem::getId, quoteItemId));
        if (affected == 0) {
            throw new BusinessException("RESOURCE_NOT_FOUND", "报价明细不存在");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateQuoteItemPurchasePrices(Map<Long, BigDecimal> purchasePrices) {
        if (purchasePrices == null || purchasePrices.isEmpty()) {
            return;
        }
        purchasePrices.forEach(this::updateQuoteItemPurchasePrice);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateQuoteItemActualSupplyQuantities(Map<Long, BigDecimal> quantities) {
        if (quantities == null || quantities.isEmpty()) {
            return;
        }
        quantities.forEach(this::updateQuoteItemActualSupplyQuantity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void manualSetQuoteItemPrice(Long inquiryId, Long supplierId, Long productId,
                                        BigDecimal unitPrice, BigDecimal actualSupplyQuantity) {
        log.info("[采购员设定采购价] inquiryId: {}, supplierId: {}, productId: {}, unitPrice: {}, actualSupplyQuantity: {}",
                inquiryId, supplierId, productId, unitPrice, actualSupplyQuantity);

        if (unitPrice == null || unitPrice.compareTo(new BigDecimal("0.01")) < 0) {
            throw new BusinessException("PARAM_INVALID", "采购单价必须大于等于 0.01 元");
        }

        Quote quote = quoteMapper.selectOne(
                new LambdaQueryWrapper<Quote>()
                        .eq(Quote::getInquiryId, inquiryId)
                        .eq(Quote::getSupplierId, supplierId)
                        .eq(Quote::getDeleted, 0));
        if (quote == null) {
            InquiryOrder inquiry = inquiryOrderMapper.selectById(inquiryId);
            if (inquiry == null) throw new BusinessException("RESOURCE_NOT_FOUND", "询价单不存在");
            Supplier supplier = supplierMapper.selectById(supplierId);
            if (supplier == null) throw new BusinessException("RESOURCE_NOT_FOUND", "供应商不存在");

            quote = new Quote();
            quote.setInquiryId(inquiryId);
            quote.setSupplierId(supplierId);
            quote.setSupplierName(supplier.getSupplierName());
            quote.setStatus(StatusEnum.QuoteStatus.PENDING_QUOTE.getValue());
            quoteMapper.insert(quote);
            log.info("[采购员设定采购价] 创建报价单: quoteId={}", quote.getId());
        }

        QuoteItem quoteItem = quoteItemMapper.selectOne(
                new LambdaQueryWrapper<QuoteItem>()
                        .eq(QuoteItem::getQuoteId, quote.getId())
                        .eq(QuoteItem::getProductId, productId)
                        .eq(QuoteItem::getDeleted, 0));
        if (quoteItem == null) {
            InquiryOrderItem inquiryItem = inquiryOrderItemMapper.selectOne(
                    new LambdaQueryWrapper<InquiryOrderItem>()
                            .eq(InquiryOrderItem::getInquiryId, inquiryId)
                            .eq(InquiryOrderItem::getProductId, productId)
                            .eq(InquiryOrderItem::getDeleted, 0));
            if (inquiryItem == null) throw new BusinessException("RESOURCE_NOT_FOUND", "询价明细不存在");

            quoteItem = new QuoteItem();
            quoteItem.setQuoteId(quote.getId());
            quoteItem.setInquiryItemId(inquiryItem.getId());
            quoteItem.setProductId(productId);
            quoteItem.setProductName(inquiryItem.getProductName());
            quoteItem.setProductCode(inquiryItem.getProductCode());
            quoteItem.setSpecification(inquiryItem.getSpecification());
            quoteItem.setUnit(inquiryItem.getUnit());
            quoteItem.setQuantity(inquiryItem.getQuantity());
            quoteItemMapper.insert(quoteItem);
            log.info("[采购员设定采购价] 创建报价明细: quoteItemId={}", quoteItem.getId());
        }

        QuoteItem updateItem = new QuoteItem();
        updateItem.setId(quoteItem.getId());
        updateItem.setUnitPrice(unitPrice);
        updateItem.setActualSupplyQuantity(actualSupplyQuantity);
        updateItem.setMaxSupplyQuantity(actualSupplyQuantity);
        updateItem.setSubtotal(unitPrice.multiply(actualSupplyQuantity));
        quoteItemMapper.updateById(updateItem);

        log.info("[采购员设定采购价] 完成: quoteItemId={}, unitPrice={}, actualSupplyQuantity={}",
                quoteItem.getId(), unitPrice, actualSupplyQuantity);
    }

    // ==================== 多维比价报告 ====================

    /**
     * 生成询价单的多维比价报告
     * 汇总各供应商报价与历史采购价，计算商品均价、最低/最高价、价格偏差与综合评分（价格 50%、履约 30%、交期 20%），
     * 标记价格异常与无效报价，并按评分排名
     *
     * @param inquiryId 询价单ID
     * @return 比价报告；询价单无报价时返回空报告
     */
    @Override
    public QuoteComparisonReportDTO getQuoteComparisonReport(Long inquiryId) {
        log.info("[多维比价报告] 开始生成，询价单ID: {}", inquiryId);

        InquiryOrder inquiryOrder = inquiryOrderMapper.selectById(inquiryId);
        if (inquiryOrder == null) {
            throw new BusinessException("RESOURCE_NOT_FOUND", "询价单不存在");
        }

        List<QuoteDTO> quotes = quoteMapper.selectByInquiryId(inquiryId);
        if (quotes.isEmpty()) {
            return QuoteComparisonReportDTO.builder()
                    .inquiryId(inquiryId)
                    .inquiryNo(inquiryOrder.getInquiryNo())
                    .supplierCount(0)
                    .abnormalWarnings(Collections.emptyList())
                    .supplierRows(Collections.emptyList())
                    .productMatrix(Collections.emptyList())
                    .build();
        }

        List<Long> supplierIds = quotes.stream()
                .map(QuoteDTO::getSupplierId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, Supplier> supplierMap = supplierIds.isEmpty() ? Collections.emptyMap()
                : supplierMapper.selectBatchIds(supplierIds).stream()
                        .collect(Collectors.toMap(Supplier::getId, s -> s));

        Set<Long> productIds = quotes.stream()
                .filter(q -> q.getItems() != null)
                .flatMap(q -> q.getItems().stream())
                .map(item -> item.getProductId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, ProductPriceHistoryDTO> priceHistoryMap = buildPriceHistoryMap(new ArrayList<>(productIds));

        Map<Long, Map<Long, BigDecimal>> productSupplierPriceMap = new HashMap<>();
        Map<Long, Map<Long, BigDecimal>> productSupplierAllPriceMap = new HashMap<>();
        for (QuoteDTO quote : quotes) {
            if (quote.getItems() == null) continue;
            for (var item : quote.getItems()) {
                if (item.getProductId() == null || item.getUnitPrice() == null) continue;
                productSupplierAllPriceMap
                        .computeIfAbsent(item.getProductId(), k -> new HashMap<>())
                        .put(quote.getSupplierId(), item.getUnitPrice());
                if (!isValidPrice(item.getUnitPrice())) continue;
                productSupplierPriceMap
                        .computeIfAbsent(item.getProductId(), k -> new HashMap<>())
                        .put(quote.getSupplierId(), item.getUnitPrice());
            }
        }

        Map<Long, BigDecimal> productAvgMap = new HashMap<>();
        Map<Long, BigDecimal> productMinMap = new HashMap<>();
        Map<Long, BigDecimal> productMaxMap = new HashMap<>();
        for (Map.Entry<Long, Map<Long, BigDecimal>> e : productSupplierPriceMap.entrySet()) {
            Collection<BigDecimal> prices = e.getValue().values();
            BigDecimal sum = prices.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal avg = sum.divide(BigDecimal.valueOf(prices.size()), 4, RoundingMode.HALF_UP);
            productAvgMap.put(e.getKey(), avg);
            productMinMap.put(e.getKey(), prices.stream().min(BigDecimal::compareTo).orElse(BigDecimal.ZERO));
            productMaxMap.put(e.getKey(), prices.stream().max(BigDecimal::compareTo).orElse(BigDecimal.ZERO));
        }

        List<QuoteDTO> validQuotes = quotes.stream()
                .filter(q -> isValidPrice(q.getTotalAmount()))
                .collect(Collectors.toList());
        BigDecimal totalAmountSum = validQuotes.stream()
                .map(QuoteDTO::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal avgTotalAmount = validQuotes.isEmpty() ? BigDecimal.ZERO
                : totalAmountSum.divide(BigDecimal.valueOf(validQuotes.size()), 4, RoundingMode.HALF_UP);

        List<Integer> supplyCycleDays = quotes.stream()
                .map(q -> parseCycleDays(q.getSupplyCycle()))
                .filter(d -> d > 0)
                .collect(Collectors.toList());
        int minCycle = supplyCycleDays.isEmpty() ? 1 : supplyCycleDays.stream().min(Integer::compareTo).orElse(1);
        int maxCycle = supplyCycleDays.isEmpty() ? 1 : supplyCycleDays.stream().max(Integer::compareTo).orElse(1);

        List<String> abnormalWarnings = new ArrayList<>();
        List<QuoteComparisonReportDTO.SupplierQuoteRow> supplierRows = new ArrayList<>();

        BigDecimal minTotalAmount = validQuotes.stream()
                .map(QuoteDTO::getTotalAmount)
                .min(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
        BigDecimal maxTotalAmount = validQuotes.stream()
                .map(QuoteDTO::getTotalAmount)
                .max(BigDecimal::compareTo).orElse(BigDecimal.ZERO);

        for (QuoteDTO quote : quotes) {
            Supplier supplier = supplierMap.get(quote.getSupplierId());

            BigDecimal totalAmt = quote.getTotalAmount() != null ? quote.getTotalAmount() : BigDecimal.ZERO;
            boolean quoteValid = isValidPrice(totalAmt);
            String abnormalRemark = null;

            BigDecimal deviation;
            boolean priceAbnormal;
            if (!quoteValid) {
                deviation = BigDecimal.ZERO;
                priceAbnormal = true;
                abnormalRemark = "数据异常，需人工核实（报价金额≤0）";
                abnormalWarnings.add(String.format("供应商[%s]报价金额为 %s，数据异常，已置底，需人工核实",
                        quote.getSupplierName(), totalAmt.toPlainString()));
            } else {
                deviation = avgTotalAmount.compareTo(BigDecimal.ZERO) == 0 ? BigDecimal.ZERO
                        : totalAmt.subtract(avgTotalAmount)
                                .divide(avgTotalAmount, 4, RoundingMode.HALF_UP)
                                .multiply(BigDecimal.valueOf(100));
                priceAbnormal = deviation.abs().compareTo(BigDecimal.valueOf(20)) > 0;
                if (priceAbnormal) {
                    abnormalWarnings.add(String.format("供应商[%s]报价偏离均值 %.1f%%，请关注",
                            quote.getSupplierName(), deviation.doubleValue()));
                }
            }

            BigDecimal priceScore;
            if (!quoteValid || validQuotes.isEmpty()) {
                priceScore = BigDecimal.ZERO;
            } else if (maxTotalAmount.compareTo(minTotalAmount) == 0) {
                priceScore = BigDecimal.valueOf(100);
            } else {
                priceScore = maxTotalAmount.subtract(totalAmt)
                        .divide(maxTotalAmount.subtract(minTotalAmount), 4, RoundingMode.HALF_UP)
                        .multiply(BigDecimal.valueOf(100));
            }

            BigDecimal perfScore = supplier != null && supplier.getPerformanceScore() != null
                    ? supplier.getPerformanceScore().multiply(BigDecimal.valueOf(20))
                    : BigDecimal.valueOf(60);

            int cycleDays = parseCycleDays(quote.getSupplyCycle());
            BigDecimal cycleScore;
            if (cycleDays <= 0) {
                cycleScore = BigDecimal.valueOf(NEUTRAL_CYCLE_SCORE);
                log.warn("[多维比价报告] 供应商[{}]交期无法解析: {}, 交期得分按中性分 60 计算",
                        quote.getSupplierName(), quote.getSupplyCycle());
            } else if (maxCycle == minCycle) {
                cycleScore = BigDecimal.valueOf(100);
            } else {
                cycleScore = BigDecimal.valueOf((double) (maxCycle - cycleDays) / (maxCycle - minCycle) * 100);
            }

            BigDecimal comprehensiveScore = !quoteValid ? BigDecimal.ZERO
                    : priceScore.multiply(WEIGHT_PRICE)
                            .add(perfScore.multiply(WEIGHT_PERFORMANCE))
                            .add(cycleScore.multiply(WEIGHT_CYCLE))
                            .setScale(2, RoundingMode.HALF_UP);

            List<QuoteComparisonReportDTO.ProductQuoteRow> productRows = new ArrayList<>();
            if (quote.getItems() != null) {
                for (var item : quote.getItems()) {
                    ProductPriceHistoryDTO ph = item.getProductId() != null
                            ? priceHistoryMap.get(item.getProductId()) : null;
                    BigDecimal avgP = item.getProductId() != null ? productAvgMap.get(item.getProductId()) : null;
                    BigDecimal minP = item.getProductId() != null ? productMinMap.get(item.getProductId()) : null;
                    BigDecimal maxP = item.getProductId() != null ? productMaxMap.get(item.getProductId()) : null;
                    boolean itemValid = isValidPrice(item.getUnitPrice());
                    BigDecimal devPct = (itemValid && avgP != null && avgP.compareTo(BigDecimal.ZERO) != 0)
                            ? item.getUnitPrice().subtract(avgP).divide(avgP, 4, RoundingMode.HALF_UP)
                                    .multiply(BigDecimal.valueOf(100))
                            : BigDecimal.ZERO;

                    productRows.add(QuoteComparisonReportDTO.ProductQuoteRow.builder()
                            .productId(item.getProductId())
                            .productName(item.getProductName())
                            .specification(item.getSpecification())
                            .unit(item.getUnit())
                            .unitPrice(item.getUnitPrice())
                            .quantity(item.getQuantity())
                            .subtotal(item.getSubtotal())
                            .maxSupplyQuantity(item.getMaxSupplyQuantity())
                            .actualSupplyQuantity(item.getActualSupplyQuantity() != null
                                    ? item.getActualSupplyQuantity() : item.getMaxSupplyQuantity())
                            .avgPrice(avgP)
                            .minPrice(minP)
                            .maxPrice(maxP)
                            .deviationPct(devPct)
                            .isLowestPrice(itemValid && minP != null
                                    && item.getUnitPrice().compareTo(minP) == 0)
                            .priceAbnormal(!itemValid)
                            .abnormalRemark(itemValid ? null : "数据异常，需人工核实（单价≤0）")
                            .historicalLowestPrice(ph != null ? ph.getHistoricalLowestPrice() : null)
                            .lastPurchasePrice(ph != null ? ph.getLastPurchasePrice() : null)
                            .avgPriceLastSixMonths(ph != null ? ph.getAvgPriceLastSixMonths() : null)
                            .build());
                }
            }

            supplierRows.add(QuoteComparisonReportDTO.SupplierQuoteRow.builder()
                    .quoteId(quote.getId())
                    .supplierId(quote.getSupplierId())
                    .supplierName(quote.getSupplierName())
                    .supplierLevel(supplier != null ? supplier.getLevel() : null)
                    .performanceScore(supplier != null ? supplier.getPerformanceScore() : null)
                    .winRate(supplier != null ? supplier.getWinRate() : null)
                    .winCount(supplier != null ? supplier.getWinCount() : null)
                    .totalAmount(totalAmt)
                    .supplyCycle(quote.getSupplyCycle())
                    .deliveryMode(quote.getDeliveryMode())
                    .afterSaleDesc(quote.getAfterSaleDesc())
                    .status(quote.getStatus())
                    .comprehensiveScore(comprehensiveScore)
                    .priceDeviationPct(deviation.setScale(2, RoundingMode.HALF_UP))
                    .priceAbnormal(priceAbnormal)
                    .quoteValid(quoteValid)
                    .abnormalRemark(abnormalRemark)
                    .productRows(productRows)
                    .build());
        }

        supplierRows.sort((a, b) -> {
            boolean aValid = Boolean.TRUE.equals(a.getQuoteValid());
            boolean bValid = Boolean.TRUE.equals(b.getQuoteValid());
            if (aValid != bValid) {
                return aValid ? -1 : 1;
            }
            return b.getComprehensiveScore().compareTo(a.getComprehensiveScore());
        });
        for (int i = 0; i < supplierRows.size(); i++) {
            supplierRows.get(i).setRank(i + 1);
        }

        List<QuoteComparisonReportDTO.ProductCompareMatrix> productMatrix = new ArrayList<>();
        for (Long pid : productIds) {
            String productName = null, specification = null, unit = null;
            outer:
            for (QuoteDTO q : quotes) {
                if (q.getItems() == null) continue;
                for (var item : q.getItems()) {
                    if (pid.equals(item.getProductId())) {
                        productName = item.getProductName();
                        specification = item.getSpecification();
                        unit = item.getUnit();
                        break outer;
                    }
                }
            }

            List<QuoteComparisonReportDTO.SupplierPriceCell> cells = new ArrayList<>();
            Map<Long, BigDecimal> spMap = productSupplierAllPriceMap.getOrDefault(pid, Collections.emptyMap());
            BigDecimal minP = productMinMap.get(pid);
            BigDecimal avgP = productAvgMap.get(pid);

            for (QuoteDTO q : quotes) {
                BigDecimal sp = spMap.get(q.getSupplierId());
                if (sp == null) continue;
                boolean spValid = isValidPrice(sp);
                boolean cellAbnormal = !spValid || ((avgP != null && avgP.compareTo(BigDecimal.ZERO) != 0)
                        && sp.subtract(avgP).abs().divide(avgP, 4, RoundingMode.HALF_UP)
                                .compareTo(BigDecimal.valueOf(0.2)) > 0);
                cells.add(QuoteComparisonReportDTO.SupplierPriceCell.builder()
                        .supplierId(q.getSupplierId())
                        .supplierName(q.getSupplierName())
                        .unitPrice(sp)
                        .isLowestPrice(spValid && minP != null && sp.compareTo(minP) == 0)
                        .priceAbnormal(cellAbnormal)
                        .abnormalRemark(spValid ? null : "数据异常，需人工核实（单价≤0）")
                        .build());
            }

            ProductPriceHistoryDTO ph = priceHistoryMap.get(pid);
            productMatrix.add(QuoteComparisonReportDTO.ProductCompareMatrix.builder()
                    .productId(pid)
                    .productName(productName)
                    .specification(specification)
                    .unit(unit)
                    .avgPrice(productAvgMap.get(pid))
                    .minPrice(productMinMap.get(pid))
                    .maxPrice(productMaxMap.get(pid))
                    .historicalLowestPrice(ph != null ? ph.getHistoricalLowestPrice() : null)
                    .lastPurchasePrice(ph != null ? ph.getLastPurchasePrice() : null)
                    .avgPriceLastSixMonths(ph != null ? ph.getAvgPriceLastSixMonths() : null)
                    .supplierPrices(cells)
                    .build());
        }

        log.info("[多维比价报告] 生成完成，供应商数: {}, 异常告警数: {}", supplierRows.size(), abnormalWarnings.size());

        return QuoteComparisonReportDTO.builder()
                .inquiryId(inquiryId)
                .inquiryNo(inquiryOrder.getInquiryNo())
                .supplierCount(supplierRows.size())
                .abnormalWarnings(abnormalWarnings)
                .supplierRows(supplierRows)
                .productMatrix(productMatrix)
                .build();
    }

    /**
     * 查询商品的历史成交价格参考，含上次采购价、历史高低价、近 6 个月均价与分页成交记录
     *
     * @param productId 商品ID
     * @param page      页码，从 1 开始
     * @param size      每页记录数，最大 100
     * @return 商品历史价格信息
     */
    @Override
    public ProductPriceHistoryDTO getProductPriceHistory(Long productId, int page, int size) {
        log.info("[历史价格参考] 查询商品ID: {}, page={}, size={}", productId, page, size);
        return buildProductPriceHistory(productId, page, size);
    }

    /**
     * 汇总商品历史价格统计并分页查询成交记录
     * 翻页偏移超过上限时直接报错，避免深分页
     */
    private ProductPriceHistoryDTO buildProductPriceHistory(Long productId, int page, int size) {
        Map<Long, ProductPriceHistoryDTO> stats = buildPriceHistoryMap(Collections.singletonList(productId));
        ProductPriceHistoryDTO stat = stats.get(productId);
        if (stat == null) {
            return emptyPriceHistory(productId);
        }

        int totalCount = stat.getTotalHistoryCount() != null ? stat.getTotalHistoryCount() : 0;
        if (totalCount == 0) {
            return stat;
        }

        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        int offset = (safePage - 1) * safeSize;
        if (offset > MAX_PRICE_HISTORY_OFFSET) {
            throw new BusinessException("PARAM_INVALID", "翻页过深，请缩小查询范围后重试");
        }
        List<ProductPriceHistoryDTO.PriceRecord> pagedHistory =
                purchaseOrderItemMapper.selectPriceHistoryByProduct(productId, safeSize, offset);

        return ProductPriceHistoryDTO.builder()
                .productId(productId)
                .lastPurchasePrice(stat.getLastPurchasePrice())
                .lastPurchaseTime(stat.getLastPurchaseTime())
                .lastSupplierName(stat.getLastSupplierName())
                .historicalLowestPrice(stat.getHistoricalLowestPrice())
                .historicalHighestPrice(stat.getHistoricalHighestPrice())
                .avgPriceLastSixMonths(stat.getAvgPriceLastSixMonths())
                .minPriceLastSixMonths(stat.getMinPriceLastSixMonths())
                .purchaseCountLastSixMonths(stat.getPurchaseCountLastSixMonths())
                .totalHistoryCount(totalCount)
                .history(pagedHistory)
                .build();
    }

    /**
     * 批量汇总多个商品的历史价格统计，一次性查询后按商品ID映射
     * 无成交记录的商品会填入空统计对象，便于调用方直接使用
     *
     * @param productIds 商品ID列表
     * @return 商品ID与其历史价格统计的映射
     */
    private Map<Long, ProductPriceHistoryDTO> buildPriceHistoryMap(List<Long> productIds) {
        Map<Long, ProductPriceHistoryDTO> result = new HashMap<>();
        if (productIds == null || productIds.isEmpty()) {
            return result;
        }
        List<Long> ids = productIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (ids.isEmpty()) {
            return result;
        }
        for (Long pid : ids) {
            result.put(pid, emptyPriceHistory(pid));
        }

        LocalDateTime sixMonthsAgo = LocalDateTime.now().minusMonths(6);
        List<Map<String, Object>> statRows =
                purchaseOrderItemMapper.selectPriceStatsByProducts(ids, sixMonthsAgo);
        for (Map<String, Object> row : statRows) {
            Long pid = toLong(row.get("productId"));
            if (pid == null) continue;
            int recentCount = toInt(row.get("recentCount"));
            BigDecimal recentSum = toDecimal(row.get("recentSum"));
            BigDecimal avgSix = recentCount > 0
                    ? recentSum.divide(BigDecimal.valueOf(recentCount), 4, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            result.put(pid, ProductPriceHistoryDTO.builder()
                    .productId(pid)
                    .historicalLowestPrice(toDecimal(row.get("historicalLowest")))
                    .historicalHighestPrice(toDecimal(row.get("historicalHighest")))
                    .avgPriceLastSixMonths(avgSix)
                    .minPriceLastSixMonths(toDecimal(row.get("recentMin")))
                    .purchaseCountLastSixMonths(recentCount)
                    .totalHistoryCount(toInt(row.get("totalCount")))
                    .history(Collections.emptyList())
                    .build());
        }

        Set<Long> latestPicked = new HashSet<>();
        for (Map<String, Object> row : purchaseOrderItemMapper.selectLatestPriceByProducts(ids)) {
            Long pid = toLong(row.get("productId"));
            if (pid == null || !latestPicked.add(pid)) continue;
            ProductPriceHistoryDTO dto = result.get(pid);
            if (dto == null) continue;
            dto.setLastPurchasePrice(toDecimal(row.get("lastPrice")));
            dto.setLastPurchaseTime(toLocalDateTime(row.get("lastPurchaseTime")));
            Object supplierName = row.get("lastSupplierName");
            dto.setLastSupplierName(supplierName != null ? supplierName.toString() : null);
        }
        return result;
    }

    /**
     * 构建无历史成交记录时的空价格信息（成交次数为 0）
     */
    private ProductPriceHistoryDTO emptyPriceHistory(Long productId) {
        return ProductPriceHistoryDTO.builder()
                .productId(productId)
                .totalHistoryCount(0)
                .history(Collections.emptyList())
                .build();
    }

    /**
     * 将 Mapper 返回的数值或数字字符串转换为 Long，无法转换时返回 null
     */
    private static Long toLong(Object value) {
        if (value == null) return null;
        if (value instanceof Number) return ((Number) value).longValue();
        try {
            return Long.valueOf(value.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 将 Mapper 返回值转换为 int，空值或转换失败时返回 0
     */
    private static int toInt(Object value) {
        Long num = toLong(value);
        return num != null ? num.intValue() : 0;
    }

    /**
     * 将 Mapper 返回的数值或字符串转换为 BigDecimal，无法转换时返回 null
     */
    private static BigDecimal toDecimal(Object value) {
        if (value == null) return null;
        if (value instanceof BigDecimal) return (BigDecimal) value;
        if (value instanceof Number) return BigDecimal.valueOf(((Number) value).doubleValue());
        try {
            return new BigDecimal(value.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 将 Timestamp、Date 或日期字符串转换为 LocalDateTime，无法转换时返回 null
     */
    private static LocalDateTime toLocalDateTime(Object value) {
        if (value == null) return null;
        if (value instanceof LocalDateTime) return (LocalDateTime) value;
        if (value instanceof java.sql.Timestamp) return ((java.sql.Timestamp) value).toLocalDateTime();
        if (value instanceof java.util.Date) return ((java.util.Date) value).toInstant()
                .atZone(java.time.ZoneId.systemDefault()).toLocalDateTime();
        try {
            return LocalDateTime.parse(value.toString().replace(' ', 'T'));
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 解析供货周期字符串为天数（如 "7天" -> 7，"2周" -> 14，解析失败返回-1）
     */
    private int parseCycleDays(String supplyCycle) {
        if (supplyCycle == null || supplyCycle.isBlank()) return -1;
        try {
            String digits = supplyCycle.replaceAll("[^0-9]", "");
            if (digits.isEmpty()) return -1;
            int num = Integer.parseInt(digits);
            if (supplyCycle.contains("周")) return num * 7;
            if (supplyCycle.contains("月")) return num * 30;
            return num;
        } catch (Exception e) {
            log.warn("[解析供货周期] 失败, supplyCycle={}", supplyCycle, e);
            return -1;
        }
    }

    /**
     * 判断价格是否为有效值，即非空且大于 0
     */
    private static boolean isValidPrice(BigDecimal price) {
        return price != null && price.signum() > 0;
    }
}
