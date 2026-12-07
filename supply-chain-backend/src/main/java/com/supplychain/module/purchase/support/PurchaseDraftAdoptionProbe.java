package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.ai.AdoptionEvidence;
import com.supplychain.common.ai.AdoptionEvidenceProbe;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.system.entity.AiTaskLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 采购单草稿的采纳效果探针：草稿建议的是「中标报价行拆到各门店的数量」，
 * 既成事实就是采购员最后存下来的那批采购明细，按行合计与门店分配两层核对。
 * <p>
 * 云端模型没被放开到商业敏感时，门店分配整列在出网前就被剔掉，草稿只剩行级数量，
 * 这时只核对行合计，不能因为少了一层就判「与建议不同」。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PurchaseDraftAdoptionProbe implements AdoptionEvidenceProbe {

    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    private final StoreMapper storeMapper;
    private final ObjectMapper objectMapper;

    @Override
    public AiTaskType task() {
        return AiTaskType.PURCHASE_ORDER_DRAFT;
    }

    @Override
    public AdoptionEvidence loadDraftVsActual(AiTaskLog row) {
        Map<String, Draft> drafts = readDraft(row == null ? null : row.getDraftValues());
        if (row == null || row.getBizId() == null || drafts.isEmpty()) {
            return AdoptionEvidence.withoutFact();
        }
        List<PurchaseOrderItem> items = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, row.getBizId())
                        .orderByAsc(PurchaseOrderItem::getId));
        if (items.isEmpty()) {
            return AdoptionEvidence.withoutFact();
        }
        Map<String, List<PurchaseOrderItem>> byRowKey = new LinkedHashMap<>();
        items.forEach(item -> byRowKey.computeIfAbsent(rowKey(item), key -> new ArrayList<>()).add(item));
        Map<Long, String> storeCodes = storeCodes(items);

        int matched = 0;
        int differed = 0;
        int missing = 0;
        for (Map.Entry<String, Draft> entry : drafts.entrySet()) {
            List<PurchaseOrderItem> actual = byRowKey.get(entry.getKey());
            if (actual == null) {
                // 建单后这行被删掉了，没有可比对的落点
                missing++;
                continue;
            }
            switch (compare(entry.getValue(), actual, storeCodes)) {
                case MATCHED -> matched++;
                case DIFFERED -> differed++;
                case NOTHING -> missing++;
            }
        }
        if (matched + differed == 0) {
            return AdoptionEvidence.withoutFact();
        }
        // 一行日志就是一张单的草稿：整单照做才算「已按建议执行」，改过的行数留在那句说明里
        String detail = differed == 0 ? null : "其中 " + differed + " 行的数量或门店分配与建议不同"
                + (missing > 0 ? "，另有 " + missing + " 行建议没能落到这张单上" : "");
        return AdoptionEvidence.ofDraft(differed > 0, detail);
    }

    private enum Outcome {
        MATCHED, DIFFERED, NOTHING
    }

    /**
     * 一行草稿的判定：门店分配能对上几家就比几家，一家都对不上时退回行合计。
     * 合计是「采购员最后存下的量」与「建议量」的比较，行被拆成几店都抵不过这一层。
     */
    private Outcome compare(Draft draft, List<PurchaseOrderItem> actual, Map<Long, String> storeCodes) {
        int compared = 0;
        boolean differed = false;
        for (Map.Entry<String, BigDecimal> entry : draft.allocations().entrySet()) {
            BigDecimal current = allocatedQuantity(actual, storeCodes, entry.getKey());
            if (current == null) {
                continue;
            }
            compared++;
            if (current.compareTo(entry.getValue()) != 0) {
                differed = true;
            }
        }
        if (compared > 0) {
            return differed ? Outcome.DIFFERED : Outcome.MATCHED;
        }
        BigDecimal total = BigDecimal.ZERO;
        for (PurchaseOrderItem item : actual) {
            total = total.add(item.getQuantity() == null ? BigDecimal.ZERO : item.getQuantity());
        }
        if (draft.total() == null) {
            return Outcome.NOTHING;
        }
        return draft.total().compareTo(total) == 0 ? Outcome.MATCHED : Outcome.DIFFERED;
    }

    /** 门店被逻辑删除或改过代号时读不回行，按「这一处没有可比对」跳过而不是判改过 */
    private BigDecimal allocatedQuantity(List<PurchaseOrderItem> actual, Map<Long, String> storeCodes, String storeCode) {
        BigDecimal sum = null;
        for (PurchaseOrderItem item : actual) {
            if (!storeCode.equals(storeCodes.get(item.getStoreId()))) {
                continue;
            }
            sum = (sum == null ? BigDecimal.ZERO : sum)
                    .add(item.getQuantity() == null ? BigDecimal.ZERO : item.getQuantity());
        }
        return sum;
    }

    private Map<Long, String> storeCodes(List<PurchaseOrderItem> items) {
        List<Long> storeIds = items.stream().map(PurchaseOrderItem::getStoreId)
                .filter(Objects::nonNull).distinct().toList();
        if (storeIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> codes = new LinkedHashMap<>();
        for (Store store : storeMapper.selectBatchIds(storeIds)) {
            String code = store.getStoreCode() == null ? "" : store.getStoreCode().trim();
            if (!code.isEmpty()) {
                codes.put(store.getId(), code);
            }
        }
        return codes;
    }

    /** 与 AiPurchaseDraftSupport 同一套行代号：有中标报价行就按它，直采单退回采购明细行 */
    private String rowKey(PurchaseOrderItem item) {
        return item.getQuoteItemId() == null ? "POI" + item.getId() : String.valueOf(item.getQuoteItemId());
    }

    private Map<String, Draft> readDraft(String draftValues) {
        if (draftValues == null || draftValues.isBlank()) {
            return Map.of();
        }
        Object parsed;
        try {
            parsed = objectMapper.convertValue(objectMapper.readTree(draftValues).path("items"), Object.class);
        } catch (Exception e) {
            log.warn("[AI采纳探针] 采购单草稿引用读不回: {}", e.getMessage());
            return Map.of();
        }
        if (!(parsed instanceof Collection<?> list)) {
            return Map.of();
        }
        Map<String, Draft> drafts = new LinkedHashMap<>();
        for (Object element : list) {
            if (!(element instanceof Map<?, ?> node)) {
                continue;
            }
            String key = text(node.get("quoteItemKey"));
            if (key == null) {
                continue;
            }
            drafts.putIfAbsent(key, new Draft(decimal(node.get("suggestedQuantity")), allocations(node.get("storeAllocation"))));
        }
        return drafts;
    }

    private Map<String, BigDecimal> allocations(Object raw) {
        Map<String, BigDecimal> byStore = new LinkedHashMap<>();
        if (!(raw instanceof Collection<?> list)) {
            return byStore;
        }
        for (Object element : list) {
            if (!(element instanceof Map<?, ?> node)) {
                continue;
            }
            String code = text(node.get("storeCode"));
            BigDecimal quantity = decimal(node.get("quantity"));
            if (code != null && quantity != null) {
                byStore.putIfAbsent(code, quantity);
            }
        }
        return byStore;
    }

    private String text(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private BigDecimal decimal(Object value) {
        if (value instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        String text = text(value);
        if (text == null) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private record Draft(BigDecimal total, Map<String, BigDecimal> allocations) {
    }
}
