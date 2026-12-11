package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiDraftPipeline;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.finance.dto.LedgerMoveDTO;
import com.supplychain.module.finance.support.LedgerSupport;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.dto.QuoteItemDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.inquiry.service.InquiryOrderService;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderFulfillment;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderFulfillmentMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.vo.PurchasePriceUpdateItem;
import com.supplychain.module.system.entity.SysUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 采购单创建公共支撑：各建单链路共用的履约记录、报价状态与采购价同步能力
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PurchaseOrderCreationSupport {

    /**
     * 采购单履约记录 Mapper
     */
    private final PurchaseOrderFulfillmentMapper fulfillmentMapper;
    /**
     * 报价单 Mapper
     */
    private final QuoteMapper quoteMapper;
    /**
     * 报价明细 Mapper
     */
    private final QuoteItemMapper quoteItemMapper;
    /**
     * 询价单 Mapper
     */
    private final InquiryOrderMapper inquiryOrderMapper;
    /**
     * 询价单服务，下单前同步采购价
     */
    private final InquiryOrderService inquiryOrderService;
    /**
     * 草稿串联投递入口，建单事务内只落 outbox 行
     */
    private final AiDraftPipeline aiDraftPipeline;
    /**
     * 采购单 Mapper，登记下单承诺时取供应商与单号快照
     */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /**
     * 采购单明细 Mapper，下单承诺按明细行落账
     */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    /**
     * 往来台账唯一写入口
     */
    private final LedgerSupport ledgerSupport;

    /**
     * 校验询价单是否存在
     */
    public InquiryOrder validateInquiryExists(Long inquiryId) {
        InquiryOrder inquiry = inquiryOrderMapper.selectById(inquiryId);
        if (inquiry == null) {
            throw new BusinessException("INQUIRY_NOT_FOUND", "询价单不存在");
        }
        return inquiry;
    }

    /**
     * 采购单进入履约的动作点：写履约记录，并把明细登成往来台账的下单承诺。
     * 定标、直接询价、总部直采审核通过三条链路都汇到这里，少接一处会让那张单在应付台账里没有承诺行，
     * 三单匹配的差额全是它
     */
    public void createFulfillmentRecord(Long orderId) {
        PurchaseOrderFulfillment fulfillment = new PurchaseOrderFulfillment();
        fulfillment.setOrderId(orderId);
        fulfillment.setStage(StatusEnum.StageStatus.PICKING.getValue());
        fulfillment.setOperatorId(LoginUserUtil.getUserId());
        fulfillment.setOperatorName(Optional.ofNullable(LoginUserUtil.getUser())
                .map(SysUser::getRealName).orElse("系统"));
        fulfillmentMapper.insert(fulfillment);
        syncOrderCommitment(orderId, "采购下单承诺");
    }

    /**
     * 按明细当前小计同步下单承诺分录：没有行就写，金额变了就重述。
     * 预编辑改价后也要调一次，否则台账页与采购单页会给出两个总额，而这两个数在月底一定被拿去对账
     *
     * @param orderId 采购单ID
     * @param remark  分录说明，标明这次登的是建单承诺还是改价重述
     */
    public void syncOrderCommitment(Long orderId, String remark) {
        PurchaseOrder order = purchaseOrderMapper.selectById(orderId);
        // 没有供应商就没有往来对象，承诺行无处可挂
        if (order == null || order.getSupplierId() == null) {
            return;
        }
        // 承诺归期与迁移 5.1 的 COALESCE(audit_time, create_time) 逐字对齐：定标这类没写审核时间的单，
        // 若按当前时刻归期，回填与新单会在同一张单上给出两个期间，本期发生额就对不上
        LocalDateTime eventTime = order.getAuditTime() != null ? order.getAuditTime()
                : (order.getCreateTime() != null ? order.getCreateTime() : LocalDateTime.now());
        List<PurchaseOrderItem> items = purchaseOrderItemMapper.selectList(new LambdaQueryWrapper<PurchaseOrderItem>()
                .eq(PurchaseOrderItem::getOrderId, orderId)
                .orderByAsc(PurchaseOrderItem::getId));
        for (PurchaseOrderItem item : items) {
            ledgerSupport.restateCommitment(LedgerMoveDTO.builder()
                    .entryType(StatusEnum.LedgerEntryType.PURCHASE_ORDER.getValue())
                    .partyId(order.getSupplierId())
                    .partyName(order.getSupplierName())
                    .amount(commitmentAmount(item))
                    .bizDate(eventTime.toLocalDate())
                    .orderId(orderId)
                    .orderItemId(item.getId())
                    .productId(item.getProductId())
                    .sourceType(LedgerSupport.SRC_PURCHASE_ORDER_ITEM)
                    .sourceId(item.getId())
                    .sourceNo(order.getOrderNo())
                    .eventTime(eventTime)
                    .operatorId(order.getOperatorId())
                    .operatorName(order.getOperatorName())
                    .remark(remark)
                    .build());
        }
    }

    /**
     * 小计未落或为 0 时按数量 × 单价回算，与迁移脚本 5.1 的兜底一致
     */
    private BigDecimal commitmentAmount(PurchaseOrderItem item) {
        BigDecimal subtotal = item.getSubtotal();
        if (subtotal != null && subtotal.signum() != 0) {
            return subtotal;
        }
        return DecimalScale.subtotal(item.getUnitPrice(), item.getQuantity());
    }

    /**
     * 建单链路上顺手投递采购单草稿的串联任务。
     * 只在业务事务内落一行 ai_task_log(status=0)，调用留到提交后，采购单确认接口的耗时不受 AI 影响；
     * 开关没放开、本环节已有一条待执行行时都静默跳过，串联失败不能变成建单失败。
     */
    public void chainPurchaseDraft(PurchaseOrder order) {
        aiDraftPipeline.enqueue(AiTaskType.PURCHASE_ORDER_DRAFT, AiEnd.ADMIN, AiBizType.PURCHASE_ORDER,
                order.getId(), null, order.getSupplierId());
    }

    /**
     * 同步下单前调整的采购价
     *
     * @param inquiryId    询价单 ID
     * @param priceUpdates 采购价更新列表
     */
    public void applyPriceUpdates(Long inquiryId, List<PurchasePriceUpdateItem> priceUpdates) {
        if (priceUpdates == null || priceUpdates.isEmpty()) {
            return;
        }
        log.info("[下单合并] 同步采购价 {} 条，询价单ID: {}", priceUpdates.size(), inquiryId);
        if (priceUpdates.stream()
                .anyMatch(item -> item.getQuoteItemId() == null || item.getPurchasePrice() == null)) {
            throw new BusinessException("PARAM_MISSING", "报价明细ID与采购价不能为空");
        }

        List<Long> quoteItemIds = priceUpdates.stream()
                .map(PurchasePriceUpdateItem::getQuoteItemId)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, QuoteItem> quoteItemMap = quoteItemMapper.selectBatchIds(quoteItemIds).stream()
                .collect(Collectors.toMap(QuoteItem::getId, item -> item, (a, b) -> a));
        List<Long> quoteIds = quoteItemMap.values().stream()
                .map(QuoteItem::getQuoteId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, Quote> quoteMap = quoteIds.isEmpty() ? Collections.emptyMap()
                : quoteMapper.selectBatchIds(quoteIds).stream()
                        .collect(Collectors.toMap(Quote::getId, quote -> quote, (a, b) -> a));

        Map<Long, BigDecimal> purchasePrices = new LinkedHashMap<>();
        for (PurchasePriceUpdateItem item : priceUpdates) {
            QuoteItem quoteItem = quoteItemMap.get(item.getQuoteItemId());
            if (quoteItem == null) {
                throw new BusinessException("RESOURCE_NOT_FOUND", "报价明细不存在");
            }
            Quote quote = quoteMap.get(quoteItem.getQuoteId());
            if (quote == null || !inquiryId.equals(quote.getInquiryId())) {
                throw new BusinessException("PARAM_INVALID", "报价明细不属于当前询价单，无法调整采购价");
            }
            if (item.getPurchasePrice().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException("PARAM_INVALID", "采购价必须大于0");
            }
            purchasePrices.put(item.getQuoteItemId(), item.getPurchasePrice());
        }
        inquiryOrderService.updateQuoteItemPurchasePrices(purchasePrices);
    }

    /**
     * 更新所有报价明细的状态（中标/未中标）
     */
    public void updateAllQuoteItemStatus(Long inquiryId, Map<Long, List<QuoteItemDTO>> wonItemsBySupplier) {
        List<QuoteDTO> allQuotes = quoteMapper.selectByInquiryId(inquiryId);
        if (allQuotes == null || allQuotes.isEmpty()) {
            return;
        }

        //收集中标的明细ID
        Set<Long> wonItemIds = wonItemsBySupplier.values().stream()
                .flatMap(List::stream)
                .map(QuoteItemDTO::getId)
                .collect(Collectors.toSet());

        //收集所有明细ID，分为中标和未中标两组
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
    public void updateAllQuoteStatus(Long inquiryId, Set<Long> wonQuoteIds) {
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
     * 取第一个非空文本，两者都为空时返回空字符串
     *
     * @param primary  首选文本
     * @param fallback 备用文本
     * @return 非空文本或空字符串
     */
    public static String preferText(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        if (fallback != null && !fallback.isBlank()) {
            return fallback;
        }
        return "";
    }
}
