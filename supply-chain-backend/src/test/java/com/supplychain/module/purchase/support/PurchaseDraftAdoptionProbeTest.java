package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.ai.AdoptionEvidence;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.system.entity.AiTaskLog;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 采购单草稿的采纳效果：草稿建议的是「中标报价行拆到各门店的数量」，既成事实是采购员存下的采购明细。
 * 重点在只有一层可比时不要硬找第二层——云端没放开商业敏感时门店分配整列就被剔掉了，
 * 这时只核对行合计，判成「改过」等于把模型能力位写进采纳率。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class PurchaseDraftAdoptionProbeTest {

    private static final Long ORDER_ID = 60L;

    @Mock
    private PurchaseOrderItemMapper purchaseOrderItemMapper;
    @Mock
    private StoreMapper storeMapper;

    private PurchaseDraftAdoptionProbe probe;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, PurchaseOrderItem.class));
    }

    @BeforeEach
    void setUp() {
        probe = new PurchaseDraftAdoptionProbe(purchaseOrderItemMapper, storeMapper, new ObjectMapper());
    }

    @Test
    void taskIsPurchaseOrderDraft() {
        assertEquals(AiTaskType.PURCHASE_ORDER_DRAFT, probe.task());
    }

    /** 拆到各门店的数量原样保存，才算按建议执行 */
    @Test
    void allocationKeptAsDraftedCountsAsAdvised() {
        order(item(1L, 77L, 11L, "120"));
        stores(store(11L, "S001"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(
                draftLine("77", "120", allocation("S001", "120"))));

        assertEquals(1, evidence.matched());
        assertEquals(0, evidence.differed());
        assertEquals(0, evidence.noFact());
        assertNull(evidence.detail());
    }

    /** 同一家门店拆成多行时按合计比对，采购员拆行不等于改了量 */
    @Test
    void severalOrderLinesOfOneStoreAreSummed() {
        order(item(1L, 77L, 11L, "70"), item(2L, 77L, 11L, "50"));
        stores(store(11L, "S001"));

        assertEquals(1, probe.loadDraftVsActual(row(
                draftLine("77", "120", allocation("S001", "120")))).matched());
    }

    /** 门店那层被改过就是「与建议不同」，哪怕行合计没变 */
    @Test
    void movedQuantityBetweenStoresCountsAsDiffered() {
        order(item(1L, 77L, 11L, "100"), item(2L, 77L, 12L, "20"));
        stores(store(11L, "S001"), store(12L, "S002"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(
                draftLine("77", "120", allocation("S001", "120"), allocation("S002", "0"))));

        assertEquals(1, evidence.differed());
        assertEquals(0, evidence.matched());
        assertEquals("其中 1 行的数量或门店分配与建议不同", evidence.detail());
    }

    /** 云端只到 S1 时草稿没有门店分配整列，只剩行合计也要能判 */
    @Test
    void rowTotalAloneIsJudgedWhenAllocationWasSanitizedOut() {
        order(item(1L, 77L, 11L, "80"), item(2L, 77L, 12L, "40"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(
                rawRow("{\"items\":[{\"quoteItemKey\":\"77\",\"suggestedQuantity\":120}]}"));

        assertEquals(1, evidence.matched());
    }

    /** 合计对不上才记差异：只看总数这一层时不能再要求门店分配 */
    @Test
    void rowTotalDisagreementCountsAsDiffered() {
        order(item(1L, 77L, 11L, "100"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(
                rawRow("{\"items\":[{\"quoteItemKey\":\"77\",\"suggestedQuantity\":\"120\"}]}"));

        assertEquals(1, evidence.differed());
    }

    /** 门店被逻辑删除时代号读不回，退回行合计而不是判成改过 */
    @Test
    void unknownStoreFallsBackToRowTotal() {
        order(item(1L, 77L, 11L, "120"));
        stores();

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(
                draftLine("77", "120", allocation("S001", "99"))));

        assertEquals(1, evidence.matched());
    }

    /** 建单后这行被删掉就没有比对落点，按无可比对计，不拉低也不抬高采纳率 */
    @Test
    void deletedOrderLineHasNoFact() {
        order(item(1L, 88L, 11L, "120"));
        stores(store(11L, "S001"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(
                draftLine("77", "120", allocation("S001", "120"))));

        assertEquals(1, evidence.noFact());
        assertEquals(0, evidence.matched() + evidence.differed());
    }

    /** 一行日志就是一张单的草稿：改过一行就整单算「与建议不同」，改了几行落在那句说明里 */
    @Test
    void oneChangedLineMakesTheWholeDraftDiffered() {
        order(item(1L, 77L, 11L, "120"), item(2L, 78L, 11L, "30"));
        stores(store(11L, "S001"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(
                draftLine("77", "120", allocation("S001", "120")),
                draftLine("78", "50", allocation("S001", "50"))));

        assertEquals(0, evidence.matched());
        assertEquals(1, evidence.differed());
        assertEquals("其中 1 行的数量或门店分配与建议不同", evidence.detail());
    }

    /** 改过的行与建单后被删的行分开说：后者不是「人改了建议」，混进同一个数就冤枉了模型 */
    @Test
    void deletedLineIsNamedSeparatelyFromChangedLine() {
        order(item(1L, 77L, 11L, "100"), item(2L, 78L, 11L, "40"));
        stores(store(11L, "S001"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(
                draftLine("77", "120", allocation("S001", "120")),
                draftLine("79", "40", allocation("S001", "40"))));

        assertEquals(1, evidence.differed());
        assertEquals(0, evidence.matched());
        assertEquals("其中 1 行的数量或门店分配与建议不同，另有 1 行建议没能落到这张单上", evidence.detail());
    }

    /** 直采单没有中标报价行，行代号退回采购明细行 ID */
    @Test
    void directPurchaseLineKeyIsTheOrderLineItself() {
        order(item(9L, null, 11L, "120"));
        stores(store(11L, "S001"));

        assertEquals(1, probe.loadDraftVsActual(row(
                draftLine("POI9", "120", allocation("S001", "120")))).matched());
    }

    /** 采购单还没有明细（草稿没被用去建单）时不占分母 */
    @Test
    void orderWithoutLinesHasNoFact() {
        when(purchaseOrderItemMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        assertEquals(1, probe.loadDraftVsActual(row(
                draftLine("77", "120", allocation("S001", "120")))).noFact());
        verifyNoInteractions(storeMapper);
    }

    /** 账本行没落到采购单，或草稿读不出行代号时，不占分母也不查库 */
    @Test
    void unreadableDraftOrMissingOrderStaysOutOfTheDenominator() {
        AiTaskLog broken = rawRow("不是 JSON");
        AiTaskLog noRows = rawRow("{\"items\":[]}");
        AiTaskLog orphan = row(draftLine("77", "120", allocation("S001", "120")));
        orphan.setBizId(null);

        assertEquals(1, probe.loadDraftVsActual(null).noFact());
        assertEquals(1, probe.loadDraftVsActual(rawRow(null)).noFact());
        assertEquals(1, probe.loadDraftVsActual(broken).noFact());
        assertEquals(1, probe.loadDraftVsActual(noRows).noFact());
        assertEquals(1, probe.loadDraftVsActual(orphan).noFact());
        verifyNoInteractions(purchaseOrderItemMapper, storeMapper);
    }

    private void order(PurchaseOrderItem... items) {
        when(purchaseOrderItemMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(items));
    }

    private void stores(Store... stores) {
        when(storeMapper.selectBatchIds(any())).thenReturn(List.of(stores));
    }

    private PurchaseOrderItem item(Long id, Long quoteItemId, Long storeId, String quantity) {
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setId(id);
        item.setQuoteItemId(quoteItemId);
        item.setStoreId(storeId);
        item.setQuantity(new BigDecimal(quantity));
        return item;
    }

    private Store store(Long id, String code) {
        Store store = new Store();
        store.setId(id);
        store.setStoreCode(code);
        return store;
    }

    private String allocation(String storeCode, String quantity) {
        return "{\"storeCode\":\"" + storeCode + "\",\"quantity\":" + quantity + "}";
    }

    private String draftLine(String quoteItemKey, String suggestedQuantity, String... allocations) {
        return "{\"quoteItemKey\":\"" + quoteItemKey + "\",\"suggestedQuantity\":" + suggestedQuantity
                + ",\"storeAllocation\":[" + String.join(",", allocations) + "]}";
    }

    private AiTaskLog row(String... draftLines) {
        return rawRow(draftLines.length == 0 ? null : "{\"items\":[" + String.join(",", draftLines) + "]}");
    }

    private AiTaskLog rawRow(String draftValues) {
        AiTaskLog row = new AiTaskLog();
        row.setId(41L);
        row.setTaskType(AiTaskType.PURCHASE_ORDER_DRAFT.getCode());
        row.setBizId(ORDER_ID);
        row.setDraftValues(draftValues);
        return row;
    }
}
