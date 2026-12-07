package com.supplychain.module.inquiry.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.ai.AdoptionEvidence;
import com.supplychain.common.ai.AdoptionEvidenceProbe;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.dto.QuoteItemDTO;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.system.entity.AiTaskLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 评标建议的采纳效果：草稿里的推荐位次对上当前的中标行。
 * 草稿只记 (明细键, 第几家)，不记供应商 ID，所以位次必须按生成时同一套报价顺序还原，
 * 还原规则收在 {@link AiBidEvaluationSupport#candidateSuppliers(Long)} 里，探针不自己排一遍。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BidAdoptionProbe implements AdoptionEvidenceProbe {

    private final AiBidEvaluationSupport bidEvaluationSupport;
    private final QuoteMapper quoteMapper;
    private final ObjectMapper objectMapper;

    @Override
    public AiTaskType task() {
        return AiTaskType.BID_EVALUATION;
    }

    @Override
    public AdoptionEvidence loadDraftVsActual(AiTaskLog row) {
        Map<String, Integer> recommended = recommendedIndexes(row.getDraftValues());
        if (recommended.isEmpty()) {
            return AdoptionEvidence.withoutFact();
        }
        Map<String, List<Long>> candidates = bidEvaluationSupport.candidateSuppliers(row.getBizId());
        Map<String, Set<Long>> awarded = awardedSuppliers(row.getBizId());

        int compared = 0;
        int differed = 0;
        for (Map.Entry<String, Integer> entry : recommended.entrySet()) {
            List<Long> inOrder = candidates.get(entry.getKey());
            int index = entry.getValue() - 1;
            if (inOrder == null || index < 0 || index >= inOrder.size() || inOrder.get(index) == null) {
                continue;
            }
            Set<Long> winners = awarded.get(entry.getKey());
            // 一张明细可以拆开中标给几家，推荐的那家在里头就算按建议执行
            if (winners == null) {
                continue;
            }
            compared++;
            if (!winners.contains(inOrder.get(index))) {
                differed++;
            }
        }
        if (compared == 0) {
            return AdoptionEvidence.withoutFact();
        }
        return AdoptionEvidence.ofDraft(differed > 0,
                differed == 0 ? null : "其中 " + differed + " 个品类最终中标的不是当时推荐的那家");
    }

    /** 一个明细只取最靠前的那条推荐，与对比弹窗展示的是同一条 */
    private Map<String, Integer> recommendedIndexes(String draftValues) {
        if (draftValues == null || draftValues.isBlank()) {
            return Map.of();
        }
        Map<String, Integer> indexes = new LinkedHashMap<>();
        try {
            for (JsonNode node : objectMapper.readTree(draftValues).path("recommended")) {
                String itemKey = node.path("itemKey").asText(null);
                int supplierIndex = node.path("supplierIndex").asInt(0);
                if (itemKey == null || itemKey.isBlank() || supplierIndex <= 0) {
                    continue;
                }
                indexes.putIfAbsent(itemKey, supplierIndex);
            }
        } catch (Exception e) {
            log.warn("[AI采纳效果] 评标草稿引用读不回: {}", e.getMessage());
            return Map.of();
        }
        return indexes;
    }

    private Map<String, Set<Long>> awardedSuppliers(Long inquiryId) {
        Map<String, Set<Long>> awarded = new LinkedHashMap<>();
        for (QuoteDTO quote : quoteMapper.selectByInquiryId(inquiryId)) {
            if (quote.getItems() == null || quote.getSupplierId() == null) {
                continue;
            }
            for (QuoteItemDTO item : quote.getItems()) {
                if (item.getInquiryItemId() == null
                        || !StatusEnum.QuoteStatus.WON.getValue().equals(item.getStatus())) {
                    continue;
                }
                awarded.computeIfAbsent(String.valueOf(item.getInquiryItemId()),
                        key -> new HashSet<>()).add(quote.getSupplierId());
            }
        }
        return awarded;
    }
}
