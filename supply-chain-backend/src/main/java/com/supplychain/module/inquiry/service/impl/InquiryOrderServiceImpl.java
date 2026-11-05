package com.supplychain.module.inquiry.service.impl;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.InquiryModeEnum;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.inquiry.dto.InquiryOrderDetailDTO;
import com.supplychain.module.inquiry.dto.InquiryStatisticsDTO;
import com.supplychain.module.inquiry.dto.ProductPriceHistoryDTO;
import com.supplychain.module.inquiry.dto.QuoteComparisonReportDTO;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.inquiry.service.InquiryOrderService;
import com.supplychain.module.inquiry.support.InquiryAwardSupport;
import com.supplychain.module.inquiry.support.InquiryExpirySupport;
import com.supplychain.module.inquiry.support.InquiryOrderConverter;
import com.supplychain.module.inquiry.support.InquiryPriceSupport;
import com.supplychain.module.inquiry.support.InquiryQuoteInitializer;
import com.supplychain.module.inquiry.support.InquiryReportSupport;
import com.supplychain.module.inquiry.support.InquiryStoreAllocationSupport;
import com.supplychain.module.inquiry.vo.QuoteItemStoreAllocationVO;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.purchase.entity.DemandAggregateItem;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.system.service.SysNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    /** 询价单 Mapper */
    private final InquiryOrderMapper inquiryOrderMapper;
    /** 询价单明细 Mapper */
    private final InquiryOrderItemMapper inquiryOrderItemMapper;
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
    /** 系统通知服务，用于询价单状态变更时推送消息 */
    private final SysNotificationService sysNotificationService;
    /** 询价单实体与 DTO 转换 */
    private final InquiryOrderConverter inquiryOrderConverter;
    /** 询价单创建与报价单初始化 */
    private final InquiryQuoteInitializer inquiryQuoteInitializer;
    /** 询价单过期处理 */
    private final InquiryExpirySupport inquiryExpirySupport;
    /** 报价选中与评标状态回写 */
    private final InquiryAwardSupport inquiryAwardSupport;
    /** 评标门店分配 */
    private final InquiryStoreAllocationSupport inquiryStoreAllocationSupport;
    /** 采购价与实际供货量维护 */
    private final InquiryPriceSupport inquiryPriceSupport;
    /** 比价报告与历史价格参考 */
    private final InquiryReportSupport inquiryReportSupport;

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
        LambdaQueryWrapper<InquiryOrder> wrapper = inquiryOrderConverter.buildInquiryOrderWrapper(status, inquiryNo, deadlineStart, deadlineEnd);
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
                    InquiryOrderDetailDTO dto = inquiryOrderConverter.convertToDetailDTO(order);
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
        
        InquiryOrderDetailDTO dto = inquiryOrderConverter.convertToDetailDTOWithItems(order);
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
     * 按商品维度自动创建询价单。
     *
     * 先校验全部商品都有供应商绑定再落库，任一商品缺绑定直接抛异常，
     * 避免生成没有供应商可报价的询价单；整个创建过程在事务内完成。
     */
    @Override
    public void autoCreateByProducts(List<Long> productIds, LocalDateTime deadline, Integer validDays, String supplyRequirement) {
        inquiryQuoteInitializer.createByProducts(productIds, deadline, validDays, supplyRequirement);
    }

    // ==================== 手动创建询价单 ====================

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
        inquiryQuoteInitializer.createByProductsWithSuppliers(productIds, supplierIds, deadline, validDays, supplyRequirement);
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
        inquiryAwardSupport.updateInquiryStatusToEvaluating(inquiryId);
        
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
        inquiryExpirySupport.processExpiredInquiries();
    }

    /**
     * 手动设置询价单为过期状态
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void expireInquiry(Long id) {
        inquiryExpirySupport.expireInquiry(id);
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
        inquiryAwardSupport.selectQuote(quoteId, productId, purchaseQuantity);
    }

    /**
     * 取消选中报价（取消中标状态）。
     *
     * 同时清空采购数量，避免取消后仍按旧数量生成采购单。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelQuoteSelection(Long quoteId, Long productId) {
        inquiryAwardSupport.cancelQuoteSelection(quoteId, productId);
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
        inquiryStoreAllocationSupport.updateQuoteItemStoreAllocation(vo);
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
        return inquiryStoreAllocationSupport.autoAllocateStores(quoteItemId);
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
        return inquiryStoreAllocationSupport.getDemandItemsForAllocation(quoteItemId, startDate, endDate);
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
        inquiryPriceSupport.updateQuoteItemPurchasePrice(quoteItemId, purchasePrice);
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
        inquiryPriceSupport.updateQuoteItemActualSupplyQuantity(quoteItemId, actualSupplyQuantity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateQuoteItemPurchasePrices(Map<Long, BigDecimal> purchasePrices) {
        inquiryPriceSupport.updateQuoteItemPurchasePrices(purchasePrices);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateQuoteItemActualSupplyQuantities(Map<Long, BigDecimal> quantities) {
        inquiryPriceSupport.updateQuoteItemActualSupplyQuantities(quantities);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void manualSetQuoteItemPrice(Long inquiryId, Long supplierId, Long productId,
                                        BigDecimal unitPrice, BigDecimal actualSupplyQuantity) {
        inquiryPriceSupport.manualSetQuoteItemPrice(inquiryId, supplierId, productId, unitPrice, actualSupplyQuantity);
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
        return inquiryReportSupport.getQuoteComparisonReport(inquiryId);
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
        return inquiryReportSupport.getProductPriceHistory(productId, page, size);
    }
}
