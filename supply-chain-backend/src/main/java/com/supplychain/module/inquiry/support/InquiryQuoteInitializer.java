package com.supplychain.module.inquiry.support;

import cn.hutool.core.util.IdUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.InquiryModeEnum;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.purchase.entity.DemandAggregateItem;
import com.supplychain.module.purchase.mapper.DemandAggregateItemMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.system.service.SysNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 询价单创建与报价单初始化
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InquiryQuoteInitializer {

    private final InquiryOrderMapper inquiryOrderMapper;
    private final InquiryOrderItemMapper inquiryOrderItemMapper;
    /** 要货汇总明细 Mapper，用于按商品汇总门店要货量 */
    private final DemandAggregateItemMapper demandAggregateItemMapper;
    private final ProductSupplierBindingMapper productSupplierBindingMapper;
    private final QuoteMapper quoteMapper;
    private final SupplierMapper supplierMapper;
    private final ProductMapper productMapper;
    private final QuoteItemMapper quoteItemMapper;
    /** 系统通知服务，用于询价单状态变更时推送消息 */
    private final SysNotificationService sysNotificationService;
    /** 分布式锁，防止询价单并发创建 */
    private final DistributedLock distributedLock;
    /** 事务模板，锁内提交后再释放锁 */
    private final TransactionTemplate transactionTemplate;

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

    /**
     * 按商品维度自动创建询价单。
     *
     * 先校验全部商品都有供应商绑定再落库，任一商品缺绑定直接抛异常，
     * 避免生成没有供应商可报价的询价单；整个创建过程在事务内完成。
     */
    public void createByProducts(List<Long> productIds, LocalDateTime deadline, Integer validDays, String supplyRequirement) {
        if (productIds == null || productIds.isEmpty()) {
            log.warn("[批量创建询价单] 商品列表为空，跳过处理");
            return;
        }
        log.info("[批量创建询价单] 开始，商品数量: {}, validDays: {}", productIds.size(), validDays);

        // 使用分布式锁，防止并发创建
        String lockKey = inquiryCreateLockKey(productIds);
        boolean executed = distributedLock.tryExecuteWithLock(lockKey, () ->
                transactionTemplate.executeWithoutResult(status ->
                        doCreateByProducts(productIds, deadline, validDays, supplyRequirement)));
        if (!executed) {
            log.warn("[批量创建询价单] 获取锁失败，可能并发创建，跳过处理");
        }
    }

    /**
     * 询价单创建锁键：同一商品集合的自动与手动创建互斥
     */
    private String inquiryCreateLockKey(List<Long> productIds) {
        return "inquiry:create:" + productIds.stream()
                .sorted()
                .map(String::valueOf)
                .collect(Collectors.joining(","));
    }

    private void doCreateByProducts(List<Long> productIds, LocalDateTime deadline,
                                    Integer validDays, String supplyRequirement) {
        //批量查询所有商品的明细
        List<DemandAggregateItem> allItems = demandAggregateItemMapper.selectList(
                new LambdaQueryWrapper<DemandAggregateItem>()
                        .in(DemandAggregateItem::getProductId, productIds)
                        .eq(DemandAggregateItem::getInquiryStatus, StatusEnum.DemandAggregateStatus.PENDING.getValue()));

        if (allItems.isEmpty()) {
            log.warn("[批量创建询价单] 未找到任何待询价商品明细");
            return;
        }

        //按商品ID分组
        Map<Long, List<DemandAggregateItem>> itemsByProductId = allItems.stream()
                .collect(Collectors.groupingBy(DemandAggregateItem::getProductId));

        //一次性查出所有商品的启用供应商绑定
        Set<Long> boundProductIds = productSupplierBindingMapper.selectList(
                        new LambdaQueryWrapper<ProductSupplierBinding>()
                                .in(ProductSupplierBinding::getProductId, productIds)
                                .eq(ProductSupplierBinding::getStatus, 0))
                .stream()
                .map(ProductSupplierBinding::getProductId)
                .collect(Collectors.toSet());

        List<Long> missingProducts = new ArrayList<>();
        List<Long> noBindingProducts = new ArrayList<>();
        for (Long productId : productIds) {
            List<DemandAggregateItem> items = itemsByProductId.get(productId);
            if (items == null || items.isEmpty()) {
                missingProducts.add(productId);
                continue;
            }
            if (!boundProductIds.contains(productId)) {
                noBindingProducts.add(productId);
            }
        }

        //如果有商品没有供应商绑定，直接抛出异常（避免创建孤儿询价单）
        if (!noBindingProducts.isEmpty()) {
            throw new BusinessException("NO_SUPPLIER_BINDING",
                    "以下商品未绑定任何供应商，无法创建询价单: " + noBindingProducts);
        }

        if (!missingProducts.isEmpty()) {
            throw new BusinessException("NO_PENDING_ITEMS",
                    "以下商品没有待询价需求: " + missingProducts);
        }

        log.debug("[批量创建询价单] 待处理商品数: {}", itemsByProductId.size());

        Long firstAggregateId = allItems.get(0).getAggregateId();

        InquiryOrder inquiryOrder = createInquiryOrder(firstAggregateId, deadline, validDays, supplyRequirement, true);
        log.info("[批量创建询价单] 已创建询价单，ID: {}, 单号: {}", inquiryOrder.getId(), inquiryOrder.getInquiryNo());

        //为每个商品创建询价单明细并初始化报价单
        for (Long productId : productIds) {
            List<DemandAggregateItem> items = itemsByProductId.get(productId);
            if (items == null || items.isEmpty()) {
                continue;
            }
            addProductToInquiry(inquiryOrder.getId(), productId, items);
        }

        log.info("[批量创建询价单] 完成，询价单ID: {}, 商品数: {}", inquiryOrder.getId(), productIds.size());
    }

    /**
     * 手动创建询价单（商品维度）- 标准对外接口
     * @param productIds 商品ID列表
     * @param supplierIds 指定的供应商ID列表
     * @param deadline 截止时间（当前未使用，保留用于后续扩展）
     * @param validDays 有效天数
     * @param supplyRequirement 供应要求
     */
    public void createByProductsWithSuppliers(List<Long> productIds, List<Long> supplierIds, LocalDateTime deadline, 
                                       Integer validDays, String supplyRequirement) {
        log.info("[手动创建询价单(商品维度)] 开始，商品数量: {}, 供应商数量: {}", productIds.size(), supplierIds.size());
        
        if (productIds.isEmpty()) {
            throw new BusinessException("INVALID_PARAMS", "商品列表不能为空");
        }
        
        if (supplierIds == null || supplierIds.isEmpty()) {
            throw new BusinessException("INVALID_PARAMS", "供应商列表不能为空");
        }

        distributedLock.executeWithLock(inquiryCreateLockKey(productIds), "询价单正在创建，请稍后重试", () ->
                transactionTemplate.executeWithoutResult(status ->
                        doCreateByProductsWithSuppliers(productIds, supplierIds, deadline, validDays, supplyRequirement)));
    }

    private void doCreateByProductsWithSuppliers(List<Long> productIds, List<Long> supplierIds, LocalDateTime deadline,
                                                 Integer validDays, String supplyRequirement) {
        //校验每个商品是否有所指定的供应商绑定，并复用校验时查出的绑定关系
        Map<Long, Set<Long>> boundSuppliersByProduct = validateProductSupplierBinding(productIds, supplierIds);
        
        //批量查询所有商品的待询价明细，已询价的历史需求不重复纳入
        List<DemandAggregateItem> allItems = demandAggregateItemMapper.selectList(
                new LambdaQueryWrapper<DemandAggregateItem>()
                        .in(DemandAggregateItem::getProductId, productIds)
                        .eq(DemandAggregateItem::getInquiryStatus, StatusEnum.DemandAggregateStatus.PENDING.getValue()));

        if (allItems.isEmpty()) {
            throw new BusinessException("NO_ITEMS_FOUND", "未找到任何商品明细");
        }

        //按商品ID分组
        Map<Long, List<DemandAggregateItem>> itemsByProductId = allItems.stream()
                .collect(Collectors.groupingBy(DemandAggregateItem::getProductId));

        //检查是否所有商品都有待询价明细
        List<Long> missingProducts = productIds.stream()
                .filter(productId -> !itemsByProductId.containsKey(productId))
                .collect(Collectors.toList());
        
        if (!missingProducts.isEmpty()) {
            throw new BusinessException("NO_PENDING_ITEMS", 
                    "以下商品没有待询价需求: " + missingProducts);
        }

        log.debug("[手动创建询价单] 待处理商品数: {}", itemsByProductId.size());

        //获取第一个商品的汇总ID（用于关联询价单）
        Long firstAggregateId = allItems.get(0).getAggregateId();
        log.info("[手动创建询价单] 关联汇总ID: {}", firstAggregateId);

        //创建1个询价单（所有商品共用）
        InquiryOrder inquiryOrder = createInquiryOrder(firstAggregateId, deadline, validDays, supplyRequirement, false);
        log.info("[手动创建询价单] 已创建询价单，ID: {}, 单号: {}",
                inquiryOrder.getId(), inquiryOrder.getInquiryNo());

        // 报价单按供应商缓存，多个商品共用同一供应商的报价单
        Map<Long, Long> quoteIdBySupplier = new HashMap<>();

        //为每个商品创建询价单明细并初始化指定供应商的报价单
        int successCount = 0;
        for (Long productId : productIds) {
            List<DemandAggregateItem> items = itemsByProductId.get(productId);
            if (items == null || items.isEmpty()) {
                log.debug("[手动创建询价单] 商品 {} 无明细，跳过", productId);
                continue;
            }

            try {
                // 为该商品创建询价单明细并为指定供应商初始化报价单
                addProductToInquiryWithSuppliers(inquiryOrder, productId, items, supplierIds,
                        boundSuppliersByProduct.get(productId), quoteIdBySupplier);
                successCount++;
            } catch (Exception e) {
                log.error("[手动创建询价单] 商品 {} 添加到询价单失败: {}", productId, e.getMessage(), e);
                // 抛出异常让事务回滚，避免数据不一致（孤儿询价单）
                throw new BusinessException("ADD_PRODUCT_TO_INQUIRY_FAILED",
                        String.format("商品 %d 添加到询价单失败，请稍后重试", productId), e);
            }
        }

        //更新所有相关明细的状态为"已询价"（已在 addProductToInquiryWithSuppliers 中完成）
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

        //计算汇总数量：待询价行可能已被直接采购占掉一部分，只询还没买到的量
        BigDecimal totalQuantity = productItems.stream()
                .map(DemandAggregateItem::remainingQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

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

        //初始化报价单（如果失败会回滚整个事务）
        initializeQuotesForProduct(inquiryId, inquiryItem.getId(), productId, totalQuantity);

        //批量更新明细状态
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

        // 批量取已存在的报价单，避免循环内逐供应商查询
        Map<Long, Long> existingQuoteIdMap = quoteMapper.selectList(
                        new LambdaQueryWrapper<Quote>()
                                .eq(Quote::getInquiryId, inquiryId)
                                .in(Quote::getSupplierId, supplierIds))
                .stream()
                .collect(Collectors.toMap(Quote::getSupplierId, Quote::getId, (a, b) -> a));

        // 商品信息与本商品的全部供应商共用，循环外只查一次
        Product product = productMapper.selectById(productId);
        if (product == null) {
            log.warn("[创建报价明细] 商品 {} 不存在", productId);
        }

        for (ProductSupplierBinding binding : bindings) {
            Long supplierId = binding.getSupplierId();
            Long quoteId = existingQuoteIdMap.get(supplierId);

            if (quoteId == null) {
                // 直接复用已查询的供应商名称和询价单，无需再查一次
                String supplierName = supplierNameMap.getOrDefault(supplierId, "供应商" + supplierId);
                Quote quote = new Quote();
                quote.setInquiryId(inquiryId);
                quote.setSupplierId(supplierId);
                quote.setSupplierName(supplierName);
                quote.setStatus(StatusEnum.QuoteStatus.PENDING_QUOTE.getValue());
                try {
                    quoteMapper.insert(quote);
                    quoteId = quote.getId();

                    // 通知供应商有新询价邀请
                    if (inquiryOrder != null) {
                        sysNotificationService.notifyInquiryInvite(supplierId, inquiryOrder.getInquiryNo());
                    }
                } catch (DuplicateKeyException e) {
                    // 并发初始化时唯一索引兜底，复用已存在的报价单
                    QuoteDTO existing = quoteMapper.selectByInquiryAndSupplier(inquiryId, supplierId);
                    if (existing == null) {
                        throw e;
                    }
                    quoteId = existing.getId();
                }
            }

            if (product != null) {
                createQuoteItem(quoteId, inquiryItemId, product, quantity);
            }
        }

        log.info("[初始化报价单] 完成，商品: {}, 供应商数: {}", productId, bindings.size());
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
        Product product = productMapper.selectById(productId);
        if (product == null) {
            log.warn("[创建报价明细] 商品 {} 不存在", productId);
            return;
        }
        createQuoteItem(quoteId, inquiryItemId, product, quantity);
    }

    /**
     * 创建报价单明细，商品已在循环外查好时复用，避免逐供应商重复查询
     */
    private void createQuoteItem(Long quoteId, Long inquiryItemId, Product product, BigDecimal quantity) {
        QuoteItem quoteItem = new QuoteItem();
        quoteItem.setQuoteId(quoteId);
        quoteItem.setInquiryItemId(inquiryItemId);
        quoteItem.setProductId(product.getId());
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
     * @param inquiryOrder 本次创建的询价单
     * @param productId 商品ID
     * @param productItems 该商品的所有明细记录
     * @param supplierIds 指定的供应商ID列表
     * @param boundSupplierIds 该商品已绑定的供应商ID集合
     * @param quoteIdBySupplier 询价单内已有的报价单（供应商ID -> 报价单ID）
     */
    private void addProductToInquiryWithSuppliers(InquiryOrder inquiryOrder, Long productId,
                                                  List<DemandAggregateItem> productItems,
                                                  List<Long> supplierIds,
                                                  Set<Long> boundSupplierIds,
                                                  Map<Long, Long> quoteIdBySupplier) {
        Long inquiryId = inquiryOrder.getId();
        log.debug("[添加商品到询价单(手动)] 询价单ID: {}, 商品ID: {}, 指定供应商数: {}",
                inquiryId, productId, supplierIds.size());

        //计算汇总数量：手动询价同样只对剩余需求发起
        BigDecimal totalQuantity = productItems.stream()
                .map(DemandAggregateItem::remainingQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        //收集需求汇总明细ID（用于后续追溯）
        List<Long> aggregateItemIds = productItems.stream()
                .map(DemandAggregateItem::getId)
                .collect(Collectors.toList());
        String aggregateItemIdsJson = JSONUtil.toJsonStr(aggregateItemIds);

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

        //过滤出与当前商品有绑定关系的供应商（手动询价的核心逻辑）
        List<Long> filteredSupplierIds = supplierIds.stream()
                .filter(boundSupplierIds::contains)
                .distinct()
                .collect(Collectors.toList());
        log.debug("[添加商品到询价单(手动)] 商品 {} 过滤后供应商数: {}", productId, filteredSupplierIds.size());

        //只为与商品有绑定关系的指定供应商初始化报价单
        initializeQuotesForProductWithSuppliers(inquiryOrder, inquiryItem.getId(), productId, totalQuantity,
                filteredSupplierIds, quoteIdBySupplier);

        //批量更新该商品的所有明细状态为已询价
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
     * @param inquiryOrder 本次创建的询价单
     * @param inquiryItemId 询价单明细ID
     * @param productId 商品ID
     * @param quantity 数量
     * @param supplierIds 与商品有绑定关系的供应商ID列表
     * @param quoteIdBySupplier 询价单内已有的报价单（供应商ID -> 报价单ID）
     */
    private void initializeQuotesForProductWithSuppliers(InquiryOrder inquiryOrder, Long inquiryItemId, Long productId,
                                                         BigDecimal quantity, List<Long> supplierIds,
                                                         Map<Long, Long> quoteIdBySupplier) {
        log.debug("[初始化报价单(手动)] 询价单ID: {}, 商品ID: {}, 指定供应商: {}",
                inquiryOrder.getId(), productId, supplierIds);

        if (supplierIds.isEmpty()) {
            log.warn("[初始化报价单(手动)] 商品 {} 与指定供应商无绑定关系，跳过", productId);
            return;
        }

        Product product = productMapper.selectById(productId);
        if (product == null) {
            log.warn("[创建报价明细] 商品 {} 不存在", productId);
            return;
        }

        // 供应商名称批量查询，避免循环内逐条查询
        Map<Long, String> supplierNameMap = supplierMapper.selectBatchIds(supplierIds).stream()
                .collect(Collectors.toMap(Supplier::getId, Supplier::getSupplierName));

        for (Long supplierId : supplierIds) {
            Long quoteId = quoteIdBySupplier.get(supplierId);
            if (quoteId == null) {
                Quote quote = new Quote();
                quote.setInquiryId(inquiryOrder.getId());
                quote.setSupplierId(supplierId);
                quote.setSupplierName(supplierNameMap.getOrDefault(supplierId, "供应商" + supplierId));
                quote.setStatus(StatusEnum.QuoteStatus.PENDING_QUOTE.getValue());
                try {
                    quoteMapper.insert(quote);
                    quoteId = quote.getId();
                    quoteIdBySupplier.put(supplierId, quoteId);

                    sysNotificationService.notifyInquiryInvite(supplierId, inquiryOrder.getInquiryNo());
                } catch (DuplicateKeyException e) {
                    // 并发初始化时唯一索引兜底，复用已存在的报价单
                    QuoteDTO existing = quoteMapper.selectByInquiryAndSupplier(inquiryOrder.getId(), supplierId);
                    if (existing == null) {
                        throw e;
                    }
                    quoteId = existing.getId();
                    quoteIdBySupplier.put(supplierId, quoteId);
                }
            }

            createQuoteItem(quoteId, inquiryItemId, product, quantity);
        }

        log.info("[初始化报价单(手动)] 完成，商品: {}, 指定供应商数: {}", productId, supplierIds.size());
    }

    /**
     * 校验商品与供应商的绑定关系
     *
     * @param productIds 商品ID列表
     * @param supplierIds 供应商ID列表
     * @return 每个商品已绑定的供应商ID集合
     */
    private Map<Long, Set<Long>> validateProductSupplierBinding(List<Long> productIds, List<Long> supplierIds) {
        log.debug("[校验商品供应商绑定] 商品数: {}, 供应商数: {}", productIds.size(), supplierIds.size());
        
        List<ProductSupplierBinding> bindings = productSupplierBindingMapper.selectList(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .in(ProductSupplierBinding::getProductId, productIds)
                        .eq(ProductSupplierBinding::getStatus, 0));  // 只查询启用的
        
        if (bindings.isEmpty()) {
            throw new BusinessException("NO_SUPPLIER_BINDING", "所选商品均未绑定供应商");
        }
        
        //按商品ID分组
        Map<Long, Set<Long>> suppliersByProduct = bindings.stream()
                .collect(Collectors.groupingBy(
                        ProductSupplierBinding::getProductId,
                        Collectors.mapping(ProductSupplierBinding::getSupplierId, Collectors.toSet())));
        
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
        return suppliersByProduct;
    }
}
