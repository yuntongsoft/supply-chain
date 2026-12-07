package com.supplychain.module.inquiry.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.ai.AiAdoptionSupport;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiCallResult;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.inquiry.dto.AiBidEvaluationDTO;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.dto.QuoteItemDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.inquiry.vo.QuoteItemStoreAllocationVO;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.system.dto.AiDraftDTO;
import com.supplychain.module.system.service.AiTaskLogQueryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 评标建议：本地七维打分 + 模型给出的推荐排序 + 推荐行的分店分配。
 * 模型只能引用行号不能改数量，分配沿用 {@link InquiryStoreAllocationSupport} 的同一套算法与剩余需求分母；
 * 模型侧的任何结果都不改动业务表，也不影响本地得分列。
 *
 * @author supply-chain
 * @since 2026-12-06
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiBidEvaluationSupport {

    /** 模型只允许回答这一列，其余字段在网关按 outputFields 丢弃 */
    private static final String RECOMMENDED = "recommended";

    private static final String READY = "READY";

    /** 回查路径本轮没有调用模型，与「调用失败」是两件事，不能共用一个码 */
    private static final String NONE = "NONE";

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** 直接询价没有要货汇总，自动分配按设计会抛，这里换成采购员能读懂的一句 */
    private static final String NO_AUTO_ALLOCATION = "本明细未关联要货汇总或最大供货量为 0，分店分配需手工拆分";

    private final InquiryOrderMapper inquiryOrderMapper;
    private final InquiryOrderItemMapper inquiryOrderItemMapper;
    private final QuoteMapper quoteMapper;
    private final SupplierMapper supplierMapper;
    private final InquiryStoreAllocationSupport storeAllocationSupport;
    private final AiGateway aiGateway;
    private final AiAdoptionSupport aiAdoptionSupport;
    private final AiTaskLogQueryService aiTaskLogQueryService;
    private final ObjectMapper objectMapper;

    /**
     * 现点现生成：同步等模型（一次 5~30 秒），本方法不开事务，模型侧失败只体现在 aiReason 上。
     */
    public AiBidEvaluationDTO generate(Long inquiryId) {
        Evaluation evaluation = evaluate(inquiryId);
        if (evaluation.rows().isEmpty()) {
            return base(evaluation, evaluation.items(), NONE, "本次还没有已报价的明细行，未调用模型").build();
        }

        AiCallResult result = aiGateway.call(AiCallRequest.builder()
                .task(AiTaskType.BID_EVALUATION)
                .end(AiEnd.ADMIN)
                .bizType(AiBizType.INQUIRY_ORDER)
                .bizId(inquiryId)
                .payload(payload(evaluation))
                .outputFields(Set.of(RECOMMENDED))
                .build());
        if (!result.isSuccess()) {
            AiErrorCode code = result.getErrorCode() == null ? AiErrorCode.UPSTREAM_4XX : result.getErrorCode();
            return base(evaluation, evaluation.items(), code.name(), result.getErrorMessage()).build();
        }

        List<AiBidEvaluationDTO.ItemSuggestion> items =
                applyRecommendation(evaluation.items(), recommendations(result.listValue(RECOMMENDED)));
        return base(evaluation, items, READY, null)
                .aiTaskId(result.getAiTaskId())
                .model(result.getModel())
                .confidence(result.getConfidence())
                .rationale(result.getRationale())
                .generatedTime(LocalDateTime.now())
                .build();
    }

    /**
     * 重新打开对比弹窗时的回查：只读最近一条已生成的草稿，不产生新调用、不落新行，所以可以是 GET。
     * 本地得分按当前报价行重算，草稿只贡献推荐位次——评标过程中有人补报价时，看到的分数不会是旧的。
     */
    public AiBidEvaluationDTO latest(Long inquiryId) {
        Evaluation evaluation = evaluate(inquiryId);
        AiDraftDTO draft = aiTaskLogQueryService.latestDraft(
                AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, inquiryId, AiEnd.ADMIN);
        if (draft == null) {
            return base(evaluation, evaluation.items(), NONE, null).build();
        }
        List<AiBidEvaluationDTO.ItemSuggestion> items =
                applyRecommendation(evaluation.items(), recommendations(readRecommended(draft.getDraftValues())));
        return base(evaluation, items, READY, null)
                .aiTaskId(draft.getLogId())
                .model(draft.getModel())
                .confidence(draft.getConfidence())
                .rationale(draft.getRationale())
                .generatedTime(draft.getGeneratedTime())
                .build();
    }

    /**
     * 「不再提示本次建议」：只把那一行 ai_task_log 置为已忽略，业务表一个字节都不动
     *
     * @return 该行是否还在待采纳状态，已采纳或已处置过返回 false
     */
    public boolean dismiss(Long inquiryId, Long aiTaskId) {
        return aiAdoptionSupport.ignore(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER,
                inquiryId, aiTaskId, LoginUserUtil.getOperatorId());
    }

    /**
     * 供采纳效果探针回查：按与出网行完全相同的顺序还原「询价明细 → 第 N 家供应商」。
     * 草稿里只有位次没有供应商 ID，位次含义由这里的顺序定义，因此在模块外重建一次就会让加一家报价的历史结论错位。
     */
    public Map<String, List<Long>> candidateSuppliers(Long inquiryId) {
        Map<Long, List<QuoteLine>> linesByItem = quoteLines(inquiryId);
        List<InquiryOrderItem> inquiryItems = inquiryOrderItemMapper.selectList(
                new LambdaQueryWrapper<InquiryOrderItem>()
                        .eq(InquiryOrderItem::getInquiryId, inquiryId)
                        .orderByAsc(InquiryOrderItem::getId));
        Map<String, List<Long>> suppliers = new LinkedHashMap<>();
        for (Long itemId : orderedItemIds(inquiryItems, linesByItem)) {
            suppliers.put(String.valueOf(itemId), linesByItem.getOrDefault(itemId, List.of()).stream()
                    .map(line -> line.quote.getSupplierId())
                    .toList());
        }
        return suppliers;
    }

    /**
     * 规则基准与开关无关：没有推荐位次时交出的仍是全量得分行，不能因为 AI 没开就让比价列变空
     */
    private AiBidEvaluationDTO.AiBidEvaluationDTOBuilder base(Evaluation evaluation,
                                                              List<AiBidEvaluationDTO.ItemSuggestion> items,
                                                              String reason, String message) {
        return AiBidEvaluationDTO.builder()
                .inquiryId(evaluation.inquiry().getId())
                .inquiryNo(evaluation.inquiry().getInquiryNo())
                .riskLevel(AiTaskType.BID_EVALUATION.getRisk().name())
                .aiReason(reason)
                .aiMessage(message)
                .items(items);
    }

    private Map<String, Object> payload(Evaluation evaluation) {
        InquiryOrder inquiry = evaluation.inquiry();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("inquiryKey", inquiry.getInquiryNo() == null
                ? "询价#" + inquiry.getId() : inquiry.getInquiryNo());
        payload.put("rows", evaluation.rows());
        return payload;
    }

    /**
     * 装载报价行 → 按询价明细分组打分 → 顺手拼好出网行。
     * 出网行只带相对量：单价本来就不在 AiTaskType 登记的字段白名单里。
     */
    private Evaluation evaluate(Long inquiryId) {
        InquiryOrder inquiry = inquiryOrderMapper.selectById(inquiryId);
        if (inquiry == null) {
            throw new BusinessException("RESOURCE_NOT_FOUND", "询价单不存在");
        }
        Map<Long, List<QuoteLine>> linesByItem = quoteLines(inquiryId);
        List<InquiryOrderItem> inquiryItems = inquiryOrderItemMapper.selectList(
                new LambdaQueryWrapper<InquiryOrderItem>()
                        .eq(InquiryOrderItem::getInquiryId, inquiryId)
                        .orderByAsc(InquiryOrderItem::getId));
        Map<Long, InquiryOrderItem> demandById = new LinkedHashMap<>();
        inquiryItems.forEach(item -> demandById.put(item.getId(), item));
        Map<Long, BigDecimal> winRateBySupplier = winRateBySupplier(linesByItem);

        List<BidScoreCalculator.Candidate> candidates = new ArrayList<>();
        Map<Long, QuoteLine> lineByQuoteItem = new LinkedHashMap<>();
        for (Long inquiryItemId : orderedItemIds(inquiryItems, linesByItem)) {
            InquiryOrderItem demand = demandById.get(inquiryItemId);
            int supplierIndex = 0;
            for (QuoteLine line : linesByItem.get(inquiryItemId)) {
                BidScoreCalculator.Candidate candidate = line.candidate(
                        String.valueOf(inquiryItemId), ++supplierIndex, demand, winRateBySupplier);
                candidates.add(candidate);
                lineByQuoteItem.put(line.item().getId(), line);
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>(candidates.size());
        List<AiBidEvaluationDTO.ItemSuggestion> items = new ArrayList<>();
        Map<String, AiBidEvaluationDTO.ItemSuggestion> itemByKey = new LinkedHashMap<>();
        for (BidScoreCalculator.ScoredCandidate candidate : BidScoreCalculator.score(candidates)) {
            BidScoreCalculator.Candidate raw = candidate.candidate();
            QuoteLine line = lineByQuoteItem.get(raw.quoteItemId());
            rows.add(payloadRow(candidate, supplierName(line)));
            AiBidEvaluationDTO.ItemSuggestion item = itemByKey.get(raw.itemKey());
            if (item == null) {
                item = suggestion(raw.itemKey(), demandById.get(Long.valueOf(raw.itemKey())), line);
                itemByKey.put(raw.itemKey(), item);
                items.add(item);
            }
            item.getCandidates().add(candidateScore(candidate, line));
        }
        return new Evaluation(inquiry, items, rows);
    }

    /** 明细顺序以询价单为准；报价指向了不属于本单的明细时追加在后面，而不是把整行丢掉 */
    private List<Long> orderedItemIds(List<InquiryOrderItem> inquiryItems, Map<Long, List<QuoteLine>> linesByItem) {
        Set<Long> ids = new LinkedHashSet<>(inquiryItems.size() + linesByItem.size());
        for (InquiryOrderItem item : inquiryItems) {
            if (linesByItem.containsKey(item.getId())) {
                ids.add(item.getId());
            }
        }
        ids.addAll(linesByItem.keySet());
        return new ArrayList<>(ids);
    }

    private Map<Long, List<QuoteLine>> quoteLines(Long inquiryId) {
        Map<Long, List<QuoteLine>> lines = new LinkedHashMap<>();
        for (QuoteDTO quote : quoteMapper.selectByInquiryId(inquiryId)) {
            if (quote.getItems() == null) {
                continue;
            }
            for (QuoteItemDTO item : quote.getItems()) {
                // 建询价时会替每家受邀供应商插一行待报价明细，单价为空（提交报价才要求 ≥0.01）。
                // 把它算成候选既没有可比口径，又会让一次注定没有内容的请求真发出去
                if (item.getId() == null || item.getInquiryItemId() == null
                        || item.getUnitPrice() == null || item.getUnitPrice().signum() <= 0) {
                    continue;
                }
                lines.computeIfAbsent(item.getInquiryItemId(), key -> new ArrayList<>())
                        .add(new QuoteLine(quote, item));
            }
        }
        return lines;
    }

    /** quote 表没有中标率，按本次参与报价的供应商一次性取回，不做逐行查询 */
    private Map<Long, BigDecimal> winRateBySupplier(Map<Long, List<QuoteLine>> linesByItem) {
        List<Long> supplierIds = linesByItem.values().stream().flatMap(List::stream)
                .map(line -> line.quote.getSupplierId())
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (supplierIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, BigDecimal> winRate = new LinkedHashMap<>();
        for (Supplier supplier : supplierMapper.selectBatchIds(supplierIds)) {
            winRate.put(supplier.getId(), supplier.getWinRate());
        }
        return winRate;
    }

    private AiBidEvaluationDTO.ItemSuggestion suggestion(String itemKey, InquiryOrderItem demand, QuoteLine first) {
        return AiBidEvaluationDTO.ItemSuggestion.builder()
                .inquiryItemId(Long.valueOf(itemKey))
                .productId(demand != null ? demand.getProductId() : first.item().getProductId())
                .productCode(demand != null ? demand.getProductCode() : first.item().getProductCode())
                .productName(demand != null ? demand.getProductName() : first.item().getProductName())
                .demandQuantity(demand == null ? null : demand.getQuantity())
                .candidates(new ArrayList<>())
                .build();
    }

    private AiBidEvaluationDTO.CandidateScore candidateScore(BidScoreCalculator.ScoredCandidate candidate,
                                                            QuoteLine line) {
        BidScoreCalculator.Candidate raw = candidate.candidate();
        List<AiBidEvaluationDTO.DimensionScore> dimensions = new ArrayList<>(candidate.dimensions().size());
        candidate.dimensions().forEach((dimension, score) -> dimensions.add(
                AiBidEvaluationDTO.DimensionScore.builder()
                        .code(dimension.getCode())
                        .label(dimension.getLabel())
                        .score(score)
                        .build()));
        return AiBidEvaluationDTO.CandidateScore.builder()
                .supplierIndex(raw.supplierIndex())
                .quoteId(raw.quoteId())
                .quoteItemId(raw.quoteItemId())
                .supplierId(raw.supplierId())
                .supplierName(supplierName(line))
                .score(candidate.score())
                .rank(candidate.rank())
                .dimensions(dimensions)
                .missing(candidate.missing().stream().map(BidScoreCalculator.Dimension::getCode).toList())
                .dataAbnormal(candidate.dataAbnormal())
                .reason(candidate.reason())
                .build();
    }

    private Map<String, Object> payloadRow(BidScoreCalculator.ScoredCandidate candidate, String supplierName) {
        BidScoreCalculator.Candidate raw = candidate.candidate();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("itemKey", raw.itemKey());
        row.put("supplierIndex", raw.supplierIndex());
        put(row, "supplierName", supplierName);
        put(row, "priceIndex", scaled(candidate.dimensionScore(BidScoreCalculator.Dimension.PRICE)));
        put(row, "supplyQuantity", raw.maxSupplyQuantity());
        put(row, "leadDays", candidate.leadDays() > 0 ? candidate.leadDays() : null);
        put(row, "deliveryMode", raw.deliveryMode());
        put(row, "warrantyDays", candidate.warrantyDays());
        put(row, "winRate", scaled(candidate.dimensionScore(BidScoreCalculator.Dimension.WIN_RATE)));
        put(row, "performanceScore", scaled(candidate.dimensionScore(BidScoreCalculator.Dimension.PERFORMANCE)));
        return row;
    }

    private void put(Map<String, Object> row, String key, Object value) {
        if (value != null) {
            row.put(key, value);
        }
    }

    private BigDecimal scaled(BigDecimal dimensionScore) {
        return dimensionScore == null ? null : dimensionScore.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 只有推荐行才回查分店分配：一次点击最多每明细一行，且分母与被谁占掉都跟「自动分配」同源
     */
    private List<AiBidEvaluationDTO.ItemSuggestion> applyRecommendation(
            List<AiBidEvaluationDTO.ItemSuggestion> items, Map<String, Recommendation> best) {
        if (best.isEmpty()) {
            return items;
        }
        int dropped = 0;
        for (AiBidEvaluationDTO.ItemSuggestion item : items) {
            Recommendation recommendation = best.get(String.valueOf(item.getInquiryItemId()));
            if (recommendation == null) {
                continue;
            }
            AiBidEvaluationDTO.CandidateScore hit = item.getCandidates().stream()
                    .filter(candidate -> candidate.getSupplierIndex() == recommendation.supplierIndex())
                    .findFirst()
                    .orElse(null);
            if (hit == null) {
                // 模型报了输入里没有的行号，这一行退回「无推荐」而不是硬套到第一名
                dropped++;
                continue;
            }
            item.setAiSupplierIndex(hit.getSupplierIndex());
            item.setAiQuoteId(hit.getQuoteId());
            item.setAiQuoteItemId(hit.getQuoteItemId());
            allocate(item, hit);
        }
        if (dropped > 0) {
            log.warn("[AI评标] 模型给出的供应商序号不在本次报价行内，丢弃 {} 条推荐", dropped);
        }
        return items;
    }

    private void allocate(AiBidEvaluationDTO.ItemSuggestion item, AiBidEvaluationDTO.CandidateScore hit) {
        List<AiBidEvaluationDTO.AllocationRow> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        try {
            Map<Long, BigDecimal> byOthers = storeAllocationSupport
                    .getAlreadyAllocatedQuantity(item.getInquiryItemId(), hit.getQuoteItemId());
            for (QuoteItemStoreAllocationVO.StoreAllocation allocation :
                    storeAllocationSupport.autoAllocateStores(hit.getQuoteItemId())) {
                BigDecimal allocatedByOthers = byOthers.getOrDefault(allocation.getStoreId(), BigDecimal.ZERO);
                BigDecimal quantity = allocation.getQuantity() == null ? BigDecimal.ZERO : allocation.getQuantity();
                BigDecimal remaining = remaining(allocation.getDemandQuantity(), allocatedByOthers);
                rows.add(AiBidEvaluationDTO.AllocationRow.builder()
                        .storeId(allocation.getStoreId())
                        .storeName(allocation.getStoreName())
                        .demandQuantity(allocation.getDemandQuantity())
                        .quantity(quantity)
                        .allocatedByOthers(allocatedByOthers)
                        .note(storeNote(quantity, remaining, allocatedByOthers))
                        .build());
                total = total.add(quantity);
            }
        } catch (BusinessException e) {
            log.info("[AI评标] 询价明细 {} 不能自动分配: {}", item.getInquiryItemId(), e.getMessage());
            item.setAllocationNote(NO_AUTO_ALLOCATION);
            return;
        }
        item.setAllocations(rows);
        item.setAllocationNote(coverageNote(total, item.getDemandQuantity()));
    }

    private String coverageNote(BigDecimal total, BigDecimal demand) {
        if (demand == null || demand.signum() <= 0 || total.compareTo(demand) >= 0) {
            return null;
        }
        return "本行只能覆盖本次需求的 " + percent(total, demand) + "，余量需其他供应商补齐";
    }

    /** 缺口要落到门店：只说总量不够，采购员看不出是哪几家店被上一家占满了 */
    private String storeNote(BigDecimal quantity, BigDecimal remaining, BigDecimal allocatedByOthers) {
        List<String> parts = new ArrayList<>(2);
        if (allocatedByOthers.signum() > 0) {
            parts.add("已被其他供应商分配 " + plain(allocatedByOthers));
        }
        if (quantity.compareTo(remaining) < 0) {
            parts.add(remaining.signum() <= 0
                    ? "剩余需求已被占满，本次不分配"
                    : "本次未分配 " + plain(remaining.subtract(quantity)));
        }
        return parts.isEmpty() ? null : String.join("，", parts);
    }

    private BigDecimal remaining(BigDecimal demand, BigDecimal allocatedByOthers) {
        if (demand == null) {
            return BigDecimal.ZERO;
        }
        return demand.subtract(allocatedByOthers).max(BigDecimal.ZERO);
    }

    private String percent(BigDecimal part, BigDecimal whole) {
        return part.multiply(HUNDRED).divide(whole, 0, RoundingMode.HALF_UP).toPlainString() + "%";
    }

    private String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    /**
     * 模型返回的是 (itemKey, supplierIndex, rank) 引用；每个 itemKey 只取最靠前的一条，
     * 完整排序留在 draft_values 里供调用记录页复核
     */
    private Map<String, Recommendation> recommendations(Object raw) {
        if (!(raw instanceof Collection<?> list)) {
            return Collections.emptyMap();
        }
        Map<String, Recommendation> best = new LinkedHashMap<>();
        int order = 0;
        for (Object element : list) {
            if (!(element instanceof Map<?, ?> node)) {
                continue;
            }
            String itemKey = text(node.get("itemKey"));
            Integer supplierIndex = integer(node.get("supplierIndex"));
            if (itemKey == null || supplierIndex == null) {
                continue;
            }
            order++;
            Integer rank = integer(node.get("rank"));
            Recommendation recommendation = new Recommendation(itemKey, supplierIndex, rank == null ? order : rank);
            Recommendation held = best.get(itemKey);
            if (held == null || recommendation.rank() < held.rank()) {
                best.put(itemKey, recommendation);
            }
        }
        return best;
    }

    private Object readRecommended(String draftValues) {
        if (draftValues == null || draftValues.isBlank()) {
            return null;
        }
        try {
            return objectMapper.convertValue(
                    objectMapper.readTree(draftValues).path(RECOMMENDED), Object.class);
        } catch (Exception e) {
            // 草稿列存的是模型原文，读不回时按「没有推荐」处理，不能让回查接口 500
            log.warn("[AI评标] 草稿引用解析失败: {}", e.getMessage());
            return null;
        }
    }

    private String text(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private Integer integer(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        String text = text(value);
        if (text == null) {
            return null;
        }
        try {
            return new BigDecimal(text).intValue();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String supplierName(QuoteLine line) {
        return line == null ? null : line.supplierName();
    }

    private record QuoteLine(QuoteDTO quote, QuoteItemDTO item) {

        String supplierName() {
            return quote.getSupplierName();
        }

        BidScoreCalculator.Candidate candidate(String itemKey, int supplierIndex, InquiryOrderItem demand,
                                               Map<Long, BigDecimal> winRateBySupplier) {
            return new BidScoreCalculator.Candidate(itemKey, supplierIndex, item.getId(), quote.getId(),
                    quote.getSupplierId(), item.getUnitPrice(),
                    demand == null ? null : demand.getQuantity(), item.getMaxSupplyQuantity(),
                    quote.getSupplyCycle(), quote.getDeliveryMode(), item.getWarranty(),
                    winRateBySupplier.get(quote.getSupplierId()), quote.getPerformanceScore());
        }
    }

    private record Recommendation(String itemKey, int supplierIndex, int rank) {
    }

    private record Evaluation(InquiryOrder inquiry,
                              List<AiBidEvaluationDTO.ItemSuggestion> items,
                              List<Map<String, Object>> rows) {
    }
}
