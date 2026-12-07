package com.supplychain.module.supplier.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.ai.AdoptionEvidence;
import com.supplychain.common.ai.AdoptionEvidenceProbe;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.dto.QuoteItemDTO;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.system.entity.AiTaskLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 报价识别的采纳效果：草稿预填的单价与最大供货量，对供应商最终提交的那份报价。
 * 识别只到「预填」，供应商改完才提交，所以这里的既成事实是 {@code quote_item} 的当前值，
 * 而不是识别结果被回显过——回显过一次不等于用了。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QuoteRecognitionAdoptionProbe implements AdoptionEvidenceProbe {

    private final QuoteMapper quoteMapper;
    private final ObjectMapper objectMapper;

    @Override
    public AiTaskType task() {
        return AiTaskType.QUOTE_OCR;
    }

    @Override
    public AdoptionEvidence loadDraftVsActual(AiTaskLog row) {
        Map<String, DraftLine> draft = draftLines(row.getDraftValues());
        if (draft.isEmpty() || row.getSupplierId() == null) {
            return AdoptionEvidence.withoutFact();
        }
        Map<String, QuoteItemDTO> submitted = submittedLines(row.getBizId(), row.getSupplierId());
        if (submitted.isEmpty()) {
            return AdoptionEvidence.withoutFact();
        }

        int matched = 0;
        int differed = 0;
        for (Map.Entry<String, DraftLine> entry : draft.entrySet()) {
            QuoteItemDTO actual = submitted.get(entry.getKey());
            if (actual == null) {
                continue;
            }
            DraftLine suggested = entry.getValue();
            boolean priceSeen = suggested.unitPrice != null && actual.getUnitPrice() != null;
            boolean quantitySeen = suggested.maxSupplyQuantity != null && actual.getMaxSupplyQuantity() != null;
            if (!priceSeen && !quantitySeen) {
                continue;
            }
            boolean same = (!priceSeen || suggested.unitPrice.compareTo(actual.getUnitPrice()) == 0)
                    && (!quantitySeen || suggested.maxSupplyQuantity.compareTo(actual.getMaxSupplyQuantity()) == 0);
            if (same) {
                matched++;
            } else {
                differed++;
            }
        }
        if (matched + differed == 0) {
            return AdoptionEvidence.withoutFact();
        }
        // 一行日志就是这一份报价的识别结果：整份照抄才算「已按建议执行」，改过的行数留在说明里
        return AdoptionEvidence.ofDraft(differed > 0,
                differed == 0 ? null : "其中 " + differed + " 行改过单价或最大供货量");
    }

    private Map<String, DraftLine> draftLines(String draftValues) {
        if (draftValues == null || draftValues.isBlank()) {
            return Map.of();
        }
        Map<String, DraftLine> lines = new LinkedHashMap<>();
        try {
            for (JsonNode node : objectMapper.readTree(draftValues).path("items")) {
                String itemKey = node.path("itemKey").asText(null);
                if (itemKey == null || itemKey.isBlank()) {
                    continue;
                }
                DraftLine line = new DraftLine(
                        decimal(node.path("unitPrice").asText(null)),
                        decimal(node.path("maxSupplyQuantity").asText(null)));
                if (line.unitPrice == null && line.maxSupplyQuantity == null) {
                    continue;
                }
                lines.putIfAbsent(itemKey, line);
            }
        } catch (Exception e) {
            log.warn("[AI采纳效果] 报价识别草稿读不回: {}", e.getMessage());
            return Map.of();
        }
        return lines;
    }

    /** 未提交的报价在明细上留的是空价占位行，只有真填过价的行才算既成事实 */
    private Map<String, QuoteItemDTO> submittedLines(Long inquiryId, Long supplierId) {
        QuoteDTO quote = quoteMapper.selectByInquiryAndSupplier(inquiryId, supplierId);
        if (quote == null || quote.getItems() == null) {
            return Map.of();
        }
        Map<String, QuoteItemDTO> lines = new LinkedHashMap<>();
        for (QuoteItemDTO item : quote.getItems()) {
            if (item.getInquiryItemId() == null || item.getUnitPrice() == null
                    || item.getUnitPrice().signum() <= 0) {
                continue;
            }
            lines.put(String.valueOf(item.getInquiryItemId()), item);
        }
        return lines;
    }

    private BigDecimal decimal(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(text.trim().replace(",", ""));
        } catch (NumberFormatException e) {
            // 模型写的是「面议」「12块5」这类原文，读不成数字就没有可比值
            return null;
        }
    }

    private static final class DraftLine {
        private final BigDecimal unitPrice;
        private final BigDecimal maxSupplyQuantity;

        private DraftLine(BigDecimal unitPrice, BigDecimal maxSupplyQuantity) {
            this.unitPrice = unitPrice;
            this.maxSupplyQuantity = maxSupplyQuantity;
        }
    }
}
