package com.supplychain.module.purchase.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiCallRequest;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

/**
 * 采购单草稿的两条硬口径：单价行上有值也绝不能出网，模型的建议只能按行代号/门店代号对回来。
 * 出境键集一律写死字面量——登记表改了但这里没跟着改，说明 payload 形状变了，正是要变红的地方。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class AiPurchaseDraftSupportTest {

    private static final long ORDER_ID = 900L;
    private static final long QUOTE_ITEM_ID = 601L;
    private static final long STORE_CENTRAL = 201L;
    private static final long STORE_EAST = 202L;
    private static final long DRAFT_ID = 8801L;

    private static final Set<String> EXIT_KEYS = Set.of("rows", "quoteItemKey", "productCode", "productName",
            "specification", "unit", "suggestedQuantity", "storeAllocation", "storeCode", "quantity");

    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;
    @Mock
    private PurchaseOrderItemMapper purchaseOrderItemMapper;
    @Mock
    private StoreMapper storeMapper;
    @Mock
    private AiTaskLogQueryService aiTaskLogQueryService;

    private AiPurchaseDraftSupport support;

    @BeforeEach
    void setUp() {
        support = new AiPurchaseDraftSupport(purchaseOrderMapper, purchaseOrderItemMapper, storeMapper,
                aiTaskLogQueryService, new ObjectMapper());
    }

    @Test
    void rebuiltRequestKeepsAmountsOutAndGroupsStoresUnderTheQuoteLine() {
        givenOrder(StatusEnum.PurchaseOrderStatus.PICKING.getValue());
        givenLines(item(11L, QUOTE_ITEM_ID, STORE_CENTRAL, "10"),
                item(12L, QUOTE_ITEM_ID, STORE_EAST, "20"));
        givenStores(store(STORE_CENTRAL, "S01"), store(STORE_EAST, "S02"));

        AiCallRequest request = support.request(pending());

        assertEquals(AiTaskType.PURCHASE_ORDER_DRAFT, request.getTask());
        assertEquals(AiEnd.ADMIN, request.getEnd());
        assertEquals(AiBizType.PURCHASE_ORDER, request.getBizType());
        assertEquals(ORDER_ID, request.getBizId().longValue());
        assertEquals(30L, request.getSupplierId().longValue());
        assertEquals(Set.of("items"), request.getOutputFields());
        assertEquals(EXIT_KEYS, keys(request.getPayload()), "出境键与登记的白名单对不上");

        Map<?, ?> row = firstRow(request.getPayload());
        assertEquals(String.valueOf(QUOTE_ITEM_ID), row.get("quoteItemKey"));
        assertEquals(0, new BigDecimal("30").compareTo((BigDecimal) row.get("suggestedQuantity")));
        List<?> allocation = (List<?>) row.get("storeAllocation");
        assertEquals(2, allocation.size());
        assertEquals("S01", map(allocation.get(0)).get("storeCode"));
        assertEquals(0, new BigDecimal("20").compareTo((BigDecimal) map(allocation.get(1)).get("quantity")));
    }

    /** 直采单可能没有报价行 ID，门店又是在这单之后才被撤掉的，两处兜底键都要稳定，否则回查永远对不上 */
    @Test
    void rebuiltKeysFallBackToOrderRowsWhenUpstreamIdsAreGone() {
        givenOrder(StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue());
        givenLines(item(123L, null, STORE_CENTRAL, "6"));
        when(storeMapper.selectBatchIds(anyCollection())).thenReturn(List.of());

        Map<?, ?> row = firstRow(support.request(pending()).getPayload());

        assertEquals("POI123", row.get("quoteItemKey"));
        assertEquals("STORE-201", map(((List<?>) row.get("storeAllocation")).get(0)).get("storeCode"));
    }

    @Test
    void rebuiltRequestIsSkippedOnceTheOrderLeavesThePreEditWindow() {
        givenOrder(StatusEnum.PurchaseOrderStatus.SHIPPED.getValue());
        assertNull(support.request(pending()));
    }

    @Test
    void rebuiltRequestIsSkippedWithoutTheOrderOrItsLines() {
        assertNull(support.request(headWithoutBizId()));

        givenOrder(StatusEnum.PurchaseOrderStatus.PICKED.getValue());
        when(purchaseOrderItemMapper.selectList(any())).thenReturn(List.of());
        assertNull(support.request(pending()));
    }

    @Test
    void readBackMatchesStoreCodesAndStaysQuietOnUnchangedQuantities() {
        givenOrder(StatusEnum.PurchaseOrderStatus.PICKING.getValue());
        givenLines(item(11L, QUOTE_ITEM_ID, STORE_CENTRAL, "10"),
                item(12L, QUOTE_ITEM_ID, STORE_EAST, "20"));
        when(storeMapper.selectBatchIds(anyCollection()))
                .thenReturn(List.of(store(STORE_CENTRAL, "S01"), store(STORE_EAST, "S02")));
        when(aiTaskLogQueryService.latestDraft(AiTaskType.PURCHASE_ORDER_DRAFT, AiBizType.PURCHASE_ORDER, ORDER_ID,
                AiEnd.ADMIN))
                .thenReturn(draft("{\"items\":[{\"quoteItemKey\":\"601\",\"suggestedQuantity\":30,"
                        + "\"storeAllocation\":[{\"storeCode\":\"S01\",\"quantity\":10},"
                        + "{\"storeCode\":\"S02\",\"quantity\":16}],\"remark\":\"东门店少吃掉 4\"}],"
                        + "\"rationale\":\"分配后合计小于建议量\"}"));

        AiPurchaseDraftDTO dto = support.latest(ORDER_ID);

        assertEquals("READY", dto.getAiReason());
        assertEquals(DRAFT_ID, dto.getAiTaskId().longValue());
        assertEquals(AiTaskType.PURCHASE_ORDER_DRAFT.getRisk().name(), dto.getRiskLevel());
        AiPurchaseDraftDTO.RowSuggestion row = dto.getRows().get(0);
        assertEquals(0, new BigDecimal("30").compareTo(row.getCurrentQuantity()));
        // 建议量与本单一致时留空，别让采购员白确认一次
        assertNull(row.getSuggestedQuantity());
        assertEquals("东门店少吃掉 4", row.getRemark());
        assertNull(row.getAllocations().get(0).getSuggestedQuantity());
        assertEquals(0, new BigDecimal("16").compareTo(row.getAllocations().get(1).getSuggestedQuantity()));
        assertEquals(STORE_EAST, row.getAllocations().get(1).getStoreId().longValue());
    }

    /** 模型报出本单没有的行代号时丢掉，而不是把数量套到第一行上 */
    @Test
    void readBackDropsSuggestionsThatReferenceUnknownLines() {
        givenOrder(StatusEnum.PurchaseOrderStatus.PICKING.getValue());
        givenLines(item(11L, QUOTE_ITEM_ID, STORE_CENTRAL, "10"));
        when(aiTaskLogQueryService.latestDraft(AiTaskType.PURCHASE_ORDER_DRAFT, AiBizType.PURCHASE_ORDER, ORDER_ID,
                AiEnd.ADMIN))
                .thenReturn(draft("{\"items\":[{\"quoteItemKey\":\"999\",\"suggestedQuantity\":99}]}"));

        AiPurchaseDraftDTO.RowSuggestion row = support.latest(ORDER_ID).getRows().get(0);

        assertEquals("601", row.getRowKey());
        assertNull(row.getSuggestedQuantity());
        assertNull(row.getRemark());
        assertNull(row.getAllocations().get(0).getSuggestedQuantity());
    }

    /** 云端模型只到 S1 时 storeAllocation 整列被剔掉，行级说明仍要交付 */
    @Test
    void readBackStillDeliversRowTextWhenAllocationWasBlocked() {
        givenOrder(StatusEnum.PurchaseOrderStatus.PICKING.getValue());
        givenLines(item(11L, QUOTE_ITEM_ID, STORE_CENTRAL, "10"));
        when(aiTaskLogQueryService.latestDraft(AiTaskType.PURCHASE_ORDER_DRAFT, AiBizType.PURCHASE_ORDER, ORDER_ID,
                AiEnd.ADMIN))
                .thenReturn(draft("{\"items\":[{\"quoteItemKey\":\"601\",\"suggestedQuantity\":8,"
                        + "\"remark\":\"建议先按 8 配送\"}]}"));

        AiPurchaseDraftDTO.RowSuggestion row = support.latest(ORDER_ID).getRows().get(0);

        assertEquals(0, new BigDecimal("8").compareTo(row.getSuggestedQuantity()));
        assertNull(row.getAllocations().get(0).getSuggestedQuantity());
    }

    @Test
    void readBackTreatsUnreadableDraftColumnAsNoSuggestion() {
        givenOrder(StatusEnum.PurchaseOrderStatus.PICKING.getValue());
        givenLines(item(11L, QUOTE_ITEM_ID, STORE_CENTRAL, "10"));
        when(aiTaskLogQueryService.latestDraft(AiTaskType.PURCHASE_ORDER_DRAFT, AiBizType.PURCHASE_ORDER, ORDER_ID,
                AiEnd.ADMIN))
                .thenReturn(draft("{这不是 JSON"));

        AiPurchaseDraftDTO dto = support.latest(ORDER_ID);

        assertEquals("READY", dto.getAiReason());
        assertEquals("分配后合计小于建议量，建议按门店要货重排", dto.getRationale());
        assertNull(dto.getRows().get(0).getSuggestedQuantity());
    }

    /** 开关关掉时 latestDraft 返回 null：明细行照常给，只是没有建议，弹窗不能变成空白 */
    @Test
    void readBackWithoutDraftStillListsCurrentLines() {
        givenOrder(StatusEnum.PurchaseOrderStatus.PICKING.getValue());
        givenLines(item(11L, QUOTE_ITEM_ID, STORE_CENTRAL, "10"));
        when(storeMapper.selectBatchIds(anyCollection())).thenReturn(List.of(store(STORE_CENTRAL, "S01")));
        when(aiTaskLogQueryService.latestDraft(AiTaskType.PURCHASE_ORDER_DRAFT, AiBizType.PURCHASE_ORDER, ORDER_ID,
                AiEnd.ADMIN))
                .thenReturn(null);

        AiPurchaseDraftDTO dto = support.latest(ORDER_ID);

        assertEquals("NONE", dto.getAiReason());
        assertNull(dto.getAiTaskId());
        assertEquals(1, dto.getRows().size());
        assertEquals(0, new BigDecimal("10").compareTo(dto.getRows().get(0).getCurrentQuantity()));
    }

    @Test
    void readBackRejectsMissingOrder() {
        when(purchaseOrderMapper.selectById(ORDER_ID)).thenReturn(null);

        BusinessException error = assertThrows(BusinessException.class, () -> support.latest(ORDER_ID));

        assertEquals("PURCHASE_ORDER_NOT_FOUND", error.getErrorCode());
    }

    @Test
    void jobIsRegisteredForTheDraftTask() {
        assertEquals(AiTaskType.PURCHASE_ORDER_DRAFT, support.task());
    }

    private void givenOrder(String status) {
        PurchaseOrder order = new PurchaseOrder();
        order.setId(ORDER_ID);
        order.setOrderNo("PO-900");
        order.setSupplierId(30L);
        order.setStatus(status);
        when(purchaseOrderMapper.selectById(ORDER_ID)).thenReturn(order);
    }

    private void givenLines(PurchaseOrderItem... items) {
        when(purchaseOrderItemMapper.selectList(any())).thenReturn(List.of(items));
    }

    private void givenStores(Store... stores) {
        when(storeMapper.selectBatchIds(anyCollection())).thenReturn(List.of(stores));
    }

    /** 建单时单价与金额一定写在明细行上，这里带着它们才能证明「有值也没被送出去」 */
    private PurchaseOrderItem item(long id, Long quoteItemId, Long storeId, String quantity) {
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setId(id);
        item.setOrderId(ORDER_ID);
        item.setQuoteItemId(quoteItemId);
        item.setStoreId(storeId);
        item.setStoreName("门店" + storeId);
        item.setProductId(300L);
        item.setProductCode("P300");
        item.setProductName("土豆");
        item.setSpecification("500g/袋");
        item.setUnit("袋");
        item.setQuantity(new BigDecimal(quantity));
        item.setUnitPrice(new BigDecimal("3.20"));
        item.setSubtotal(new BigDecimal("96.00"));
        return item;
    }

    private Store store(long id, String code) {
        Store store = new Store();
        store.setId(id);
        store.setStoreCode(code);
        store.setStoreName("门店" + id);
        return store;
    }

    private AiTaskLog pending() {
        AiTaskLog head = new AiTaskLog();
        head.setId(DRAFT_ID);
        head.setTaskType(AiTaskType.PURCHASE_ORDER_DRAFT.getCode());
        head.setBizType(AiBizType.PURCHASE_ORDER);
        head.setBizId(ORDER_ID);
        return head;
    }

    private AiTaskLog headWithoutBizId() {
        AiTaskLog head = new AiTaskLog();
        head.setId(DRAFT_ID);
        head.setTaskType(AiTaskType.PURCHASE_ORDER_DRAFT.getCode());
        return head;
    }

    private AiDraftDTO draft(String draftValues) {
        return AiDraftDTO.builder()
                .logId(DRAFT_ID)
                .draftValues(draftValues)
                .rationale("分配后合计小于建议量，建议按门店要货重排")
                .confidence(new BigDecimal("0.70"))
                .model("本地模型")
                .generatedTime(LocalDateTime.now())
                .build();
    }

    private Map<?, ?> firstRow(Map<String, Object> payload) {
        return map(((List<?>) payload.get("rows")).get(0));
    }

    private Map<?, ?> map(Object node) {
        return (Map<?, ?>) node;
    }

    private Set<String> keys(Object node) {
        Set<String> keys = new LinkedHashSet<>();
        collectKeys(node, keys);
        return keys;
    }

    private void collectKeys(Object node, Set<String> keys) {
        if (node instanceof Map<?, ?> map) {
            map.forEach((key, value) -> {
                keys.add(String.valueOf(key));
                collectKeys(value, keys);
            });
        } else if (node instanceof Collection<?> list) {
            list.forEach(element -> collectKeys(element, keys));
        }
    }
}
