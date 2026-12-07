package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiCallResult;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.ai.AiTrigger;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.purchase.dto.ApprovalDocRowDTO;
import com.supplychain.module.purchase.dto.ApprovalQtyRowDTO;
import com.supplychain.module.purchase.dto.ApprovalRiskDTO;
import com.supplychain.module.purchase.dto.ApprovalRiskItemDTO;
import com.supplychain.module.purchase.dto.ApprovalRiskSignalDTO;
import com.supplychain.module.purchase.dto.ApprovalStockRowDTO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import com.supplychain.module.purchase.entity.PurchaseRequestItem;
import com.supplychain.module.purchase.entity.ReplenishmentPolicy;
import com.supplychain.module.purchase.mapper.ApprovalRiskMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.mapper.PurchaseRequestItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseRequestMapper;
import com.supplychain.module.purchase.mapper.ReplenishmentPolicyMapper;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport.StoreProductKey;
import com.supplychain.module.purchase.support.ReplenishmentPolicySupport.EffectivePolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 审批风险摘要：把「这次要得比平时多不多、是不是重复、库存撑几天」算成可核对的信号，再让模型补一句人话。
 * <p>
 * 信号全部由本地规则算出，AI 关闸、没有可用模型、摘要没通过复核都只影响 aiSummary，不影响这些行——
 * 风险核对是审核本身的一部分，不能做成模型的附属品。本类不写任何业务表，也不给自动审批留口子：
 * 出参里没有「建议通过/建议驳回」这一项，判断权在审核人。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApprovalRiskSupport {

    /** 历史基线取 90 天：要货频次低，28 天窗口常常凑不出两单可比样本 */
    private static final int HISTORY_WINDOW_DAYS = 90;

    /** 一单历史撑不起「超历史」结论，样本下限与供货周期取数同一思路 */
    private static final int MIN_HISTORY_DOCS = 2;

    private static final BigDecimal OVER_HISTORY_MULTIPLE = new BigDecimal("1.5");

    /** 覆盖天数达到复核周期的 3 倍才算「明显充裕」，否则只是正常备货节奏 */
    private static final BigDecimal OVER_STOCK_MULTIPLE = new BigDecimal("3");

    private static final int DUPLICATE_WINDOW_DAYS = 7;

    private static final int MAX_DOC_SAMPLES = 3;

    private static final int MAX_FOCUS_ITEMS = 5;

    private static final Set<String> URGENT_LEVELS = Set.of("URGENT", "EMERGENCY");

    /** 摘要生成于人工审核之前，说出这些词就等于替审核人做了决定 */
    private static final List<String> CLAIM_PHRASES = List.of("已审批", "已改单", "已汇总", "已建单");

    private static final String READY = "READY";

    private static final String NONE = "NONE";

    private static final String HIT = "HIT";

    private static final String INFO = "INFO";

    private static final String NOT_AVAILABLE = "NA";

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private static final int QTY_SCALE = 2;

    private static final int CALC_SCALE = 4;

    private final PurchaseRequestMapper purchaseRequestMapper;
    private final PurchaseRequestItemMapper purchaseRequestItemMapper;
    private final PurchaseOrderMapper purchaseOrderMapper;
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    private final ReplenishmentPolicyMapper policyMapper;
    private final ProductMapper productMapper;
    private final ApprovalRiskMapper riskMapper;
    private final ReplenishmentPolicySupport policySupport;
    private final AiGateway aiGateway;

    public ApprovalRiskDTO requestRisk(Long requestId, boolean withSummary) {
        PurchaseRequest request = purchaseRequestMapper.selectById(requestId);
        if (request == null) {
            throw new BusinessException("PURCHASE_REQUEST_NOT_FOUND", "要货单不存在");
        }
        List<PurchaseRequestItem> items = purchaseRequestItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseRequestItem>().eq(PurchaseRequestItem::getRequestId, requestId));
        List<Line> lines = new ArrayList<>(items.size());
        for (PurchaseRequestItem item : items) {
            lines.add(new Line(request.getStoreId(), item.getProductId(), item.getProductCode(),
                    item.getProductName(), item.getQuantity()));
        }
        return assess(AiBizType.PURCHASE_REQUEST, requestId, request.getRequestNo(), "PR",
                lines, request.getUrgentLevel(), true, withSummary);
    }

    public ApprovalRiskDTO orderRisk(Long orderId, boolean withSummary) {
        PurchaseOrder order = purchaseOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException("PURCHASE_ORDER_NOT_FOUND", "采购单不存在");
        }
        List<PurchaseOrderItem> items = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>().eq(PurchaseOrderItem::getOrderId, orderId));
        List<Line> lines = new ArrayList<>(items.size());
        for (PurchaseOrderItem item : items) {
            lines.add(new Line(item.getStoreId(), item.getProductId(), item.getProductCode(),
                    item.getProductName(), item.getQuantity()));
        }
        return assess(AiBizType.PURCHASE_ORDER, orderId, order.getOrderNo(), "PO", lines, null, false, withSummary);
    }

    private ApprovalRiskDTO assess(String bizType, Long docId, String docNo, String keyPrefix,
                                   List<Line> lines, String urgentLevel, boolean requestDoc, boolean withSummary) {
        List<Line> comparable = lines.stream()
                .filter(line -> line.storeId != null && line.productId != null && line.quantity != null)
                .toList();
        if (comparable.isEmpty()) {
            return ApprovalRiskDTO.builder()
                    .docType(bizType).docId(docId).docNo(docNo)
                    .riskLevel(AiTaskType.APPROVAL_RISK.getRisk().name())
                    .itemCount(0).signals(List.of()).focusItems(List.of())
                    .aiReason(NONE).aiMessage("本单没有可核对的明细行，未调用模型")
                    .build();
        }

        Collection<Long> storeIds = distinct(comparable, Line::storeId);
        Collection<Long> productIds = distinct(comparable, Line::productId);
        Set<StoreProductKey> docKeys = comparable.stream()
                .map(line -> key(line.storeId, line.productId))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<Calc> calcs = computeRows(comparable, requestDoc, docId, storeIds, productIds);

        Set<Long> duplicateIds = new LinkedHashSet<>();
        List<String> duplicateNos = new ArrayList<>();
        for (ApprovalDocRowDTO row : requestDoc
                ? riskMapper.selectDuplicateRequests(storeIds, productIds, windowStart(DUPLICATE_WINDOW_DAYS), docId)
                : riskMapper.selectOpenOrderItems(storeIds, productIds, docId)) {
            if (row.getDocId() == null || !docKeys.contains(key(row.getStoreId(), row.getProductId()))) {
                continue;
            }
            if (duplicateIds.add(row.getDocId()) && duplicateNos.size() < MAX_DOC_SAMPLES
                    && row.getDocNo() != null) {
                duplicateNos.add(row.getDocNo());
            }
        }

        BigDecimal totalQty = sum(calcs, calc -> calc.line.quantity);
        BigDecimal historyAvgQty = sum(calcs, calc -> calc.historyQty);
        Calc tightest = tightest(calcs);
        ApprovalRiskDTO dto = ApprovalRiskDTO.builder()
                .docType(bizType)
                .docId(docId)
                .docNo(docNo)
                .riskLevel(AiTaskType.APPROVAL_RISK.getRisk().name())
                .itemCount(calcs.size())
                .totalQty(totalQty)
                .historyDays(HISTORY_WINDOW_DAYS)
                .historyAvgQty(historyAvgQty)
                .historyDocs(minDocs(calcs))
                .duplicateCount(duplicateIds.size())
                .duplicateDocs(duplicateNos)
                .stockCoverageDays(tightest == null ? null : tightest.coverageDays)
                .coverageFloorDays(tightest == null ? null : tightest.reviewDays)
                .urgentLevel(urgentLevel)
                .urgentLabel(urgentLabel(urgentLevel))
                .signals(signals(requestDoc, calcs, tightest, duplicateIds.size(), duplicateNos, urgentLevel,
                        totalQty, historyAvgQty))
                .focusItems(focusItems(calcs))
                .build();
        if (!withSummary) {
            dto.setAiReason(NONE);
            return dto;
        }
        return attachSummary(dto, calcs, keyPrefix + docId, singleStore(storeIds));
    }

    /**
     * 日均销量按各行自己的回溯窗口取，所以按窗口分组各查一次：用整单最大窗口去除某行的日均，
     * 会把低频品的日均算低、覆盖天数算高，正好把最该报警的那一行藏起来
     */
    private List<Calc> computeRows(List<Line> lines, boolean requestDoc, Long docId,
                                   Collection<Long> storeIds, Collection<Long> productIds) {
        Map<StoreProductKey, ApprovalQtyRowDTO> history = indexQty(requestDoc
                ? riskMapper.selectRequestHistory(storeIds, productIds, windowStart(HISTORY_WINDOW_DAYS), docId)
                : riskMapper.selectOrderHistory(storeIds, productIds, windowStart(HISTORY_WINDOW_DAYS), docId));
        Map<StoreProductKey, ApprovalStockRowDTO> stock = indexStock(
                riskMapper.selectStockAndInbound(storeIds, productIds, requestDoc ? null : docId));
        List<ReplenishmentPolicy> policies = enabledPolicies();
        Map<Long, Long> categoryByProduct = categories(productIds);

        List<Calc> calcs = new ArrayList<>(lines.size());
        Map<Integer, List<Calc>> byLookback = new LinkedHashMap<>();
        for (Line line : lines) {
            EffectivePolicy policy = policySupport.resolve(policies, line.storeId, line.productId,
                    categoryByProduct.get(line.productId));
            Calc calc = new Calc(line, policy.lookbackDays(), policy.reviewDays());
            ApprovalQtyRowDTO row = history.get(key(line.storeId, line.productId));
            calc.historyDocs = row == null ? null : row.getDocCount();
            calc.historyQty = comparableAverage(row, calc.historyDocs);
            calc.multiple = ratio(line.quantity, calc.historyQty);
            calc.onHand = onHand(stock.get(key(line.storeId, line.productId)));
            calcs.add(calc);
            byLookback.computeIfAbsent(calc.lookbackDays, days -> new ArrayList<>()).add(calc);
        }
        byLookback.forEach((days, group) -> {
            Map<StoreProductKey, ApprovalQtyRowDTO> net = indexQty(riskMapper.selectNetSales(
                    distinct(group, calc -> calc.line.storeId), distinct(group, calc -> calc.line.productId),
                    windowStart(days)));
            for (Calc calc : group) {
                ApprovalQtyRowDTO row = net.get(key(calc.line.storeId, calc.line.productId));
                calc.avgDaily = row == null || row.getQty() == null ? null
                        : row.getQty().divide(BigDecimal.valueOf(days), CALC_SCALE, RoundingMode.HALF_UP);
                calc.coverageDays = coverageDays(calc.onHand, calc.avgDaily);
            }
        });
        return calcs;
    }

    /** 窗口内一件没卖出过就不给天数：按 0 日均去除会得到「永不缺货」，比缺一个数更误导人 */
    private static Integer coverageDays(BigDecimal onHand, BigDecimal avgDaily) {
        if (avgDaily == null || avgDaily.signum() <= 0) {
            return null;
        }
        return onHand.divide(avgDaily, 0, RoundingMode.DOWN).intValue();
    }

    private List<ReplenishmentPolicy> enabledPolicies() {
        try {
            return policyMapper.selectList(new LambdaQueryWrapper<ReplenishmentPolicy>()
                    .eq(ReplenishmentPolicy::getEnabled, 1));
        } catch (Exception e) {
            // 表未迁移时不阻断风险信号：按默认参数比对
            log.warn("[审批风险] 读取补货策略失败，按默认参数核对: {}", e.toString());
            return List.of();
        }
    }

    private Map<Long, Long> categories(Collection<Long> productIds) {
        try {
            Map<Long, Long> map = new LinkedHashMap<>();
            for (Product product : productMapper.selectBatchIds(productIds)) {
                if (product.getId() != null) {
                    map.put(product.getId(), product.getCategoryId());
                }
            }
            return map;
        } catch (Exception e) {
            log.warn("[审批风险] 读取商品分类失败，策略只按门店与全局档取值: {}", e.toString());
            return Map.of();
        }
    }

    private static LocalDateTime windowStart(int days) {
        return LocalDate.now().minusDays(days - 1L).atStartOfDay();
    }

    /** 样本不足时返回 null：把一单历史平均成「通常要这么多」，等于凭空造一个基线 */
    private static BigDecimal comparableAverage(ApprovalQtyRowDTO row, Long docCount) {
        if (row == null || docCount == null || docCount < MIN_HISTORY_DOCS || row.getQty() == null) {
            return null;
        }
        return row.getQty().divide(BigDecimal.valueOf(docCount), QTY_SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal ratio(BigDecimal value, BigDecimal baseline) {
        if (value == null || baseline == null || baseline.signum() <= 0) {
            return null;
        }
        return value.divide(baseline, 1, RoundingMode.HALF_UP);
    }

    /** 历史均值是各行相加的整单量，样本数取各行最小值：最弱的一行决定这个基线能信到什么程度 */
    private static Integer minDocs(List<Calc> calcs) {
        return calcs.stream()
                .filter(calc -> calc.historyQty != null)
                .map(calc -> calc.historyDocs == null ? Integer.MAX_VALUE : calc.historyDocs.intValue())
                .min(Integer::compare)
                .orElse(null);
    }

    /** 整单只报最紧张的那一行：平均覆盖天数会把一个快断货的品藏起来 */
    private static Calc tightest(List<Calc> calcs) {
        return calcs.stream()
                .filter(calc -> calc.coverageDays != null)
                .min(Comparator.comparingInt(calc -> calc.coverageDays))
                .orElse(null);
    }

    private static BigDecimal onHand(ApprovalStockRowDTO row) {
        if (row == null) {
            return ZERO;
        }
        return nvl(row.getAvailableQty()).add(nvl(row.getInboundQty()));
    }

    private List<ApprovalRiskSignalDTO> signals(boolean requestDoc, List<Calc> calcs, Calc tightest, int duplicateCount,
                                                List<String> duplicateNos, String urgentLevel,
                                                BigDecimal totalQty, BigDecimal historyAvgQty) {
        List<ApprovalRiskSignalDTO> signals = new ArrayList<>(4);
        signals.add(overHistory(calcs, totalQty, historyAvgQty));
        signals.add(duplicate(requestDoc, duplicateCount, duplicateNos));
        signals.add(coverage(tightest, maxLookback(calcs)));
        if (urgentLevel != null) {
            signals.add(urgency(urgentLevel));
        }
        return signals;
    }

    private ApprovalRiskSignalDTO overHistory(List<Calc> calcs, BigDecimal totalQty, BigDecimal historyAvgQty) {
        List<Calc> hits = calcs.stream()
                .filter(calc -> calc.multiple != null && calc.multiple.compareTo(OVER_HISTORY_MULTIPLE) >= 0)
                .toList();
        ApprovalRiskSignalDTO.ApprovalRiskSignalDTOBuilder builder = ApprovalRiskSignalDTO.builder()
                .code("OVER_HISTORY")
                .label("数量高于历史")
                .quantity(totalQty)
                .baseline(historyAvgQty);
        if (historyAvgQty == null) {
            return builder.state(NOT_AVAILABLE).hit(false)
                    .detail("近 " + HISTORY_WINDOW_DAYS + " 天同门店同商品的可比历史单据不足 "
                            + MIN_HISTORY_DOCS + " 单，本次没有历史基线可比").build();
        }
        if (hits.isEmpty()) {
            return builder.state(INFO).hit(false)
                    .detail("各项数量都在近 " + HISTORY_WINDOW_DAYS + " 天单次均值的 "
                            + plain(OVER_HISTORY_MULTIPLE) + " 倍以内").build();
        }
        return builder.state(HIT).hit(true)
                .detail(hits.size() + " 项达到或超过历史单次均值的 " + plain(OVER_HISTORY_MULTIPLE) + " 倍："
                        + hits.stream().map(calc -> calc.line.productName + "（本次 "
                        + plain(calc.line.quantity) + "，均值 " + plain(calc.historyQty) + "）")
                        .collect(Collectors.joining("、"))).build();
    }

    /**
     * 要货单只在近 {@value #DUPLICATE_WINDOW_DAYS} 天内还没聚合完时算重复，所以文案带窗口；
     * 采购单的口径是「还没走完流程」，三十天前下单至今没收货的单更该提示，套上窗口反而把它藏了。
     */
    private ApprovalRiskSignalDTO duplicate(boolean requestDoc, int duplicateCount, List<String> duplicateNos) {
        String window = requestDoc ? "近 " + DUPLICATE_WINDOW_DAYS + " 天" : "";
        String noun = requestDoc ? "要货单" : "采购单";
        ApprovalRiskSignalDTO.ApprovalRiskSignalDTOBuilder builder = ApprovalRiskSignalDTO.builder()
                .code("DUPLICATE")
                .label("疑似重复")
                .baseline(BigDecimal.valueOf(duplicateCount));
        if (duplicateCount == 0) {
            return builder.state(INFO).hit(false)
                    .detail(window + "没有同门店同商品的" + noun + "还在流程里").build();
        }
        String samples = duplicateNos.isEmpty() ? "" : "（" + String.join("、", duplicateNos) + "）";
        return builder.state(HIT).hit(true)
                .detail(window + "同门店同商品另有 " + duplicateCount + " 张" + noun
                        + "还没走完" + samples + "，先核对是不是同一件事").build();
    }

    private ApprovalRiskSignalDTO coverage(Calc tightest, Integer lookbackDays) {
        ApprovalRiskSignalDTO.ApprovalRiskSignalDTOBuilder builder = ApprovalRiskSignalDTO.builder()
                .code("STOCK_COVERAGE")
                .label("库存覆盖天数");
        if (tightest == null) {
            return builder.state(NOT_AVAILABLE).hit(false)
                    .detail("本次涉及的商品近 " + lookbackDays + " 天没有销售记录，算不出覆盖天数").build();
        }
        int days = tightest.coverageDays;
        int review = tightest.reviewDays;
        builder.quantity(BigDecimal.valueOf(days));
        // 复核周期填 0 天表示这一档不要求覆盖到下次复核，此时「不足/明显长于 0 天」两个结论都会
        // 无条件命中，等于把策略没配置读成采购员有问题，只给天数不判定
        if (review <= 0) {
            return builder.state(NOT_AVAILABLE).hit(false)
                    .detail("最紧张的品现有库存加在途可撑 " + days + " 天；这一档策略没设复核周期，只列天数").build();
        }
        if (days < review) {
            return builder.state(HIT).hit(true).baseline(BigDecimal.valueOf(review))
                    .detail("最紧张的品现有库存加在途只够 " + days + " 天，不足复核周期 " + review + " 天").build();
        }
        int ceiling = BigDecimal.valueOf(review).multiply(OVER_STOCK_MULTIPLE).intValue();
        if (days >= ceiling) {
            return builder.state(HIT).hit(true).baseline(BigDecimal.valueOf(ceiling))
                    .detail("最紧张的品也能撑 " + days + " 天，明显长于复核周期 " + review
                            + " 天，本次数量可再核").build();
        }
        return builder.state(INFO).hit(false).baseline(BigDecimal.valueOf(review))
                .detail("最紧张的品可撑 " + days + " 天，与复核周期 " + review + " 天相当").build();
    }

    private ApprovalRiskSignalDTO urgency(String urgentLevel) {
        ApprovalRiskSignalDTO.ApprovalRiskSignalDTOBuilder builder = ApprovalRiskSignalDTO.builder()
                .code("URGENCY")
                .label("紧急程度");
        String label = urgentLabel(urgentLevel);
        if (!URGENT_LEVELS.contains(urgentLevel)) {
            return builder.state(INFO).hit(false).detail("紧急程度为「" + label + "」").build();
        }
        return builder.state(HIT).hit(true)
                .detail("门店标了「" + label + "」，核对到货时限与能否由在途覆盖").build();
    }

    private List<ApprovalRiskItemDTO> focusItems(List<Calc> calcs) {
        return calcs.stream()
                .sorted(Comparator.comparing((Calc calc) -> calc.multiple == null
                                ? ZERO : calc.multiple, Comparator.reverseOrder())
                        .thenComparing(calc -> calc.coverageDays == null ? Integer.MAX_VALUE : calc.coverageDays))
                .limit(MAX_FOCUS_ITEMS)
                .map(calc -> ApprovalRiskItemDTO.builder()
                        .productCode(calc.line.productCode)
                        .productName(calc.line.productName)
                        .quantity(calc.line.quantity)
                        .historyQty(calc.historyQty)
                        .multiple(calc.multiple)
                        .coverageDays(calc.coverageDays)
                        .note(focusNote(calc))
                        .build())
                .toList();
    }

    private String focusNote(Calc calc) {
        if (calc.historyQty == null && calc.coverageDays == null) {
            return "无历史均值、无销量记录";
        }
        StringBuilder note = new StringBuilder();
        if (calc.historyQty != null) {
            note.append("单次均值 ").append(plain(calc.historyQty))
                    .append("（").append(calc.historyDocs).append(" 单）");
        }
        if (calc.coverageDays != null) {
            if (note.length() > 0) {
                note.append("；");
            }
            note.append("可撑 ").append(calc.coverageDays).append(" 天");
        }
        return note.toString();
    }

    private ApprovalRiskDTO attachSummary(ApprovalRiskDTO dto, List<Calc> calcs, String orderKey, Long storeId) {
        AiCallResult result = aiGateway.call(AiCallRequest.builder()
                .task(AiTaskType.APPROVAL_RISK)
                .end(AiEnd.ADMIN)
                .bizType(dto.getDocType())
                .bizId(dto.getDocId())
                .storeId(storeId)
                .triggerType(AiTrigger.CLICK.code())
                .payload(payload(dto, calcs, orderKey))
                .textPhrases(CLAIM_PHRASES)
                .build());
        dto.setAiTaskId(result.getAiTaskId());
        if (!result.isSuccess()) {
            dto.setAiReason(result.getErrorCode() == null
                    ? AiErrorCode.UPSTREAM_4XX.name() : result.getErrorCode().name());
            dto.setAiMessage(result.getErrorMessage());
            return dto;
        }
        dto.setAiSummary(result.getText());
        dto.setAiReason(READY);
        dto.setModel(result.getModel());
        dto.setGeneratedTime(LocalDateTime.now());
        return dto;
    }

    /**
     * 只送登记表里的键。单据号换成 PR/PO + 主键：真实单号带业务日期，对结论没有增量，
     * 却会把内部编号规则带出网
     */
    private Map<String, Object> payload(ApprovalRiskDTO dto, List<Calc> calcs, String orderKey) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderKey", orderKey);
        payload.put("itemCount", dto.getItemCount());
        payload.put("totalQty", dto.getTotalQty());
        payload.put("historyDays", dto.getHistoryDays());
        payload.put("historyAvgQty", dto.getHistoryAvgQty());
        payload.put("lookbackDays", maxLookback(calcs));
        // 复核周期 0 天时送 null：模型照抄数字，把「0 天」抄进摘要就成了「不足复核周期 0 天」
        payload.put("reviewDays", dto.getCoverageFloorDays() == null || dto.getCoverageFloorDays() <= 0
                ? null : dto.getCoverageFloorDays());
        payload.put("duplicateFlag", dto.getDuplicateCount() != null && dto.getDuplicateCount() > 0);
        payload.put("duplicateCount", dto.getDuplicateCount());
        payload.put("stockCoverageDays", dto.getStockCoverageDays());
        payload.put("urgencyLevel", dto.getUrgentLabel());
        payload.put("rows", calcs.stream().map(calc -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("productCode", calc.line.productCode);
            row.put("quantity", calc.line.quantity);
            row.put("historyQty", calc.historyQty);
            row.put("multiple", calc.multiple);
            row.put("coverageDays", calc.coverageDays);
            return row;
        }).toList());
        return payload;
    }

    private static Integer maxLookback(List<Calc> calcs) {
        return calcs.stream().map(calc -> calc.lookbackDays).max(Integer::compare).orElse(null);
    }

    /** 采购单跨多店时这张单不属于任何一家门店，记账留空比按第一行误挂更稳 */
    private static Long singleStore(Collection<Long> storeIds) {
        return storeIds.size() == 1 ? storeIds.iterator().next() : null;
    }

    private static String urgentLabel(String urgentLevel) {
        if (urgentLevel == null) {
            return null;
        }
        return switch (urgentLevel) {
            case "URGENT" -> "紧急";
            case "EMERGENCY" -> "加急";
            case "LOW" -> "低";
            default -> "普通";
        };
    }

    private static String plain(BigDecimal value) {
        return value == null ? "-" : value.stripTrailingZeros().toPlainString();
    }

    private static <T> Collection<Long> distinct(List<T> rows, Function<T, Long> field) {
        return rows.stream().map(field).filter(Objects::nonNull).distinct().toList();
    }

    private static BigDecimal sum(List<Calc> calcs, Function<Calc, BigDecimal> field) {
        List<BigDecimal> values = calcs.stream().map(field).filter(Objects::nonNull).toList();
        return values.isEmpty() ? null
                : values.stream().reduce(ZERO, BigDecimal::add).setScale(QTY_SCALE, RoundingMode.HALF_UP);
    }

    private static Map<StoreProductKey, ApprovalQtyRowDTO> indexQty(List<ApprovalQtyRowDTO> rows) {
        Map<StoreProductKey, ApprovalQtyRowDTO> map = new LinkedHashMap<>();
        for (ApprovalQtyRowDTO row : rows) {
            if (row.getStoreId() != null && row.getProductId() != null) {
                map.put(key(row.getStoreId(), row.getProductId()), row);
            }
        }
        return map;
    }

    private static Map<StoreProductKey, ApprovalStockRowDTO> indexStock(List<ApprovalStockRowDTO> rows) {
        Map<StoreProductKey, ApprovalStockRowDTO> map = new LinkedHashMap<>();
        for (ApprovalStockRowDTO row : rows) {
            if (row.getStoreId() != null && row.getProductId() != null) {
                map.put(key(row.getStoreId(), row.getProductId()), row);
            }
        }
        return map;
    }

    private static StoreProductKey key(Long storeId, Long productId) {
        return new StoreProductKey(storeId, productId);
    }

    private static BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private record Line(Long storeId, Long productId, String productCode, String productName, BigDecimal quantity) {
    }

    private static final class Calc {
        private final Line line;
        private final int lookbackDays;
        private final int reviewDays;
        private Long historyDocs;
        private BigDecimal historyQty;
        private BigDecimal multiple;
        private BigDecimal onHand = ZERO;
        private BigDecimal avgDaily;
        private Integer coverageDays;

        private Calc(Line line, int lookbackDays, int reviewDays) {
            this.line = line;
            this.lookbackDays = lookbackDays;
            this.reviewDays = reviewDays;
        }
    }
}
