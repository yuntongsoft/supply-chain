package com.supplychain.module.purchase.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiCallResult;
import com.supplychain.common.ai.AiDraftPipeline;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiTaskDispatcher;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.ai.AiTrigger;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.purchase.dto.ReplenishmentDailyRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentFirstSaleRowDTO;
import com.supplychain.module.purchase.dto.ReplenishmentGenerateResultDTO;
import com.supplychain.module.purchase.dto.ReplenishmentQtyRowDTO;
import com.supplychain.module.purchase.entity.ReplenishmentPolicy;
import com.supplychain.module.purchase.entity.ReplenishmentSuggestion;
import com.supplychain.module.purchase.mapper.ReplenishmentDataMapper;
import com.supplychain.module.purchase.mapper.ReplenishmentPolicyMapper;
import com.supplychain.module.purchase.mapper.ReplenishmentSuggestionMapper;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport;
import com.supplychain.module.purchase.support.ReplenishmentPolicySupport;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 生成任务的行为约束：关闸只停依据不停规则行；同日覆盖不重复插行、不动已采纳/已忽略的行；
 * 冷却期跳过；一家门店一行批日志；队列满时日志留待重跑而不是假装投递成功。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class ReplenishmentServiceImplTest {

    private static final long STORE_ID = 1L;

    private static final long PRODUCT_ID = 100L;

    private static final long LOG_ID = 77L;

    private static final String STORE_CODE = "S001";

    private static final String PRODUCT_CODE = "P100";

    @Mock
    private ReplenishmentDataMapper dataMapper;
    @Mock
    private ReplenishmentPolicyMapper policyMapper;
    @Mock
    private ReplenishmentSuggestionMapper suggestionMapper;
    @Mock
    private StoreMapper storeMapper;
    @Mock
    private ProductMapper productMapper;
    @Mock
    private ProductSupplierBindingMapper bindingMapper;
    @Mock
    private AiDraftPipeline draftPipeline;
    @Mock
    private AiTaskDispatcher dispatcher;
    @Mock
    private AiGateway gateway;
    @Mock
    private DistributedLock distributedLock;
    @Mock
    private TransactionTemplate transactionTemplate;

    private final ReplenishmentDemandSupport demandSupport = new ReplenishmentDemandSupport();

    private final ReplenishmentPolicySupport policySupport = new ReplenishmentPolicySupport();

    private ReplenishmentServiceImpl service;

    /** 脱离 Spring 容器时 lambda 列缓存不会装填，条件构造器解析列名会直接抛异常 */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        for (Class<?> entity : List.of(Store.class, ReplenishmentSuggestion.class,
                ReplenishmentPolicy.class, ProductSupplierBinding.class)) {
            LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, entity));
        }
    }

    @BeforeEach
    void setUp() {
        service = new ReplenishmentServiceImpl(dataMapper, policyMapper, suggestionMapper, storeMapper,
                productMapper, bindingMapper, demandSupport, policySupport, draftPipeline, dispatcher,
                gateway, distributedLock, transactionTemplate);
        lenient().doAnswer(invocation -> {
            Consumer<TransactionStatus> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
        lenient().doAnswer(invocation -> {
            invocation.getArgument(0, ReplenishmentSuggestion.class).setId(200L);
            return 1;
        }).when(suggestionMapper).insert(any(ReplenishmentSuggestion.class));
        lenient().when(suggestionMapper.update(isNull(), any())).thenReturn(1);
    }

    @Test
    void closedGateStillProducesRuleRowsWithoutAiLogOrCall() {
        givenBaseData(false);
        givenSuggestions(List.of(), List.of());

        ReplenishmentGenerateResultDTO result = generate();

        ArgumentCaptor<ReplenishmentSuggestion> inserted = ArgumentCaptor.forClass(ReplenishmentSuggestion.class);
        verify(suggestionMapper).insert(inserted.capture());
        assertEquals(ReplenishmentSuggestion.STATUS_PENDING, inserted.getValue().getStatus().intValue());
        assertTrue(inserted.getValue().getSuggestedQty().signum() > 0);
        assertEquals(LocalDate.now(), inserted.getValue().getAsOfDate());

        verify(draftPipeline, never()).createOutbox(any(), any(), any(), any(), any(), any());
        verify(dispatcher, never()).submit(any());
        verifyNoInteractions(gateway);

        assertEquals(1, result.getSuggestionCount());
        assertEquals(1, result.getPendingCount());
        assertEquals(0, result.getAiTaskCount());
        assertTrue(result.isAiDisabled());
    }

    @Test
    void openGateCreatesOneBatchLogPerStoreAndDispatchesWithThatLogId() {
        givenBaseData(true);
        givenSuggestions(List.of(), List.of());
        when(draftPipeline.createOutbox(any(), any(), any(), any(), any(), any())).thenReturn(LOG_ID);
        when(dispatcher.submit(any())).thenReturn(true);
        when(gateway.call(any())).thenReturn(AiCallResult.fail(AiErrorCode.NO_MODEL, "无模型", LOG_ID));

        ReplenishmentGenerateResultDTO result = generate();

        verify(draftPipeline).createOutbox(AiTaskType.REPLENISHMENT, AiEnd.ADMIN,
                AiBizType.STORE_REPLENISHMENT, STORE_ID, STORE_ID, AiTrigger.CLICK.code());

        assertTrue(sqlSetContains("ai_task_id="));
        assertEquals(1, result.getAiTaskCount());
        assertFalse(result.isAiDisabled());

        ArgumentCaptor<Runnable> queued = ArgumentCaptor.forClass(Runnable.class);
        verify(dispatcher).submit(queued.capture());
        queued.getValue().run();

        ArgumentCaptor<AiCallRequest> request = ArgumentCaptor.forClass(AiCallRequest.class);
        verify(gateway).call(request.capture());
        assertEquals(LOG_ID, request.getValue().getPendingLogId().longValue());
        assertEquals(AiTaskType.REPLENISHMENT, request.getValue().getTask());
        assertEquals(AiBizType.STORE_REPLENISHMENT, request.getValue().getBizType());
        assertEquals(STORE_ID, request.getValue().getBizId().longValue());
        assertEquals(AiTrigger.CLICK.code(), request.getValue().getTriggerType().intValue());
        assertEquals(STORE_CODE, request.getValue().getPayload().get("storeCode"));
        List<?> rows = (List<?>) request.getValue().getPayload().get("rows");
        assertEquals(1, rows.size());
        Map<?, ?> row = (Map<?, ?>) rows.get(0);
        assertEquals(PRODUCT_CODE, row.get("productCode"));
        assertTrue(row.containsKey("suggestedQty"));
        assertTrue(request.getValue().getOutputFields().contains("items"));
    }

    @Test
    void enrichmentWritesReasonBackOnlyToRowsOfThisBatch() {
        givenBaseData(true);
        givenSuggestions(List.of(), List.of());
        when(draftPipeline.createOutbox(any(), any(), any(), any(), any(), any())).thenReturn(LOG_ID);
        when(dispatcher.submit(any())).thenReturn(true);
        when(gateway.call(any())).thenReturn(AiCallResult.builder()
                .success(true)
                .aiTaskId(LOG_ID)
                .values(Map.of("items", List.of(Map.of(
                        "storeCode", STORE_CODE,
                        "productCode", PRODUCT_CODE,
                        "reason", "近 28 天日均销量与到货周期显示现有可用量不足"))))
                .build());

        generateAndRunEnrichment();

        assertTrue(sqlSetContains("reason="));
    }

    @Test
    void reasonMentioningCostIsDroppedButRuleQuantityStays() {
        givenBaseData(true);
        givenSuggestions(List.of(), List.of());
        when(draftPipeline.createOutbox(any(), any(), any(), any(), any(), any())).thenReturn(LOG_ID);
        when(dispatcher.submit(any())).thenReturn(true);
        when(gateway.call(any())).thenReturn(AiCallResult.builder()
                .success(true)
                .aiTaskId(LOG_ID)
                .values(Map.of("items", List.of(Map.of(
                        "storeCode", STORE_CODE,
                        "productCode", PRODUCT_CODE,
                        "reason", "预计下月成本上涨，建议提前补货"))))
                .build());

        generateAndRunEnrichment();

        assertFalse(sqlSetContains("reason="));
    }

    @Test
    void ignoredPairInsideCooldownIsNotRegenerated() {
        givenBaseData(false);
        ReplenishmentSuggestion ignored = new ReplenishmentSuggestion();
        ignored.setStoreId(STORE_ID);
        ignored.setProductId(PRODUCT_ID);
        ignored.setIgnoredUntil(LocalDate.now().plusDays(3));
        givenSuggestions(List.of(ignored), List.of());

        ReplenishmentGenerateResultDTO result = generate();

        verify(suggestionMapper, never()).insert(any(ReplenishmentSuggestion.class));
        verifyNoInteractions(gateway);
        assertEquals(1, result.getCoolingSkipped());
        assertEquals(0, result.getSuggestionCount());
    }

    @Test
    void adoptedRowOfTodayIsLeftUntouched() {
        givenBaseData(false);
        ReplenishmentSuggestion adopted = new ReplenishmentSuggestion();
        adopted.setId(55L);
        adopted.setStoreId(STORE_ID);
        adopted.setProductId(PRODUCT_ID);
        adopted.setAsOfDate(LocalDate.now());
        adopted.setStatus(ReplenishmentSuggestion.STATUS_ADOPTED);
        givenSuggestions(List.of(), List.of(adopted));

        ReplenishmentGenerateResultDTO result = generate();

        verify(suggestionMapper, never()).insert(any(ReplenishmentSuggestion.class));
        verify(suggestionMapper, never()).update(isNull(), any());
        assertEquals(1, result.getSettledRows());
        assertEquals(0, result.getSuggestionCount());
    }

    @Test
    void pendingRowOfTodayIsOverwrittenInsteadOfInsertedAgain() {
        givenBaseData(false);
        ReplenishmentSuggestion pending = new ReplenishmentSuggestion();
        pending.setId(55L);
        pending.setStoreId(STORE_ID);
        pending.setProductId(PRODUCT_ID);
        pending.setAsOfDate(LocalDate.now());
        pending.setStatus(ReplenishmentSuggestion.STATUS_PENDING);
        givenSuggestions(List.of(), List.of(pending));

        ReplenishmentGenerateResultDTO result = generate();

        verify(suggestionMapper, never()).insert(any(ReplenishmentSuggestion.class));
        assertTrue(sqlSetContains("reason="));
        assertTrue(sqlSetContains("ai_task_id="));
        assertEquals(1, result.getSuggestionCount());
    }

    @Test
    void fullQueueMarksTheBatchLogAsSkipped() {
        givenBaseData(true);
        givenSuggestions(List.of(), List.of());
        when(draftPipeline.createOutbox(any(), any(), any(), any(), any(), any())).thenReturn(LOG_ID);
        when(dispatcher.submit(any())).thenReturn(false);

        generate();

        verify(draftPipeline).skipOutbox(LOG_ID, AiErrorCode.QUEUE_BUSY, "AI 队列已满，本次未生成依据，可稍后重新生成");
        verifyNoInteractions(gateway);
    }

    @Test
    void busyLockSkipsTheScheduledRun() {
        when(distributedLock.tryExecuteWithLock(anyString(), any(Runnable.class))).thenReturn(false);

        service.generateDaily();

        verifyNoInteractions(storeMapper, dataMapper, draftPipeline, gateway, dispatcher);
    }

    private ReplenishmentGenerateResultDTO generate() {
        when(distributedLock.executeWithLock(anyString(), anyString(),
                org.mockito.ArgumentMatchers.<Supplier<ReplenishmentGenerateResultDTO>>any()))
                .thenAnswer(invocation -> invocation.getArgument(2, Supplier.class).get());
        return service.generate();
    }

    private void generateAndRunEnrichment() {
        generate();
        ArgumentCaptor<Runnable> queued = ArgumentCaptor.forClass(Runnable.class);
        verify(dispatcher).submit(queued.capture());
        queued.getValue().run();
    }

    private void givenSuggestions(List<ReplenishmentSuggestion> cooling, List<ReplenishmentSuggestion> today) {
        when(suggestionMapper.selectList(any())).thenReturn(cooling, today);
    }

    private void givenBaseData(boolean gateOpen) {
        when(draftPipeline.enabled(AiTaskType.REPLENISHMENT)).thenReturn(gateOpen);
        when(storeMapper.selectList(any())).thenReturn(List.of(store()));
        when(policyMapper.selectList(any())).thenReturn(List.of());
        when(dataMapper.selectDailyNetQty(any(), any())).thenReturn(List.of(dailyRow()));
        when(dataMapper.selectAvailableQty()).thenReturn(List.of(qtyRow()));
        when(dataMapper.selectOpenOrderReceipts()).thenReturn(List.of());
        when(dataMapper.selectReceivedRows(any())).thenReturn(List.of());
        when(dataMapper.selectFirstSaleDates()).thenReturn(List.of(firstSaleRow()));
        when(dataMapper.selectLeadTimeSamples()).thenReturn(List.of());
        when(productMapper.selectBatchIds(any())).thenReturn(List.of(product()));
        when(bindingMapper.selectList(any())).thenReturn(List.of(binding()));
    }

    @SuppressWarnings("unchecked")
    private boolean sqlSetContains(String fragment) {
        ArgumentCaptor<LambdaUpdateWrapper<ReplenishmentSuggestion>> captor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(suggestionMapper, atLeast(0)).update(isNull(), captor.capture());
        return captor.getAllValues().stream()
                .map(LambdaUpdateWrapper::getSqlSet)
                .anyMatch(sql -> sql != null && sql.contains(fragment));
    }

    private static Store store() {
        Store store = new Store();
        store.setId(STORE_ID);
        store.setStoreCode(STORE_CODE);
        store.setStatus("0");
        return store;
    }

    private static Product product() {
        Product product = new Product();
        product.setId(PRODUCT_ID);
        product.setProductCode(PRODUCT_CODE);
        product.setProductName("测试商品");
        product.setSpecification("500ml");
        product.setUnit("瓶");
        product.setStatus("0");
        return product;
    }

    private static ProductSupplierBinding binding() {
        ProductSupplierBinding binding = new ProductSupplierBinding();
        binding.setProductId(PRODUCT_ID);
        binding.setSupplierType("0");
        binding.setSupplyCycle(3);
        binding.setStatus("0");
        return binding;
    }

    private static ReplenishmentDailyRowDTO dailyRow() {
        ReplenishmentDailyRowDTO row = new ReplenishmentDailyRowDTO();
        row.setStoreId(STORE_ID);
        row.setProductId(PRODUCT_ID);
        row.setDay(LocalDate.now().minusDays(1));
        row.setQty(new BigDecimal("30"));
        return row;
    }

    private static ReplenishmentFirstSaleRowDTO firstSaleRow() {
        ReplenishmentFirstSaleRowDTO row = new ReplenishmentFirstSaleRowDTO();
        row.setStoreId(STORE_ID);
        row.setProductId(PRODUCT_ID);
        row.setFirstDate(LocalDate.now().minusDays(60));
        return row;
    }

    private static ReplenishmentQtyRowDTO qtyRow() {
        ReplenishmentQtyRowDTO row = new ReplenishmentQtyRowDTO();
        row.setStoreId(STORE_ID);
        row.setProductId(PRODUCT_ID);
        row.setQty(BigDecimal.ZERO);
        return row;
    }
}
