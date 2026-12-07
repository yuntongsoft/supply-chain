package com.supplychain.module.inquiry.support;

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
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.inquiry.vo.QuoteItemStoreAllocationVO;
import com.supplychain.module.purchase.entity.DemandAggregateItem;
import com.supplychain.module.purchase.mapper.DemandAggregateItemMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.system.dto.AiDraftDTO;
import com.supplychain.module.system.service.AiTaskLogQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 评标建议的三条硬口径：模型只给行号不改数量、分店分配与「自动分配」同源、abstain 三态不动规则列。
 * 门店分配用真实的 {@link InquiryStoreAllocationSupport} 而不是 mock，否则「合计量相等」这条断言
 * 只是在复述被测代码自己的返回值。
 *
 * @author supply-chain
 * @since 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class AiBidEvaluationSupportTest {

    private static final long INQUIRY_ID = 7L;
    private static final long INQUIRY_ITEM_ID = 101L;
    private static final long CHEAP_QUOTE_ITEM_ID = 601L;
    private static final long DEAR_QUOTE_ITEM_ID = 602L;
    private static final long STORE_CENTRAL = 201L;
    private static final long STORE_EAST = 202L;
    private static final long DRAFT_ID = 8801L;

    @Mock
    private InquiryOrderMapper inquiryOrderMapper;
    @Mock
    private InquiryOrderItemMapper inquiryOrderItemMapper;
    @Mock
    private QuoteMapper quoteMapper;
    @Mock
    private SupplierMapper supplierMapper;
    @Mock
    private QuoteItemMapper quoteItemMapper;
    @Mock
    private DemandAggregateItemMapper demandAggregateItemMapper;
    @Mock
    private AiGateway aiGateway;
    @Mock
    private AiAdoptionSupport aiAdoptionSupport;
    @Mock
    private AiTaskLogQueryService aiTaskLogQueryService;

    private InquiryStoreAllocationSupport allocationSupport;
    private AiBidEvaluationSupport support;

    @BeforeEach
    void setUp() {
        allocationSupport = new InquiryStoreAllocationSupport(
                quoteItemMapper, inquiryOrderItemMapper, demandAggregateItemMapper);
        support = new AiBidEvaluationSupport(inquiryOrderMapper, inquiryOrderItemMapper, quoteMapper,
                supplierMapper, allocationSupport, aiGateway, aiAdoptionSupport, aiTaskLogQueryService,
                new ObjectMapper());
    }

    @Test
    void abstainedCallStillDeliversRuleScores() {
        givenTwoBids();
        when(aiGateway.call(any())).thenReturn(AiCallResult.fail(
                AiErrorCode.AI_DISABLED, AiErrorCode.AI_DISABLED.getMessage(), null));

        AiBidEvaluationDTO dto = support.generate(INQUIRY_ID);

        assertEquals("AI_DISABLED", dto.getAiReason());
        assertEquals(AiTaskType.BID_EVALUATION.getRisk().name(), dto.getRiskLevel());
        assertNull(dto.getAiTaskId());
        AiBidEvaluationDTO.ItemSuggestion item = dto.getItems().get(0);
        assertEquals(2, item.getCandidates().size());
        // 没有推荐位次就不回查分配：这一行的分配由页面上原有的「自动分配」按钮负责
        assertNull(item.getAiSupplierIndex());
        assertNull(item.getAllocations());
        verifyNoInteractions(quoteItemMapper);
    }

    /**
     * 开关管的是「是否调用模型」，不是「比价列是否存在」：同一份报价在关闸与开闸下必须给出一样的分数
     */
    @Test
    void ruleBaselineIsIdenticalWithAndWithoutTheModel() {
        givenTwoBids();
        givenAllocation(CHEAP_QUOTE_ITEM_ID, "100", null);
        when(aiGateway.call(any())).thenReturn(AiCallResult.fail(
                AiErrorCode.NO_MODEL, AiErrorCode.NO_MODEL.getMessage(), null));
        List<String> offline = fingerprints(support.generate(INQUIRY_ID));

        when(aiGateway.call(any())).thenReturn(recommended(
                "{\"itemKey\":\"101\",\"supplierIndex\":1,\"rank\":1}"));
        List<String> online = fingerprints(support.generate(INQUIRY_ID));

        assertEquals(offline, online, "模型不参与的那部分计算不该受开关影响");
    }

    @Test
    void outboundRowsCarryRelativeScoresOnly() {
        givenTwoBids();
        givenAllocation(CHEAP_QUOTE_ITEM_ID, "100", null);
        when(aiGateway.call(any())).thenReturn(recommended(
                "{\"itemKey\":\"101\",\"supplierIndex\":1,\"rank\":1}"));

        support.generate(INQUIRY_ID);

        ArgumentCaptor<AiCallRequest> captor = ArgumentCaptor.forClass(AiCallRequest.class);
        verify(aiGateway).call(captor.capture());
        AiCallRequest request = captor.getValue();
        assertEquals(AiTaskType.BID_EVALUATION, request.getTask());
        assertEquals(AiEnd.ADMIN, request.getEnd());
        assertEquals(AiBizType.INQUIRY_ORDER, request.getBizType());
        assertEquals(INQUIRY_ID, request.getBizId().longValue());
        assertEquals(Set.of("recommended"), request.getOutputFields());
        assertNull(request.getDeclaredLevel(), "分级取环节登记值，调用侧不该自行写高");

        Map<String, Object> payload = request.getPayload();
        assertEquals("XJ-2026-0007", payload.get("inquiryKey"));
        List<?> rows = (List<?>) payload.get("rows");
        assertEquals(2, rows.size());
        Map<?, ?> first = (Map<?, ?>) rows.get(0);
        assertEquals(1, ((Number) first.get("supplierIndex")).intValue());
        assertFalse(first.containsKey("unitPrice"), "单价不许出境，只能送 priceIndex");
        assertFalse(first.containsKey("purchasePrice"));
        assertFalse(first.containsKey("totalAmount"));
        assertTrue(new BigDecimal(String.valueOf(first.get("priceIndex"))).compareTo(BigDecimal.ZERO) > 0);
    }

    /**
     * 推荐行的分店分配就是点「自动分配」得到的那一份，合计量与每店数量都不许差
     */
    @Test
    void recommendedAllocationEqualsTheExistingAutoAllocateResult() {
        givenTwoBids();
        givenAllocation(CHEAP_QUOTE_ITEM_ID, "100", null);
        when(aiGateway.call(any())).thenReturn(recommended(
                "{\"itemKey\":\"101\",\"supplierIndex\":1,\"rank\":1}"));

        AiBidEvaluationDTO dto = support.generate(INQUIRY_ID);
        AiBidEvaluationDTO.ItemSuggestion item = dto.getItems().get(0);

        assertEquals(1, item.getAiSupplierIndex().intValue());
        assertEquals(CHEAP_QUOTE_ITEM_ID, item.getAiQuoteItemId().longValue());
        List<QuoteItemStoreAllocationVO.StoreAllocation> baseline =
                allocationSupport.autoAllocateStores(CHEAP_QUOTE_ITEM_ID);
        assertEquals(baseline.size(), item.getAllocations().size());
        BigDecimal expectedTotal = BigDecimal.ZERO;
        for (QuoteItemStoreAllocationVO.StoreAllocation row : baseline) {
            expectedTotal = expectedTotal.add(row.getQuantity());
            AiBidEvaluationDTO.AllocationRow hit = allocationOf(item, row.getStoreId());
            assertEquals(0, row.getQuantity().compareTo(hit.getQuantity()), "门店 " + row.getStoreId());
        }
        assertEquals(0, expectedTotal.compareTo(totalAllocation(item)), "AI 分配合计量必须等于自动分配");
        // 可供量 100 覆盖 50 的需求，没有缺口就不该编一句出来
        assertNull(item.getAllocationNote());
    }

    /**
     * 上一家已经占满中心店时，分母必须是扣减后的剩余需求，否则两个中标行相加会超出门店真实要货量
     */
    @Test
    void allocationBasisIsDemandLeftByOtherSuppliers() {
        givenTwoBids();
        givenAllocation(CHEAP_QUOTE_ITEM_ID, "100",
                "[{\"storeId\":201,\"storeName\":\"中心店\",\"quantity\":30}]");
        when(aiGateway.call(any())).thenReturn(recommended(
                "{\"itemKey\":\"101\",\"supplierIndex\":1,\"rank\":1}"));

        AiBidEvaluationDTO.ItemSuggestion item = support.generate(INQUIRY_ID).getItems().get(0);

        assertEquals(0, new BigDecimal("20").compareTo(totalAllocation(item)),
                "中心店已被占满，只能分东区店剩下的 20");
        AiBidEvaluationDTO.AllocationRow central = allocationOf(item, STORE_CENTRAL);
        assertEquals(0, BigDecimal.ZERO.compareTo(central.getQuantity()));
        assertEquals(0, new BigDecimal("30").compareTo(central.getAllocatedByOthers()));
        assertTrue(central.getNote().contains("已被其他供应商分配 30"), central.getNote());
        AiBidEvaluationDTO.AllocationRow east = allocationOf(item, STORE_EAST);
        assertEquals(0, new BigDecimal("20").compareTo(east.getQuantity()));
        assertNull(east.getNote(), "没被占用的门店不该有缺口说明");
    }

    /**
     * 供不应求时缺口要落到门店：只给一个总量，采购员看不出哪几家店还得另找供应商
     */
    @Test
    void shortfallIsVisiblePerStoreAndOnTheItem() {
        givenTwoBids();
        givenAllocation(CHEAP_QUOTE_ITEM_ID, "10", null);
        when(aiGateway.call(any())).thenReturn(recommended(
                "{\"itemKey\":\"101\",\"supplierIndex\":1,\"rank\":1}"));

        AiBidEvaluationDTO.ItemSuggestion item = support.generate(INQUIRY_ID).getItems().get(0);

        assertTrue(item.getAllocationNote().contains("20%"), item.getAllocationNote());
        assertTrue(allocationOf(item, STORE_CENTRAL).getNote().contains("本次未分配 24"),
                allocationOf(item, STORE_CENTRAL).getNote());
        assertTrue(allocationOf(item, STORE_EAST).getNote().contains("本次未分配 16"),
                allocationOf(item, STORE_EAST).getNote());
        assertTrue(totalAllocation(item).compareTo(new BigDecimal("10")) <= 0, "分配总数不得超过可供量");
    }

    /**
     * 直接询价没有要货汇总也没有需求量：得分照出，分配退回手工拆分，不能因为不能分配就整条不给建议
     */
    @Test
    void directInquiryStillDeliversScoresWithoutAllocation() {
        InquiryOrderItem direct = inquiryItem(null);
        direct.setQuantity(null);
        givenBids(direct);
        when(aiGateway.call(any())).thenReturn(recommended(
                "{\"itemKey\":\"101\",\"supplierIndex\":1,\"rank\":1}"));
        when(inquiryOrderItemMapper.selectById(INQUIRY_ITEM_ID)).thenReturn(direct);
        when(quoteItemMapper.selectById(CHEAP_QUOTE_ITEM_ID)).thenReturn(
                quoteItem(CHEAP_QUOTE_ITEM_ID, new BigDecimal("100")));
        when(quoteItemMapper.selectList(any())).thenReturn(List.of());

        AiBidEvaluationDTO dto = support.generate(INQUIRY_ID);
        AiBidEvaluationDTO.ItemSuggestion item = dto.getItems().get(0);

        assertEquals(1, item.getAiSupplierIndex().intValue());
        assertNull(item.getAllocations());
        assertTrue(item.getAllocationNote().contains("手工拆分"), item.getAllocationNote());
        assertTrue(item.getCandidates().get(0).getMissing().contains("supply"), "没有需求量就不该硬算可供率");
    }

    /**
     * 模型报了一个输入里没有的行号时，这一行退回「无推荐」而不是硬套本地第一名
     */
    @Test
    void unknownSupplierIndexIsDroppedInsteadOfFallingBackToRankOne() {
        givenTwoBids();
        when(aiGateway.call(any())).thenReturn(recommended(
                "{\"itemKey\":\"101\",\"supplierIndex\":9,\"rank\":1}"));

        AiBidEvaluationDTO dto = support.generate(INQUIRY_ID);
        AiBidEvaluationDTO.ItemSuggestion item = dto.getItems().get(0);

        assertEquals("READY", dto.getAiReason());
        assertEquals("低价且质保满足", dto.getRationale());
        assertNull(item.getAiSupplierIndex());
        assertNull(item.getAiQuoteItemId());
        verifyNoInteractions(quoteItemMapper);
    }

    @Test
    void reopeningTheDialogReadsTheDraftWithoutAnotherCall() {
        givenTwoBids();
        givenAllocation(DEAR_QUOTE_ITEM_ID, "100", null);
        when(aiTaskLogQueryService.latestDraft(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, INQUIRY_ID,
                AiEnd.ADMIN))
                .thenReturn(AiDraftDTO.builder()
                        .logId(DRAFT_ID)
                        .draftValues("{\"recommended\":["
                                + "{\"itemKey\":\"101\",\"supplierIndex\":2,\"rank\":1},"
                                + "{\"itemKey\":\"101\",\"supplierIndex\":1,\"rank\":2}]}")
                        .rationale("第二家质保更长")
                        .confidence(new BigDecimal("0.62"))
                        .model("本地模型")
                        .build());

        AiBidEvaluationDTO dto = support.latest(INQUIRY_ID);

        assertEquals("READY", dto.getAiReason());
        assertEquals(DRAFT_ID, dto.getAiTaskId().longValue());
        assertEquals("本地模型", dto.getModel());
        assertEquals("第二家质保更长", dto.getRationale());
        // 一次弹窗回读不该再花 5~30 秒，也不该多插一行日志
        verifyNoInteractions(aiGateway);
        AiBidEvaluationDTO.ItemSuggestion item = dto.getItems().get(0);
        // 对比弹窗按商品分页签，回查行少了 productId 就对不上签
        assertEquals(3001L, item.getProductId().longValue());
        assertEquals(2, item.getAiSupplierIndex().intValue());
        assertEquals(DEAR_QUOTE_ITEM_ID, item.getAiQuoteItemId().longValue());
        assertEquals(0, new BigDecimal("50").compareTo(totalAllocation(item)));
    }

    @Test
    void dialogWithoutAnyDraftShowsScoresAndSaysNothingWasCalled() {
        givenTwoBids();

        AiBidEvaluationDTO dto = support.latest(INQUIRY_ID);

        assertEquals("NONE", dto.getAiReason());
        assertNull(dto.getAiTaskId());
        assertEquals(2, dto.getItems().get(0).getCandidates().size());
        verifyNoInteractions(aiGateway);
        verifyNoInteractions(quoteItemMapper);
    }

    @Test
    void malformedDraftDegradesToNoRecommendation() {
        givenTwoBids();
        when(aiTaskLogQueryService.latestDraft(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER, INQUIRY_ID,
                AiEnd.ADMIN))
                .thenReturn(AiDraftDTO.builder().logId(DRAFT_ID)
                        .draftValues("{\"recommended\":\"不是数组\"}").build());

        AiBidEvaluationDTO dto = support.latest(INQUIRY_ID);

        assertEquals(DRAFT_ID, dto.getAiTaskId().longValue());
        assertNull(dto.getItems().get(0).getAiSupplierIndex());
        assertNull(dto.getItems().get(0).getAllocations());
    }

    @Test
    void missingInquiryIsStillABusinessErrorNotAnEmptySuggestion() {
        when(inquiryOrderMapper.selectById(INQUIRY_ID)).thenReturn(null);

        BusinessException error = assertThrows(BusinessException.class, () -> support.generate(INQUIRY_ID));

        assertEquals("RESOURCE_NOT_FOUND", error.getErrorCode());
        verifyNoInteractions(aiGateway);
    }

    /**
     * 建询价时会替每家受邀供应商插一行待报价占位明细（单价为空），此时没有可比口径：
     * 占位行不能算报价，否则一次注定没有内容的模型调用既要人等 5~30 秒，又在调用记录里留下一条看不出原因的失败
     */
    @Test
    void pendingPlaceholderLinesNeitherCallTheModelNorProduceRows() {
        InquiryOrder inquiry = new InquiryOrder();
        inquiry.setId(INQUIRY_ID);
        inquiry.setInquiryNo("XJ-2026-0007");
        when(inquiryOrderMapper.selectById(INQUIRY_ID)).thenReturn(inquiry);
        when(inquiryOrderItemMapper.selectList(any())).thenReturn(List.of(inquiryItem("11,12")));
        QuoteDTO pending = quote(501L, 9001L, "绿源蔬菜", CHEAP_QUOTE_ITEM_ID, "3.50", "3天", "YEAR_1");
        pending.getItems().get(0).setUnitPrice(null);
        when(quoteMapper.selectByInquiryId(INQUIRY_ID)).thenReturn(List.of(pending));

        AiBidEvaluationDTO dto = support.generate(INQUIRY_ID);

        assertEquals("NONE", dto.getAiReason());
        assertTrue(dto.getItems().isEmpty());
        verifyNoInteractions(aiGateway);
    }

    @Test
    void dismissMarksTheDraftUnderThisInquiry() {
        try (MockedStatic<LoginUserUtil> loginUser = mockStatic(LoginUserUtil.class)) {
            loginUser.when(LoginUserUtil::getOperatorId).thenReturn(8L);
            when(aiAdoptionSupport.ignore(any(), any(), any(), any(), any())).thenReturn(true);

            assertTrue(support.dismiss(INQUIRY_ID, DRAFT_ID));

            verify(aiAdoptionSupport).ignore(AiTaskType.BID_EVALUATION, AiBizType.INQUIRY_ORDER,
                    INQUIRY_ID, DRAFT_ID, 8L);
        }
    }

    /**
     * 已采纳或别单的行都退回 false，由接口给一句「已被处置」，不能静默成功
     */
    @Test
    void dismissOfHandledOrForeignDraftIsNotASilentSuccess() {
        try (MockedStatic<LoginUserUtil> loginUser = mockStatic(LoginUserUtil.class)) {
            loginUser.when(LoginUserUtil::getOperatorId).thenReturn(8L);
            when(aiAdoptionSupport.ignore(any(), any(), any(), any(), any())).thenReturn(false);

            assertFalse(support.dismiss(INQUIRY_ID, DRAFT_ID));
        }
    }

    private void givenTwoBids() {
        givenBids(inquiryItem("11,12"));
    }

    /** 两家报价：601 单价低、质保一年，602 单价高、供货慢，本地第一名是 601 */
    private void givenBids(InquiryOrderItem demand) {
        InquiryOrder inquiry = new InquiryOrder();
        inquiry.setId(INQUIRY_ID);
        inquiry.setInquiryNo("XJ-2026-0007");
        when(inquiryOrderMapper.selectById(INQUIRY_ID)).thenReturn(inquiry);
        when(inquiryOrderItemMapper.selectList(any())).thenReturn(List.of(demand));
        when(quoteMapper.selectByInquiryId(INQUIRY_ID)).thenReturn(List.of(
                quote(501L, 9001L, "绿源蔬菜", CHEAP_QUOTE_ITEM_ID, "3.50", "3天", "YEAR_1"),
                quote(502L, 9002L, "顺鑫生鲜", DEAR_QUOTE_ITEM_ID, "4.20", "7天", "DAYS_90")));
        when(supplierMapper.selectBatchIds(any())).thenReturn(List.of(
                supplier(9001L, "60.00"), supplier(9002L, "20.00")));
    }

    /** 中心店要 30、东区店要 20；otherAllocations 是上一家中标行已提交的门店分配 */
    private void givenAllocation(long quoteItemId, String maxSupply, String otherAllocations) {
        when(inquiryOrderItemMapper.selectById(INQUIRY_ITEM_ID)).thenReturn(inquiryItem("11,12"));
        when(quoteItemMapper.selectById(quoteItemId)).thenReturn(quoteItem(quoteItemId, new BigDecimal(maxSupply)));
        when(demandAggregateItemMapper.selectBatchIds(any())).thenReturn(List.of(
                demand(11L, STORE_CENTRAL, "中心店", "30"),
                demand(12L, STORE_EAST, "东区店", "20")));
        QuoteItem other = new QuoteItem();
        other.setId(quoteItemId == CHEAP_QUOTE_ITEM_ID ? DEAR_QUOTE_ITEM_ID : CHEAP_QUOTE_ITEM_ID);
        other.setInquiryItemId(INQUIRY_ITEM_ID);
        other.setStoreAllocations(otherAllocations);
        when(quoteItemMapper.selectList(any())).thenReturn(List.of(other));
    }

    private AiCallResult recommended(String... rows) {
        List<Object> recommended = new ArrayList<>();
        ObjectMapper json = new ObjectMapper();
        for (String row : rows) {
            try {
                recommended.add(json.readValue(row, Map.class));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
        return AiCallResult.builder()
                .success(true)
                .aiTaskId(DRAFT_ID)
                .values(Map.of("recommended", recommended))
                .rationale("低价且质保满足")
                .confidence(new BigDecimal("0.78"))
                .model("本地模型")
                .build();
    }

    private List<String> fingerprints(AiBidEvaluationDTO dto) {
        return dto.getItems().stream()
                .flatMap(item -> item.getCandidates().stream())
                .map(candidate -> candidate.getSupplierIndex() + "/" + candidate.getRank() + "/"
                        + candidate.getScore() + "/" + candidate.getDimensions() + "/" + candidate.getMissing())
                .toList();
    }

    private AiBidEvaluationDTO.AllocationRow allocationOf(AiBidEvaluationDTO.ItemSuggestion item, long storeId) {
        return item.getAllocations().stream()
                .filter(row -> row.getStoreId() != null && row.getStoreId() == storeId)
                .findFirst()
                .orElseThrow(() -> new AssertionError("缺少门店 " + storeId + " 的分配行"));
    }

    private BigDecimal totalAllocation(AiBidEvaluationDTO.ItemSuggestion item) {
        return item.getAllocations().stream()
                .map(AiBidEvaluationDTO.AllocationRow::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private InquiryOrderItem inquiryItem(String aggregateItemIds) {
        InquiryOrderItem item = new InquiryOrderItem();
        item.setId(INQUIRY_ITEM_ID);
        item.setInquiryId(INQUIRY_ID);
        item.setProductId(3001L);
        item.setProductCode("P-3001");
        item.setProductName("黄心土豆");
        item.setQuantity(new BigDecimal("50"));
        item.setAggregateItemIds(aggregateItemIds);
        return item;
    }

    private QuoteDTO quote(long quoteId, long supplierId, String supplierName, long quoteItemId,
                           String unitPrice, String supplyCycle, String warranty) {
        QuoteDTO quote = new QuoteDTO();
        quote.setId(quoteId);
        quote.setInquiryId(INQUIRY_ID);
        quote.setSupplierId(supplierId);
        quote.setSupplierName(supplierName);
        quote.setSupplyCycle(supplyCycle);
        quote.setDeliveryMode("DOOR_TO_DOOR");
        quote.setPerformanceScore(new BigDecimal("4.5"));
        QuoteItemDTO item = new QuoteItemDTO();
        item.setId(quoteItemId);
        item.setQuoteId(quoteId);
        item.setInquiryItemId(INQUIRY_ITEM_ID);
        item.setProductId(3001L);
        item.setProductCode("P-3001");
        item.setProductName("黄心土豆");
        item.setUnitPrice(new BigDecimal(unitPrice));
        item.setMaxSupplyQuantity(new BigDecimal("100"));
        item.setWarranty(warranty);
        quote.setItems(List.of(item));
        return quote;
    }

    private QuoteItem quoteItem(long quoteItemId, BigDecimal maxSupplyQuantity) {
        QuoteItem item = new QuoteItem();
        item.setId(quoteItemId);
        item.setInquiryItemId(INQUIRY_ITEM_ID);
        item.setProductId(3001L);
        item.setProductName("黄心土豆");
        item.setMaxSupplyQuantity(maxSupplyQuantity);
        return item;
    }

    private DemandAggregateItem demand(long id, long storeId, String storeName, String quantity) {
        DemandAggregateItem item = new DemandAggregateItem();
        item.setId(id);
        item.setStoreId(storeId);
        item.setStoreName(storeName);
        item.setProductId(3001L);
        item.setTotalQuantity(new BigDecimal(quantity));
        return item;
    }

    private Supplier supplier(long supplierId, String winRate) {
        Supplier supplier = new Supplier();
        supplier.setId(supplierId);
        supplier.setWinRate(new BigDecimal(winRate));
        supplier.setPerformanceScore(new BigDecimal("4.5"));
        return supplier;
    }
}
