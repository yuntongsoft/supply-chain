package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiDraftJob;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.purchase.dto.AiPurchaseDraftDTO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.system.dto.AiDraftDTO;
import com.supplychain.module.system.entity.AiTaskLog;
import com.supplychain.module.system.service.AiTaskLogQueryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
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
 * 采购单草稿：建单事务提交后由 AiDraftPipeline 调起，把这张已成形的采购单按
 * 「中标报价行 → 门店」两层读一遍，交给模型核对分配是否自相矛盾。
 * <p>
 * 单价与金额一律不出网，模型只能引用行代号与门店代号；建议不改动采购单，
 * 落地仍由采购员在预编辑弹窗保存，改门店数量的门在门店分配而不是这里。
 *
 * @author supply-chain
 * @since 2026-12-06
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiPurchaseDraftSupport implements AiDraftJob {

    /** 模型只允许回答这一列，其余字段在网关按 outputFields 丢弃 */
    private static final String ITEMS = "items";

    private static final String READY = "READY";

    /** 回查路径本轮没有调用模型，与「调用失败」是两件事，不能共用一个码 */
    private static final String NONE = "NONE";

    /** 与预编辑接口的状态门禁同一组：发货后数量已经进了履约，建议没有落点 */
    private static final Set<String> PRE_EDITABLE = Set.of(
            StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue(),
            StatusEnum.PurchaseOrderStatus.PICKING.getValue(),
            StatusEnum.PurchaseOrderStatus.PICKED.getValue());

    private final PurchaseOrderMapper purchaseOrderMapper;
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    private final StoreMapper storeMapper;
    private final AiTaskLogQueryService aiTaskLogQueryService;
    private final ObjectMapper objectMapper;

    @Override
    public AiTaskType task() {
        return AiTaskType.PURCHASE_ORDER_DRAFT;
    }

    /**
     * 只凭采购单行重建请求，进程重启后兜底补跑走的也是这里。
     * 单据被删、已发货或没有明细时返回 null，由串联行按 INVALIDATED 收口。
     */
    @Override
    public AiCallRequest request(AiTaskLog head) {
        PurchaseOrder order = head.getBizId() == null ? null : purchaseOrderMapper.selectById(head.getBizId());
        if (order == null || !PRE_EDITABLE.contains(order.getStatus())) {
            return null;
        }
        List<Line> lines = lines(order.getId());
        if (lines.isEmpty()) {
            return null;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("rows", lines.stream().map(this::payloadRow).toList());
        return AiCallRequest.builder()
                .task(AiTaskType.PURCHASE_ORDER_DRAFT)
                .end(AiEnd.ADMIN)
                .bizType(AiBizType.PURCHASE_ORDER)
                .bizId(order.getId())
                .supplierId(order.getSupplierId())
                .payload(payload)
                .outputFields(Set.of(ITEMS))
                .build();
    }

    /**
     * 预编辑弹窗打开时的回查：只读最近一条未处置的草稿，不产生新调用、不落新行，所以可以是 GET。
     * 行与门店按当前明细重列，草稿只贡献建议值——草稿生成后又补了门店的，那几行不会被漏掉。
     * 云端模型只到 S1 时 storeAllocation 整列被脱敏剔掉，建议就只剩行级说明。
     */
    public AiPurchaseDraftDTO latest(Long orderId) {
        PurchaseOrder order = purchaseOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException("PURCHASE_ORDER_NOT_FOUND", "采购单不存在");
        }
        List<Line> lines = lines(orderId);
        AiDraftDTO draft = aiTaskLogQueryService.latestDraft(
                AiTaskType.PURCHASE_ORDER_DRAFT, AiBizType.PURCHASE_ORDER, orderId, AiEnd.ADMIN);
        if (draft == null) {
            return base(order, lines, Collections.emptyMap(), NONE).build();
        }
        return base(order, lines, readItems(draft.getDraftValues()), READY)
                .aiTaskId(draft.getLogId())
                .model(draft.getModel())
                .confidence(draft.getConfidence())
                .rationale(draft.getRationale())
                .generatedTime(draft.getGeneratedTime())
                .build();
    }

    private AiPurchaseDraftDTO.AiPurchaseDraftDTOBuilder base(PurchaseOrder order, List<Line> lines,
                                                              Map<String, Map<?, ?>> byRowKey, String reason) {
        return AiPurchaseDraftDTO.builder()
                .orderId(order.getId())
                .orderNo(order.getOrderNo())
                .riskLevel(AiTaskType.PURCHASE_ORDER_DRAFT.getRisk().name())
                .aiReason(reason)
                .rows(rows(lines, byRowKey));
    }

    /**
     * 按中标报价行归并采购明细：同一商品按门店拆成多行，建议要落在整行上才对得上门店分配，
     * 而 purchase_order_item 一行就是一个门店，所以行级数量是这些行的合计。
     */
    private List<Line> lines(Long orderId) {
        List<PurchaseOrderItem> items = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, orderId)
                        .orderByAsc(PurchaseOrderItem::getId));
        if (items.isEmpty()) {
            return List.of();
        }
        Map<Long, String> storeCodes = storeCodes(items);
        Map<String, List<PurchaseOrderItem>> grouped = new LinkedHashMap<>();
        for (PurchaseOrderItem item : items) {
            grouped.computeIfAbsent(rowKey(item), key -> new ArrayList<>()).add(item);
        }
        List<Line> lines = new ArrayList<>(grouped.size());
        for (Map.Entry<String, List<PurchaseOrderItem>> entry : grouped.entrySet()) {
            List<StoreLine> stores = new ArrayList<>(entry.getValue().size());
            BigDecimal total = BigDecimal.ZERO;
            for (PurchaseOrderItem item : entry.getValue()) {
                BigDecimal quantity = item.getQuantity() == null ? BigDecimal.ZERO : item.getQuantity();
                stores.add(new StoreLine(item.getStoreId(),
                        storeCodes.getOrDefault(item.getStoreId(), "STORE-" + item.getStoreId()),
                        item.getStoreName(), quantity));
                total = total.add(quantity);
            }
            PurchaseOrderItem first = entry.getValue().get(0);
            lines.add(new Line(entry.getKey(), first.getProductCode(), first.getProductName(),
                    first.getSpecification(), first.getUnit(), stores, total));
        }
        return lines;
    }

    /** 门店被逻辑删除后 selectBatchIds 读不到行，用稳定代号兜住，模型带回的别名才认得出是哪本店 */
    private Map<Long, String> storeCodes(List<PurchaseOrderItem> items) {
        List<Long> storeIds = items.stream().map(PurchaseOrderItem::getStoreId)
                .filter(Objects::nonNull).distinct().toList();
        if (storeIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> codes = new LinkedHashMap<>();
        for (Store store : storeMapper.selectBatchIds(storeIds)) {
            String code = store.getStoreCode() == null ? "" : store.getStoreCode().trim();
            codes.put(store.getId(), code.isEmpty() ? "STORE-" + store.getId() : code);
        }
        return codes;
    }

    private Map<String, Object> payloadRow(Line line) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("quoteItemKey", line.rowKey());
        put(row, "productCode", line.productCode());
        put(row, "productName", line.productName());
        put(row, "specification", line.specification());
        put(row, "unit", line.unit());
        row.put("suggestedQuantity", line.total());
        List<Map<String, Object>> allocation = new ArrayList<>(line.stores().size());
        for (StoreLine store : line.stores()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("storeCode", store.storeCode());
            entry.put("quantity", store.quantity());
            allocation.add(entry);
        }
        row.put("storeAllocation", allocation);
        return row;
    }

    private void put(Map<String, Object> row, String key, Object value) {
        if (value != null) {
            row.put(key, value);
        }
    }

    /** 模型报的行代号不在本单明细里时按「无建议」处理，而不是硬套到第一行 */
    private List<AiPurchaseDraftDTO.RowSuggestion> rows(List<Line> lines, Map<String, Map<?, ?>> byRowKey) {
        Set<String> unmatched = new LinkedHashSet<>(byRowKey.keySet());
        List<AiPurchaseDraftDTO.RowSuggestion> rows = new ArrayList<>(lines.size());
        for (Line line : lines) {
            Map<?, ?> node = byRowKey.get(line.rowKey());
            unmatched.remove(line.rowKey());
            List<AiPurchaseDraftDTO.AllocationSuggestion> allocations = new ArrayList<>(line.stores().size());
            for (StoreLine store : line.stores()) {
                BigDecimal suggested = node == null ? null : allocationQuantity(node, store.storeCode());
                allocations.add(AiPurchaseDraftDTO.AllocationSuggestion.builder()
                        .storeId(store.storeId())
                        .storeName(store.storeName())
                        .currentQuantity(store.quantity())
                        .suggestedQuantity(differ(suggested, store.quantity()))
                        .build());
            }
            rows.add(AiPurchaseDraftDTO.RowSuggestion.builder()
                    .rowKey(line.rowKey())
                    .productCode(line.productCode())
                    .productName(line.productName())
                    .unit(line.unit())
                    .currentQuantity(line.total())
                    .suggestedQuantity(differ(node == null ? null : decimal(node.get("suggestedQuantity")), line.total()))
                    .remark(text(node == null ? null : node.get("remark")))
                    .allocations(allocations)
                    .build());
        }
        if (!unmatched.isEmpty()) {
            log.warn("[AI采购草稿] 模型返回 {} 条建议的行代号不在本单明细内，已丢弃: {}",
                    unmatched.size(), unmatched);
        }
        return rows;
    }

    /** 建议量与本单一致时留空：把「没改」显示成一条待确认，采购员会白点一次 */
    private BigDecimal differ(BigDecimal suggested, BigDecimal current) {
        if (suggested == null || suggested.compareTo(current) == 0) {
            return null;
        }
        return suggested;
    }

    private BigDecimal allocationQuantity(Map<?, ?> node, String storeCode) {
        if (!(node.get("storeAllocation") instanceof Collection<?> list)) {
            return null;
        }
        for (Object element : list) {
            if (element instanceof Map<?, ?> entry && storeCode.equals(text(entry.get("storeCode")))) {
                return decimal(entry.get("quantity"));
            }
        }
        return null;
    }

    /**
     * draft_values 存的是模型原文，同一行被重复回答时以第一条为准；
     * 整列读不回时按「没有建议」处理，不能让预编辑弹窗 500
     */
    private Map<String, Map<?, ?>> readItems(String draftValues) {
        if (draftValues == null || draftValues.isBlank()) {
            return Collections.emptyMap();
        }
        Object parsed;
        try {
            parsed = objectMapper.convertValue(objectMapper.readTree(draftValues).path(ITEMS), Object.class);
        } catch (Exception e) {
            log.warn("[AI采购草稿] 草稿引用解析失败: {}", e.getMessage());
            return Collections.emptyMap();
        }
        if (!(parsed instanceof Collection<?> list)) {
            return Collections.emptyMap();
        }
        Map<String, Map<?, ?>> byRowKey = new LinkedHashMap<>();
        for (Object element : list) {
            if (element instanceof Map<?, ?> node) {
                String key = text(node.get("quoteItemKey"));
                if (key != null) {
                    byRowKey.putIfAbsent(key, node);
                }
            }
        }
        return byRowKey;
    }

    /** 直采单可能没有 quote_item_id，退回采购明细行 ID 也能稳定对回去 */
    private String rowKey(PurchaseOrderItem item) {
        return item.getQuoteItemId() == null ? "POI" + item.getId() : String.valueOf(item.getQuoteItemId());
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

    private record StoreLine(Long storeId, String storeCode, String storeName, BigDecimal quantity) {
    }

    private record Line(String rowKey, String productCode, String productName, String specification,
                        String unit, List<StoreLine> stores, BigDecimal total) {
    }
}
