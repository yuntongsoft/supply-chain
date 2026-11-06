package com.supplychain.module.supplier.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.file.service.FileUploadInfoService;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.supplier.service.SupplierManagementService;
import com.supplychain.module.supplier.service.SupplierQuoteService;
import com.supplychain.module.file.vo.FileIdVO;
import com.supplychain.module.supplier.vo.SupplierQuoteSubmitVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 供应商报价 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-24
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierQuoteServiceImpl implements SupplierQuoteService {

    /** 与 quote_item.subtotal / quote.total_amount 的 decimal(12,2) 精度对齐 */
    private static final BigDecimal MAX_SUBTOTAL = new BigDecimal("9999999999.99");

    /** 报价单 Mapper，含按询价单与供应商联表查询报价及明细的自定义 SQL */
    private final QuoteMapper quoteMapper;
    /** 报价明细 Mapper，负责明细的写入与清理 */
    private final QuoteItemMapper quoteItemMapper;
    /** 询价单 Mapper，用于校验询价单状态与截止时间 */
    private final InquiryOrderMapper inquiryOrderMapper;
    /** 询价单明细 Mapper，用于校验商品绑定关系 */
    private final InquiryOrderItemMapper inquiryOrderItemMapper;
    /** 供应商 Mapper，用于取供应商名称等基础信息 */
    private final SupplierMapper supplierMapper;
    /** 供应商管理服务，报价提交或撤回后重算统计指标 */
    private final SupplierManagementService supplierManagementService;
    /** 系统通知服务，报价提交后通知管理员 */
    private final SysNotificationService sysNotificationService;
    /** 文件服务，清理被替换明细关联的图片与视频素材 */
    private final FileUploadInfoService fileUploadInfoService;
    private final ProductSupplierBindingMapper productSupplierBindingMapper; // 添加供应商绑定校验
    private final DistributedLock distributedLock; // 分布式锁防止并发报价

    /**
     * 查询指定供应商在某询价单下的报价，联表一次取回报价单与明细
     *
     * @param inquiryId 询价单 ID
     * @param supplierId 供应商 ID
     * @return 报价单及其明细，无报价记录时返回 null
     */
    @Override
    public QuoteDTO getMyQuote(Long inquiryId, Long supplierId) {
        log.info("========== 开始查询报价 ==========");
        log.info("请求参数: inquiryId={}, supplierId={}", inquiryId, supplierId);

        // 使用 XML 联表查询，一次性获取报价单及其明细数据
        log.debug("执行数据库查询: 查询询价单 {} 的供应商 {} 的报价记录", inquiryId, supplierId);
        QuoteDTO quote = quoteMapper.selectByInquiryAndSupplier(inquiryId, supplierId);
        
        if (quote == null) {
            log.info("未找到报价记录: inquiryId={}, supplierId={}", inquiryId, supplierId);
            return null;
        }
        
        log.info("查询成功: 报价单ID={}, 总金额={}",
                quote.getId(), quote.getTotalAmount());
        log.debug("报价详情: {}", quote);
        
        return quote;
    }

    /**
     * 提交报价：以分布式锁按询价单与供应商串行化，校验询价单有效性、供应商商品绑定关系与重复报价，
     * 重建明细并汇总总金额，将报价置为已报价、询价单置为已报价，最后重算供应商统计并通知管理员。
     *
     * @param vo 报价参数，含询价单 ID、供货周期、配送方式与明细价格
     * @param supplierId 当前登录供应商 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void submit(SupplierQuoteSubmitVO vo, Long supplierId) {
        log.info("========== 开始提交报价 ==========");
        log.info("请求参数: inquiryId={}, supplierId={}", vo.getInquiryId(), supplierId);
            
        Long inquiryId = vo.getInquiryId();
    
        // 使用分布式锁防止并发报价（同一供应商对同一询价单）
        String lockKey = "supplier_quote:" + inquiryId + ":" + supplierId;
        boolean locked = distributedLock.tryLock(lockKey, 30); // 30秒超时
        if (!locked) {
            log.warn("[并发控制] 供应商 {} 对询价单 {} 的报价正在处理中，拒绝重复提交", supplierId, inquiryId);
            throw new BusinessException("报价提交中，请勿重复操作");
        }
    
        try {
            // 校验询价单
            InquiryOrder inquiry = inquiryOrderMapper.selectById(inquiryId);
            if (inquiry == null) {
                log.warn("询价单不存在: inquiryId={}", inquiryId);
                throw new BusinessException("询价单不存在");
            }
                
            if (inquiry.getDeadline() != null && LocalDateTime.now().isAfter(inquiry.getDeadline())) {
                log.warn("询价已截止: inquiryId={}, deadline={}", inquiryId, inquiry.getDeadline());
                throw new BusinessException("询价已截止，无法提交报价");
            }
            log.debug("询价单校验通过: {}", inquiry.getInquiryNo());
    
            // 获取供应商信息并校验绑定关系
            Supplier supplier = supplierMapper.selectById(supplierId);
            if (supplier == null) {
                log.error("供应商信息不存在: supplierId={}", supplierId);
                throw new BusinessException("供应商信息不存在");
            }
                
            // 校验供应商是否有该询价单中商品的绑定关系
            validateSupplierProductBinding(inquiryId, supplierId, vo.getItems());
                
            log.debug("供应商信息: {}", supplier.getSupplierName());
    
            // 校验是否已报价（同一询价单同一供应商只能报价一次）
            QuoteDTO existingQuote = quoteMapper.selectByInquiryAndSupplier(inquiryId, supplierId);
                
            if (existingQuote != null) {
                // 检查当前报价状态，如果已报价则不允许修改
                String currentStatus = existingQuote.getStatus();
                if (!StatusEnum.QuoteStatus.PENDING_QUOTE.getValue().equals(currentStatus)) {
                    log.warn("供应商已报价，不允许再次报价: inquiryId={}, supplierId={}, currentStatus={}", 
                            inquiryId, supplierId, currentStatus);
                    throw new BusinessException("报价已提交，不允许修改");
                }
                log.info("检测到有待报价记录，执行更新操作: quoteId={}", existingQuote.getId());
            }
                
            // 创建或获取报价记录
            Quote quote;
            boolean isUpdate = false;
            if (existingQuote != null) {
                quote = BeanUtil.copyProperties(existingQuote, Quote.class);
                isUpdate = true;
            } else {
                log.info("未找到报价记录，创建新记录: inquiryId={}, supplierId={}", inquiryId, supplierId);
                quote = new Quote();
                quote.setInquiryId(inquiryId);
                quote.setSupplierId(supplierId);
                quote.setSupplierName(supplier.getSupplierName());
                quote.setStatus(StatusEnum.QuoteStatus.PENDING_QUOTE.getValue()); // 待报价
                try {
                    quoteMapper.insert(quote);
                    log.info("创建报价记录成功: quoteId={}", quote.getId());
                } catch (DuplicateKeyException e) {
                    // 并发初始化或重复提交时由唯一索引兜底，提示刷新后重试
                    throw new BusinessException("QUOTE_DUPLICATE", "报价记录已存在，请刷新后重试");
                }
            }
    
            // 更新报价单基本信息
            updateQuoteBasicInfo(quote, vo);
                
            // 删除旧明细和素材
            if (isUpdate) {
                deleteOldQuoteItems(quote.getId());
            }
    
            // 插入新明细和素材，计算总金额
            // 明细重建前续期，避免批量写入耗时超过初始租约后锁被其他实例抢占
            distributedLock.renew(lockKey, 30);
            BigDecimal totalAmount = insertNewQuoteItems(quote, vo.getItems());
                
            // 更新报价单总金额和状态
            quote.setTotalAmount(totalAmount);
            quote.setStatus(StatusEnum.QuoteStatus.QUOTED.getValue()); // 已报价（平台比价中）
            // 设置报价提交时间（供应商完成报价的时刻）
            quote.setQuoteSubmitTime(LocalDateTime.now());
            quoteMapper.updateById(quote);
                
            // 更新询价单状态为“已报价”
            updateInquiryOrderStatus(inquiryId);
                
            log.info("========== 报价提交成功 ==========");
            log.info("操作类型: {}, 报价单ID: {}, 供应商: {}, 总金额: {}", 
                    isUpdate ? "更新" : "新建", quote.getId(), supplier.getSupplierName(), totalAmount);
    
            // 重新计算供应商统计指标（报价次数、中标率等）
            supplierManagementService.recalculateSupplierStats(supplierId);
    
            // 通知管理员供应商已报价
            sysNotificationService.notifyQuoteSubmit(supplier.getSupplierName(), inquiry.getInquiryNo());
        } finally {
            // 确保释放锁
            distributedLock.unlock(lockKey);
        }
    }

    /**
     * 校验供应商对本次报价商品是否有有效绑定，并确认明细确实属于该询价单
     *
     * @param inquiryId  询价单 ID
     * @param supplierId 供应商 ID
     * @param items      本次提交的报价明细
     */
    private void validateSupplierProductBinding(Long inquiryId, Long supplierId,
                                                List<SupplierQuoteSubmitVO.QuoteItemVO> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        log.debug("[供应商绑定校验] 开始，询价单ID: {}, 供应商ID: {}", inquiryId, supplierId);

        Map<Long, InquiryOrderItem> inquiryItemMap = inquiryOrderItemMapper.selectList(
                        new LambdaQueryWrapper<InquiryOrderItem>()
                                .eq(InquiryOrderItem::getInquiryId, inquiryId))
                .stream()
                .collect(Collectors.toMap(InquiryOrderItem::getId, item -> item, (a, b) -> a));
        if (inquiryItemMap.isEmpty()) {
            log.warn("[供应商绑定校验] 询价单 {} 没有明细", inquiryId);
            return;
        }

        // 一次批量查询该供应商对这些商品的绑定关系，避免循环内逐条查询
        List<Long> productIds = items.stream()
                .map(SupplierQuoteSubmitVO.QuoteItemVO::getProductId)
                .distinct()
                .collect(Collectors.toList());
        Set<Long> boundProductIds = productSupplierBindingMapper.selectList(
                        new LambdaQueryWrapper<ProductSupplierBinding>()
                                .in(ProductSupplierBinding::getProductId, productIds)
                                .eq(ProductSupplierBinding::getSupplierId, supplierId)
                                .eq(ProductSupplierBinding::getStatus, 0))
                .stream()
                .map(ProductSupplierBinding::getProductId)
                .collect(Collectors.toSet());

        for (SupplierQuoteSubmitVO.QuoteItemVO item : items) {
            InquiryOrderItem inquiryItem = inquiryItemMap.get(item.getInquiryItemId());
            if (inquiryItem == null || !Objects.equals(inquiryItem.getProductId(), item.getProductId())) {
                log.warn("[供应商绑定校验] 明细不属于该询价单，inquiryId={}, inquiryItemId={}, productId={}",
                        inquiryId, item.getInquiryItemId(), item.getProductId());
                throw new BusinessException("INVALID_QUOTE_ITEM", "报价明细与询价单不匹配，请刷新后重试");
            }
            if (!boundProductIds.contains(item.getProductId())) {
                log.warn("[供应商绑定校验] 供应商 {} 未绑定商品 {}", supplierId, item.getProductId());
                throw new BusinessException("SUPPLIER_PRODUCT_NOT_BOUND",
                        String.format("商品「%s」未绑定当前供应商，无法报价", inquiryItem.getProductName()));
            }
        }

        log.debug("[供应商绑定校验] 通过，供应商 {} 已绑定本次报价的全部商品", supplierId);
    }

    /**
     * 更新报价单基本信息
     */
    private void updateQuoteBasicInfo(Quote quote, SupplierQuoteSubmitVO vo) {
        if (vo.getSupplyCycle() != null) {
            quote.setSupplyCycle(vo.getSupplyCycle());
        }
        if (vo.getDeliveryMode() != null) {
            quote.setDeliveryMode(vo.getDeliveryMode());
        }
        if (vo.getAfterSaleDesc() != null) {
            quote.setAfterSaleDesc(vo.getAfterSaleDesc());
        }
        log.debug("报价单基本信息更新完成");
    }

    /**
     * 撤回报价：仅已报价或比价中且未中标、未截止时可撤回，
     * 清理明细并将金额与提交时间归零，若该询价单无有效报价则回退为待报价。
     *
     * @param inquiryId 询价单 ID
     * @param supplierId 当前登录供应商 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void withdraw(Long inquiryId, Long supplierId) {
        log.info("[报价撤回] 开始，inquiryId={}, supplierId={}", inquiryId, supplierId);

        // 与提交共用同一把锁，避免「撤回 + 提交」并发写入同一条报价
        String lockKey = "supplier_quote:" + inquiryId + ":" + supplierId;
        if (!distributedLock.tryLock(lockKey, 30)) {
            throw new BusinessException("OPERATION_NOT_ALLOWED", "报价正在处理中，请稍后重试");
        }

        try {
            InquiryOrder inquiry = inquiryOrderMapper.selectById(inquiryId);
            if (inquiry == null) {
                throw new BusinessException("RESOURCE_NOT_FOUND", "询价单不存在");
            }
            String inquiryStatus = inquiry.getStatus();
            if (StatusEnum.InquiryStatus.COMPLETED.getValue().equals(inquiryStatus)
                    || StatusEnum.InquiryStatus.CLOSED.getValue().equals(inquiryStatus)
                    || StatusEnum.InquiryStatus.EXPIRED.getValue().equals(inquiryStatus)) {
                throw new BusinessException("OPERATION_NOT_ALLOWED", "询价单已结束或关闭，报价不可撤回");
            }
            if (inquiry.getDeadline() != null && LocalDateTime.now().isAfter(inquiry.getDeadline())) {
                throw new BusinessException("OPERATION_NOT_ALLOWED", "询价已截止，报价不可撤回");
            }

            QuoteDTO existingQuote = quoteMapper.selectByInquiryAndSupplier(inquiryId, supplierId);
            if (existingQuote == null) {
                throw new BusinessException("RESOURCE_NOT_FOUND", "未找到报价记录");
            }
            String currentStatus = existingQuote.getStatus();
            if (!StatusEnum.QuoteStatus.QUOTED.getValue().equals(currentStatus)
                    && !StatusEnum.QuoteStatus.COMPARING.getValue().equals(currentStatus)) {
                throw new BusinessException("OPERATION_NOT_ALLOWED",
                        "当前报价状态为「" + StatusEnum.QuoteStatus.getLabel(currentStatus) + "」，不可撤回");
            }
            boolean hasWonItem = existingQuote.getItems() != null && existingQuote.getItems().stream()
                    .anyMatch(i -> StatusEnum.QuoteStatus.WON.getValue().equals(i.getStatus())
                            || StatusEnum.QuoteStatus.PARTIALLY_WON.getValue().equals(i.getStatus()));
            if (hasWonItem) {
                throw new BusinessException("OPERATION_NOT_ALLOWED", "报价已中标，不可撤回");
            }

            deleteOldQuoteItems(existingQuote.getId());
            restorePendingQuoteItems(inquiryId, supplierId, existingQuote.getId());

            int updated = quoteMapper.update(null, new LambdaUpdateWrapper<Quote>()
                    .eq(Quote::getId, existingQuote.getId())
                    .eq(Quote::getStatus, currentStatus)
                    .set(Quote::getStatus, StatusEnum.QuoteStatus.PENDING_QUOTE.getValue())
                    .set(Quote::getTotalAmount, BigDecimal.ZERO)
                    .set(Quote::getQuoteSubmitTime, null));
            if (updated != 1) {
                throw new BusinessException("OPERATION_NOT_ALLOWED", "报价状态已变更，请刷新后重试");
            }

            Long activeCount = quoteMapper.selectCount(new LambdaQueryWrapper<Quote>()
                    .eq(Quote::getInquiryId, inquiryId)
                    .in(Quote::getStatus,
                            StatusEnum.QuoteStatus.QUOTED.getValue(),
                            StatusEnum.QuoteStatus.COMPARING.getValue(),
                            StatusEnum.QuoteStatus.WON.getValue(),
                            StatusEnum.QuoteStatus.PARTIALLY_WON.getValue()));
            if (activeCount == null || activeCount == 0) {
                inquiryOrderMapper.update(null, new LambdaUpdateWrapper<InquiryOrder>()
                        .eq(InquiryOrder::getId, inquiryId)
                        .eq(InquiryOrder::getStatus, inquiryStatus)
                        .set(InquiryOrder::getStatus, StatusEnum.InquiryStatus.PENDING_QUOTE.getValue()));
                log.info("[报价撤回] 询价单 {} 已无有效报价，状态回退为待报价", inquiry.getInquiryNo());
            }

            supplierManagementService.recalculateSupplierStats(supplierId);
            log.info("[报价撤回] 完成，inquiryId={}, supplierId={}", inquiryId, supplierId);
        } finally {
            distributedLock.unlock(lockKey);
        }
    }

    /**
     * 撤回后按供应商绑定的询价商品重建待报价明细。
     * 询价单创建时即为每个供应商生成商品骨架行，撤回时一并删除会导致总部报价对比
     * 无法展示商品与供应商列；这里恢复骨架行，仅保留商品与数量，不含价格。
     *
     * @param inquiryId  询价单 ID
     * @param supplierId 供应商 ID
     * @param quoteId    报价单 ID
     */
    private void restorePendingQuoteItems(Long inquiryId, Long supplierId, Long quoteId) {
        List<InquiryOrderItem> inquiryItems = inquiryOrderItemMapper.selectList(
                new LambdaQueryWrapper<InquiryOrderItem>()
                        .eq(InquiryOrderItem::getInquiryId, inquiryId));
        if (inquiryItems.isEmpty()) {
            return;
        }

        List<Long> productIds = inquiryItems.stream()
                .map(InquiryOrderItem::getProductId)
                .distinct()
                .collect(Collectors.toList());
        Set<Long> boundProductIds = productSupplierBindingMapper.selectList(
                        new LambdaQueryWrapper<ProductSupplierBinding>()
                                .in(ProductSupplierBinding::getProductId, productIds)
                                .eq(ProductSupplierBinding::getSupplierId, supplierId)
                                .eq(ProductSupplierBinding::getStatus, 0))
                .stream()
                .map(ProductSupplierBinding::getProductId)
                .collect(Collectors.toSet());

        int restored = 0;
        for (InquiryOrderItem inquiryItem : inquiryItems) {
            if (!boundProductIds.contains(inquiryItem.getProductId())) {
                continue;
            }
            QuoteItem quoteItem = new QuoteItem();
            quoteItem.setQuoteId(quoteId);
            quoteItem.setInquiryItemId(inquiryItem.getId());
            quoteItem.setProductId(inquiryItem.getProductId());
            quoteItem.setProductName(inquiryItem.getProductName());
            quoteItem.setProductCode(inquiryItem.getProductCode());
            quoteItem.setSpecification(inquiryItem.getSpecification());
            quoteItem.setUnit(inquiryItem.getUnit());
            quoteItem.setQuantity(inquiryItem.getQuantity());
            quoteItemMapper.insert(quoteItem);
            restored++;
        }
        log.info("[报价撤回] 重建待报价明细 {} 条，quoteId={}", restored, quoteId);
    }

    /**
     * 删除旧的报价明细和素材
     */
    private void deleteOldQuoteItems(Long quoteId) {        log.debug("开始删除旧明细: quoteId={}", quoteId);
        
        // 先查询所有旧明细
        List<QuoteItem> oldItems = quoteItemMapper.selectList(
                new LambdaQueryWrapper<QuoteItem>()
                        .eq(QuoteItem::getQuoteId, quoteId));
        
        log.debug("找到 {} 条旧明细", oldItems.size());
        
        // 删除每个明细对应的素材
        for (QuoteItem oldItem : oldItems) {
            // 使用辅助函数处理重复逻辑
            Consumer<List<Long>> deleteFiles = fileIds -> {
                if (fileIds != null && !fileIds.isEmpty()) {
                    List<FileIdVO> fileIdVOList = fileIds.stream()
                            .map(id -> new FileIdVO().setId(id))
                            .collect(Collectors.toList());
                    fileUploadInfoService.delete(fileIdVOList);
                }
            };
            deleteFiles.accept(oldItem.getProductImage());
            deleteFiles.accept(oldItem.getProductVideo());

            if (oldItem.getProductImage() != null) {
                log.trace("删除明细 {} 的图片素材 {} 条", oldItem.getId(), oldItem.getProductImage().size());
            }
            if (oldItem.getProductVideo() != null) {
                log.trace("删除明细 {} 的视频素材 {} 条", oldItem.getId(), oldItem.getProductVideo().size());
            }
        }
        
        int deletedItems = quoteItemMapper.delete(
                new LambdaQueryWrapper<QuoteItem>()
                        .eq(QuoteItem::getQuoteId, quoteId));
        
        log.debug("删除旧明细完成: 共删除 {} 条", deletedItems);
    }

    /**
     * 插入新的报价明细和素材，计算总金额
     */
    private BigDecimal insertNewQuoteItems(Quote quote, List<SupplierQuoteSubmitVO.QuoteItemVO> items) {
        if (items == null || items.isEmpty()) {
            log.warn("报价明细为空");
            return BigDecimal.ZERO;
        }
        Set<Long> inquiryItemIds = new HashSet<>();
        for (SupplierQuoteSubmitVO.QuoteItemVO itemVO : items) {
            if (itemVO.getInquiryItemId() == null) {
                throw new BusinessException("报价明细缺少询价明细ID");
            }
            if (!inquiryItemIds.add(itemVO.getInquiryItemId())) {
                throw new BusinessException("报价明细存在重复项");
            }
        }

        BigDecimal totalAmount = BigDecimal.ZERO;
        int itemIndex = 0;
        
        for (SupplierQuoteSubmitVO.QuoteItemVO itemVO : items) {
            itemIndex++;
            log.debug("处理第 {} 条明细", itemIndex);
            
            QuoteItem item = new QuoteItem();
            item.setQuoteId(quote.getId());
            item.setInquiryItemId(itemVO.getInquiryItemId());
            item.setProductId(itemVO.getProductId());
            item.setProductName(itemVO.getProductName() != null ? itemVO.getProductName() : "");
            item.setProductCode(itemVO.getProductCode() != null ? itemVO.getProductCode() : "");
            item.setSpecification(itemVO.getSpecification() != null ? itemVO.getSpecification() : "");
            item.setUnit(itemVO.getUnit() != null ? itemVO.getUnit() : "");
            
            item.setUnitPrice(itemVO.getUnitPrice());
            item.setQuantity(itemVO.getQuantity());
            item.setMaxSupplyQuantity(itemVO.getMaxSupplyQuantity());
            
            // 计算小计，金额上限与 subtotal decimal(12,2) 列保持一致
            if (item.getUnitPrice() != null && item.getQuantity() != null) {
                BigDecimal subtotal = item.getUnitPrice().multiply(item.getQuantity()).setScale(2, RoundingMode.HALF_UP);
                if (subtotal.compareTo(MAX_SUBTOTAL) > 0) {
                    throw new BusinessException("报价金额超出上限，请核对单价与数量");
                }
                item.setSubtotal(subtotal);
                totalAmount = totalAmount.add(subtotal);
                if (totalAmount.compareTo(MAX_SUBTOTAL) > 0) {
                    throw new BusinessException("报价总金额超出上限，请核对单价与数量");
                }
                log.trace("明细 {}: 单价={}, 数量={}, 小计={}", 
                        itemIndex, item.getUnitPrice(), item.getQuantity(), item.getSubtotal());
            }
            
            item.setWarranty(itemVO.getWarranty() != null ? itemVO.getWarranty() : "");
            item.setRemark(itemVO.getRemark() != null ? itemVO.getRemark() : "");
            item.setProductImage(itemVO.getProductImage());
            item.setProductVideo(itemVO.getProductVideo());
            quoteItemMapper.insert(item);
            log.debug("保存明细 {} 成功: 产品={}, 金额={}", itemIndex, item.getProductName(), item.getSubtotal());

        }
        
        log.info("所有明细处理完成: 共 {} 条明细, 总金额={}", itemIndex, totalAmount);
        return totalAmount;
    }


    /**
     * 更新询价单状态为"已报价"
     *
     * 业务逻辑：
     * - 所有被邀请供应商都提交报价后，才将询价单状态从“待报价(0)”更新为“已报价(1)”
     * - 使用单条原子更新判断，避免多供应商并发提交时双方都认为对方未报价而卡在待报价
     */
    private void updateInquiryOrderStatus(Long inquiryId) {
        InquiryOrder inquiry = inquiryOrderMapper.selectById(inquiryId);
        if (inquiry == null) {
            log.warn("询价单不存在，无法更新状态: inquiryId={}", inquiryId);
            return;
        }
        if (!StatusEnum.InquiryStatus.PENDING_QUOTE.getValue().equals(inquiry.getStatus())) {
            log.debug("[更新询价单状态] 询价单 {} 当前状态为 {}，无需更新",
                    inquiry.getInquiryNo(), StatusEnum.InquiryStatus.getLabel(inquiry.getStatus()));
            return;
        }

        int updated = inquiryOrderMapper.update(null, new LambdaUpdateWrapper<InquiryOrder>()
                .eq(InquiryOrder::getId, inquiryId)
                .eq(InquiryOrder::getStatus, StatusEnum.InquiryStatus.PENDING_QUOTE.getValue())
                .set(InquiryOrder::getStatus, StatusEnum.InquiryStatus.QUOTED.getValue())
                .apply("NOT EXISTS (SELECT 1 FROM quote WHERE inquiry_id = {0} AND status = '0' AND deleted = 0)",
                        inquiryId));
        if (updated > 0) {
            log.info("[更新询价单状态] 询价单 {} 状态已更新: {} -> {}",
                    inquiry.getInquiryNo(),
                    StatusEnum.InquiryStatus.PENDING_QUOTE.getLabel(),
                    StatusEnum.InquiryStatus.QUOTED.getLabel());
        } else {
            log.debug("[更新询价单状态] 询价单 {} 仍有供应商未报价，保持待报价", inquiry.getInquiryNo());
        }
    }

    @Override
    public boolean canAccessMaterial(Long fileId, Long supplierId) {
        if (fileId == null || supplierId == null) {
            return false;
        }
        List<Long> quoteIds = quoteMapper.selectList(new LambdaQueryWrapper<Quote>()
                        .eq(Quote::getSupplierId, supplierId))
                .stream()
                .map(Quote::getId)
                .toList();
        if (quoteIds.isEmpty()) {
            return false;
        }
        List<QuoteItem> items = quoteItemMapper.selectList(new LambdaQueryWrapper<QuoteItem>()
                .in(QuoteItem::getQuoteId, quoteIds));
        return items.stream().anyMatch(item ->
                (item.getProductImage() != null && item.getProductImage().contains(fileId))
                        || (item.getProductVideo() != null && item.getProductVideo().contains(fileId)));
    }
}
