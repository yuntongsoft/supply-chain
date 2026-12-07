package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiCallResult;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.ai.AiTrigger;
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
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 审批风险摘要的口径：规则信号与模型解耦（不点摘要也要有结论）、样本不足时不给基线、
 * 整单只报最紧张的一行、日均按各行自己的回溯窗口算，以及出境的单据标识只是 PR/PO + 主键。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class ApprovalRiskSupportTest {

    private static final long REQUEST_ID = 1L;
    private static final long ORDER_ID = 900L;
    private static final long STORE_ID = 7L;
    private static final long NEAR_ID = 11L;
    private static final long LOOSE_ID = 12L;
    private static final String NEAR_CODE = "P-11";
    private static final String LOOSE_CODE = "P-12";

    @Mock
    private PurchaseRequestMapper purchaseRequestMapper;
    @Mock
    private PurchaseRequestItemMapper purchaseRequestItemMapper;
    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;
    @Mock
    private PurchaseOrderItemMapper purchaseOrderItemMapper;
    @Mock
    private ReplenishmentPolicyMapper policyMapper;
    @Mock
    private ProductMapper productMapper;
    @Mock
    private ApprovalRiskMapper riskMapper;
    @Mock
    private AiGateway aiGateway;

    private ApprovalRiskSupport support;

    /** 脱离 MyBatis-Plus 容器时 lambda 列缓存不会装填，渲染条件片段会抛「can not find lambda cache」 */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, PurchaseRequestItem.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, PurchaseOrderItem.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, ReplenishmentPolicy.class));
    }

    @BeforeEach
    void setUp() {
        support = new ApprovalRiskSupport(purchaseRequestMapper, purchaseRequestItemMapper, purchaseOrderMapper,
                purchaseOrderItemMapper, policyMapper, productMapper, riskMapper,
                new ReplenishmentPolicySupport(), aiGateway);
    }

    @Test
    void rulesOnlyCallKeepsAllSignalsAndNeverCallsTheModel() {
        givenRequest("URGENT");
        givenTwoLines();
        givenHistory(history(NEAR_ID, 3L, "30"), history(LOOSE_ID, 4L, "20"));
        givenStock(stock(NEAR_ID, "4", "2"), stock(LOOSE_ID, "100", "0"));
        givenNetSales("60", "28");
        givenDuplicates(duplicate(41L, "PR20261201001", NEAR_ID));

        ApprovalRiskDTO dto = support.requestRisk(REQUEST_ID, false);

        assertEquals("NONE", dto.getAiReason());
        assertNull(dto.getAiSummary());
        assertNull(dto.getAiTaskId());
        assertEquals(2, dto.getItemCount());
        assertEquals(new BigDecimal("35.00"), dto.getTotalQty());
        assertEquals(new BigDecimal("15.00"), dto.getHistoryAvgQty());
        // 基线样本数取各行最小值：最弱的一行决定这个均值能信到什么程度
        assertEquals(3, dto.getHistoryDocs());
        assertEquals(List.of("OVER_HISTORY", "DUPLICATE", "STOCK_COVERAGE", "URGENCY"),
                dto.getSignals().stream().map(ApprovalRiskSignalDTO::getCode).toList());
        assertTrue(dto.getSignals().stream().allMatch(ApprovalRiskSignalDTO::isHit));
        assertEquals(List.of("PR20261201001"), dto.getDuplicateDocs());
        // 11 号日均 60/28≈2.14 → 在途加库存 6 件只够 2 天，不足复核周期 7 天
        assertEquals(2, dto.getStockCoverageDays());
        assertEquals(NEAR_CODE, dto.getFocusItems().get(0).getProductCode());
        verify(riskMapper).selectStockAndInbound(any(), any(), isNull());
        verify(aiGateway, never()).call(any());
    }

    @Test
    void singleHistoricalDocDoesNotBecomeABaseline() {
        givenRequest("NORMAL");
        givenTwoLines();
        givenHistory(history(NEAR_ID, 1L, "30"));
        givenStock(stock(NEAR_ID, "4", "2"));
        givenNetSales("60");
        givenDuplicates();

        ApprovalRiskSignalDTO overHistory = signal(support.requestRisk(REQUEST_ID, false), "OVER_HISTORY");

        assertEquals("NA", overHistory.getState());
        assertFalse(overHistory.isHit());
        assertNull(overHistory.getBaseline());
        assertTrue(overHistory.getDetail().contains("不足"));
    }

    @Test
    void duplicateRowsForOtherProductsAreDropped() {
        givenRequest("NORMAL");
        givenTwoLines();
        givenHistory(history(NEAR_ID, 3L, "30"));
        givenStock(stock(NEAR_ID, "4", "2"));
        givenNetSales("60");
        givenDuplicates(duplicate(42L, "PR20261201002", 99L));

        ApprovalRiskDTO dto = support.requestRisk(REQUEST_ID, false);
        ApprovalRiskSignalDTO duplicate = signal(dto, "DUPLICATE");

        assertEquals(0, dto.getDuplicateCount());
        assertEquals("INFO", duplicate.getState());
        assertTrue(duplicate.getDetail().contains("没有同门店同商品"));
    }

    @Test
    void coverageReportsTheTightestLineInsteadOfAnAverage() {
        givenRequest("NORMAL");
        givenTwoLines();
        givenHistory();
        givenStock(stock(NEAR_ID, "6", "0"), stock(LOOSE_ID, "100", "0"));
        givenNetSales("120", "28");
        givenDuplicates();

        ApprovalRiskDTO dto = support.requestRisk(REQUEST_ID, false);

        // 一个品只剩 1 天、另一个够 100 天，整单报平均值就恰好把要断货的那行藏起来
        assertEquals(1, dto.getStockCoverageDays());
        assertEquals(7, dto.getCoverageFloorDays());
        assertEquals("HIT", signal(dto, "STOCK_COVERAGE").getState());
        assertEquals(NEAR_CODE, dto.getFocusItems().get(0).getProductCode());
    }

    /** 复核周期填 0 天时「不足 0 天」永不成立、「明显长于 0 天」恒成立，只列天数不给结论 */
    @Test
    void zeroReviewPeriodReportsDaysWithoutAJudgement() {
        givenRequest("NORMAL");
        givenTwoLines();
        givenHistory();
        givenStock(stock(NEAR_ID, "6", "0"), stock(LOOSE_ID, "100", "0"));
        givenNetSales("120", "28");
        givenPolicies(policy(3, NEAR_ID, 28, 0), policy(3, LOOSE_ID, 28, 0));
        givenDuplicates();

        ApprovalRiskSignalDTO coverage = signal(support.requestRisk(REQUEST_ID, false), "STOCK_COVERAGE");

        assertEquals("NA", coverage.getState());
        assertFalse(coverage.isHit());
        assertEquals(1, coverage.getQuantity().intValue());
        assertTrue(coverage.getDetail().contains("没设复核周期"));
    }

    @Test
    void dailyAverageUsesEachLineOwnLookbackWindow() {
        givenRequest("NORMAL");
        givenTwoLines();
        givenHistory();
        givenStock(stock(NEAR_ID, "6", "0"), stock(LOOSE_ID, "20", "0"));
        givenPolicies(policy(3, NEAR_ID, 60, 7), policy(3, LOOSE_ID, 28, 7));
        // 窗口由各行自己的策略决定：60 天窗口只回 11 号，28 天窗口只回 12 号
        when(riskMapper.selectNetSales(any(), any(), any())).thenAnswer(invocation -> {
            long days = windowDays(invocation.getArgument(2));
            return days == 60L ? List.of(net(NEAR_ID, "120")) : List.of(net(LOOSE_ID, "28"));
        });

        ApprovalRiskDTO dto = support.requestRisk(REQUEST_ID, false);

        ArgumentCaptor<LocalDateTime> starts = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(riskMapper, times(2)).selectNetSales(any(), any(), starts.capture());
        Set<Long> windows = starts.getAllValues().stream()
                .map(this::windowDays)
                .collect(Collectors.toSet());
        assertEquals(Set.of(60L, 28L), windows);

        // 各自窗口：11 号 120/60=2 → 6 件够 3 天；12 号 28/28=1 → 20 件够 20 天
        assertEquals(3, dto.getStockCoverageDays());
        assertEquals(20, focusOf(dto, LOOSE_ID).getCoverageDays());
    }

    @Test
    void outboundPayloadStaysInsideWhitelistAndCarriesNoRealDocNo() {
        givenRequest("URGENT");
        givenTwoLines();
        givenHistory(history(NEAR_ID, 3L, "30"));
        givenStock(stock(NEAR_ID, "4", "2"));
        givenNetSales("60");
        givenDuplicates();
        when(aiGateway.call(any())).thenReturn(summary("本次 2 项，其中 1 项高于历史单次均值。"));

        ApprovalRiskDTO dto = support.requestRisk(REQUEST_ID, true);

        ArgumentCaptor<AiCallRequest> captor = ArgumentCaptor.forClass(AiCallRequest.class);
        verify(aiGateway).call(captor.capture());
        AiCallRequest request = captor.getValue();
        Map<String, Object> payload = request.getPayload();
        assertEquals(AiTaskType.APPROVAL_RISK, request.getTask());
        assertEquals(AiEnd.ADMIN, request.getEnd());
        assertEquals("purchase_request", request.getBizType());
        assertEquals(AiTrigger.CLICK.code(), request.getTriggerType());
        assertEquals(STORE_ID, request.getStoreId());
        assertEquals("PR" + REQUEST_ID, payload.get("orderKey"));
        assertFalse(String.valueOf(payload).contains("PR20261207001"));
        assertTrue(AiTaskType.APPROVAL_RISK.getPayloadFields().containsAll(payload.keySet()),
                "越界键: " + diff(payload.keySet(), AiTaskType.APPROVAL_RISK.getPayloadFields()));
        assertTrue(AiTaskType.APPROVAL_RISK.getRequiredFields().stream().allMatch(payload::containsKey));
        // 摘要交付后风险信号一行都不能少，摘要只是附加的一句
        assertEquals(4, dto.getSignals().size());
        assertEquals("READY", dto.getAiReason());
    }

    @Test
    void modelFailureStillDeliversRuleSignals() {
        givenRequest("URGENT");
        givenTwoLines();
        givenHistory(history(NEAR_ID, 3L, "30"));
        givenStock(stock(NEAR_ID, "4", "2"));
        givenNetSales("60");
        givenDuplicates();
        when(aiGateway.call(any())).thenReturn(AiCallResult.fail(AiErrorCode.AI_DISABLED, "AI 未开启", 77L));

        ApprovalRiskDTO dto = support.requestRisk(REQUEST_ID, true);

        assertEquals("AI_DISABLED", dto.getAiReason());
        assertEquals(77L, dto.getAiTaskId());
        assertNull(dto.getAiSummary());
        // 模型调用失败只影响那一句摘要：四条信号与可比数值照常交付
        assertEquals(List.of("OVER_HISTORY", "DUPLICATE", "STOCK_COVERAGE", "URGENCY"),
                dto.getSignals().stream().map(ApprovalRiskSignalDTO::getCode).toList());
        assertTrue(signal(dto, "OVER_HISTORY").isHit());
        assertEquals(2, dto.getStockCoverageDays());
        assertNull(dto.getModel());
    }

    @Test
    void purchaseOrderHasNoUrgencyAndExcludesItsOwnPendingReceipts() {
        PurchaseOrder order = new PurchaseOrder();
        order.setId(ORDER_ID);
        order.setOrderNo("PO20261207001");
        when(purchaseOrderMapper.selectById(ORDER_ID)).thenReturn(order);
        when(purchaseOrderItemMapper.selectList(any())).thenReturn(List.of(
                orderItem(NEAR_ID, "10"), orderItem(LOOSE_ID, "4")));
        when(riskMapper.selectOrderHistory(any(), any(), any(), eq(ORDER_ID))).thenReturn(List.of(
                history(NEAR_ID, 3L, "30")));
        when(riskMapper.selectStockAndInbound(any(), any(), eq(ORDER_ID))).thenReturn(List.of(
                stock(NEAR_ID, "6", "0")));
        when(riskMapper.selectNetSales(any(), any(), any())).thenReturn(List.of(net(NEAR_ID, "30")));
        when(riskMapper.selectOpenOrderItems(any(), any(), eq(ORDER_ID))).thenReturn(List.of(
                duplicate(61L, "PO20261206001", NEAR_ID)));

        ApprovalRiskDTO dto = support.orderRisk(ORDER_ID, false);

        assertEquals("purchase_order", dto.getDocType());
        assertEquals(List.of("OVER_HISTORY", "DUPLICATE", "STOCK_COVERAGE"),
                dto.getSignals().stream().map(ApprovalRiskSignalDTO::getCode).toList());
        assertNull(dto.getUrgentLabel());
        assertEquals(1, dto.getDuplicateCount());
        // 采购单口径是「还没走完流程」，套上「近 7 天」会把三十天前下单、至今没收货的那张藏起来
        assertEquals("同门店同商品另有 1 张采购单还没走完（PO20261206001），先核对是不是同一件事",
                signal(dto, "DUPLICATE").getDetail());
        verify(riskMapper, never()).selectDuplicateRequests(any(), any(), any(), any());
    }

    @Test
    void requestWithoutComparableLinesSkipsTheWholeAssessment() {
        givenRequest("NORMAL");
        when(purchaseRequestItemMapper.selectList(any())).thenReturn(List.of());

        ApprovalRiskDTO dto = support.requestRisk(REQUEST_ID, true);

        assertEquals(0, dto.getItemCount());
        assertEquals("NONE", dto.getAiReason());
        assertTrue(dto.getSignals().isEmpty());
        verify(riskMapper, never()).selectRequestHistory(any(), any(), any(), any());
        verify(aiGateway, never()).call(any());
    }

    private void givenRequest(String urgentLevel) {
        PurchaseRequest request = new PurchaseRequest();
        request.setId(REQUEST_ID);
        request.setRequestNo("PR20261207001");
        request.setStoreId(STORE_ID);
        request.setUrgentLevel(urgentLevel);
        when(purchaseRequestMapper.selectById(REQUEST_ID)).thenReturn(request);
    }

    private void givenTwoLines() {
        when(purchaseRequestItemMapper.selectList(any())).thenReturn(List.of(
                requestItem(NEAR_ID, NEAR_CODE, "土豆", "30"),
                requestItem(LOOSE_ID, LOOSE_CODE, "白菜", "5")));
    }

    private void givenPolicies(ReplenishmentPolicy... policies) {
        when(policyMapper.selectList(any())).thenReturn(List.of(policies));
        when(productMapper.selectBatchIds(any())).thenReturn(List.of(product(NEAR_ID), product(LOOSE_ID)));
    }

    private void givenHistory(ApprovalQtyRowDTO... rows) {
        when(riskMapper.selectRequestHistory(any(), any(), any(), eq(REQUEST_ID))).thenReturn(List.of(rows));
    }

    private void givenStock(ApprovalStockRowDTO... rows) {
        when(riskMapper.selectStockAndInbound(any(), any(), isNull())).thenReturn(List.of(rows));
    }

    /** 单次查询覆盖全部行，所以按 productId 顺序回填，与生产 SQL 的 group by 结果同形 */
    private void givenNetSales(String... qtys) {
        List<ApprovalQtyRowDTO> rows = new ArrayList<>();
        for (String qty : qtys) {
            rows.add(net(rows.isEmpty() ? NEAR_ID : LOOSE_ID, qty));
        }
        when(riskMapper.selectNetSales(any(), any(), any())).thenReturn(rows);
    }

    private void givenDuplicates(ApprovalDocRowDTO... rows) {
        when(riskMapper.selectDuplicateRequests(any(), any(), any(), eq(REQUEST_ID))).thenReturn(List.of(rows));
    }

    private long windowDays(LocalDateTime start) {
        return ChronoUnit.DAYS.between(start.toLocalDate(), LocalDate.now()) + 1;
    }

    private AiCallResult summary(String text) {
        return AiCallResult.builder().success(true).aiTaskId(66L).text(text).model("本地模型").build();
    }

    private static ApprovalQtyRowDTO history(Long productId, Long docs, String qty) {
        ApprovalQtyRowDTO row = new ApprovalQtyRowDTO();
        row.setStoreId(STORE_ID);
        row.setProductId(productId);
        row.setDocCount(docs);
        row.setQty(new BigDecimal(qty));
        return row;
    }

    private static ApprovalQtyRowDTO net(Long productId, String qty) {
        ApprovalQtyRowDTO row = new ApprovalQtyRowDTO();
        row.setStoreId(STORE_ID);
        row.setProductId(productId);
        row.setQty(new BigDecimal(qty));
        return row;
    }

    private static ApprovalStockRowDTO stock(Long productId, String available, String inbound) {
        ApprovalStockRowDTO row = new ApprovalStockRowDTO();
        row.setStoreId(STORE_ID);
        row.setProductId(productId);
        row.setAvailableQty(new BigDecimal(available));
        row.setInboundQty(new BigDecimal(inbound));
        return row;
    }

    private static ApprovalDocRowDTO duplicate(Long docId, String docNo, Long productId) {
        ApprovalDocRowDTO row = new ApprovalDocRowDTO();
        row.setStoreId(STORE_ID);
        row.setProductId(productId);
        row.setDocId(docId);
        row.setDocNo(docNo);
        row.setQuantity(BigDecimal.TEN);
        return row;
    }

    private static PurchaseRequestItem requestItem(Long productId, String code, String name, String qty) {
        PurchaseRequestItem item = new PurchaseRequestItem();
        item.setRequestId(REQUEST_ID);
        item.setProductId(productId);
        item.setProductCode(code);
        item.setProductName(name);
        item.setQuantity(new BigDecimal(qty));
        return item;
    }

    private static PurchaseOrderItem orderItem(Long productId, String qty) {
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setOrderId(ORDER_ID);
        item.setStoreId(STORE_ID);
        item.setProductId(productId);
        item.setProductCode("P-" + productId);
        item.setProductName("商品" + productId);
        item.setQuantity(new BigDecimal(qty));
        return item;
    }

    private static Product product(Long productId) {
        Product product = new Product();
        product.setId(productId);
        product.setCategoryId(5L);
        return product;
    }

    private static ReplenishmentPolicy policy(int scopeType, Long scopeId, int lookback, int review) {
        ReplenishmentPolicy policy = new ReplenishmentPolicy();
        policy.setScopeType(scopeType);
        policy.setScopeId(scopeId);
        policy.setLookbackDays(lookback);
        policy.setReviewDays(review);
        policy.setIgnoreCooldownDays(7);
        policy.setEnabled(1);
        return policy;
    }

    private static ApprovalRiskSignalDTO signal(ApprovalRiskDTO dto, String code) {
        return dto.getSignals().stream().filter(row -> code.equals(row.getCode())).findFirst().orElseThrow();
    }

    private static ApprovalRiskItemDTO focusOf(ApprovalRiskDTO dto, Long productId) {
        return dto.getFocusItems().stream()
                .filter(row -> ("P-" + productId).equals(row.getProductCode()))
                .findFirst().orElseThrow();
    }

    private static Set<String> diff(Collection<String> left, Set<String> right) {
        return left.stream().filter(key -> !right.contains(key)).collect(Collectors.toSet());
    }
}
