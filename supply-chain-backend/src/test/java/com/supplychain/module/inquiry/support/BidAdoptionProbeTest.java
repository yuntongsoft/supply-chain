package com.supplychain.module.inquiry.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.ai.AdoptionEvidence;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.dto.QuoteItemDTO;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.system.entity.AiTaskLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 评标建议的采纳效果：草稿只有「第几家」，位次对不上中标行就是改过。
 * 这里的重点不是算得对不对，而是位次还原必须沿用生成时那一套顺序——探针自己排一遍，
 * 供应商后来补了一次报价就会把历史上的结论判成被人改过。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class BidAdoptionProbeTest {

    private static final Long INQUIRY_ID = 12L;

    @Mock
    private AiBidEvaluationSupport bidEvaluationSupport;
    @Mock
    private QuoteMapper quoteMapper;

    private BidAdoptionProbe probe;

    @BeforeEach
    void setUp() {
        probe = new BidAdoptionProbe(bidEvaluationSupport, quoteMapper, new ObjectMapper());
    }

    @Test
    void taskIsBidEvaluation() {
        assertEquals(AiTaskType.BID_EVALUATION, probe.task());
    }

    /** 推荐的那家最后确实中了，才算「已按建议执行」 */
    @Test
    void recommendedSupplierThatWonCountsAsAdvised() {
        candidates("11", 101L, 102L);
        won(101L, 11L);

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11=1")));

        assertEquals(1, evidence.matched());
        assertEquals(0, evidence.differed());
        assertEquals(0, evidence.noFact());
        assertNull(evidence.detail());
    }

    /** 推荐第 2 家却中了第 1 家：位次差一位就是改过，不能因为「都在名单里」算采纳 */
    @Test
    void anotherCandidateWinningCountsAsDiffered() {
        candidates("11", 101L, 102L);
        won(101L, 11L);

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11=2")));

        assertEquals(0, evidence.matched());
        assertEquals(1, evidence.differed());
        assertEquals("其中 1 个品类最终中标的不是当时推荐的那家", evidence.detail());
    }

    /** 位次按 candidateSuppliers 的返回顺序解释，探针不自己按报价时间重排 */
    @Test
    void indexIsResolvedByTheOrderTheDraftWasBuiltWith() {
        when(bidEvaluationSupport.candidateSuppliers(INQUIRY_ID))
                .thenReturn(Map.of("11", List.of(207L, 101L, 102L)));
        won(101L, 11L);

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11=3")));

        assertEquals(1, evidence.differed());
        // 第 3 家是 102，中标的 101 只排在第 2 位；顺序一换结论就反了
        verify(bidEvaluationSupport).candidateSuppliers(INQUIRY_ID);
    }

    /** 一张明细拆开中标给几家时，推荐的那家在里头就算按建议执行 */
    @Test
    void severalWinnersOnOneItemStillCountAsAdvised() {
        candidates("11", 101L, 102L);
        won(101L, 11L);
        won(102L, 11L);

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11=2")));

        assertEquals(1, evidence.matched());
        assertEquals(0, evidence.differed());
    }

    /** 一行日志就是一整份评标建议：改过一个品类就整份算「与建议不同」，差几个品类落在那句说明里 */
    @Test
    void oneChangedItemMakesTheWholeDraftDiffered() {
        when(bidEvaluationSupport.candidateSuppliers(INQUIRY_ID)).thenReturn(Map.of(
                "11", List.of(101L, 102L),
                "12", List.of(101L, 102L)));
        when(quoteMapper.selectByInquiryId(INQUIRY_ID)).thenReturn(List.of(
                quote(101L, item(11L, StatusEnum.QuoteStatus.WON.getValue())),
                quote(102L, item(12L, StatusEnum.QuoteStatus.WON.getValue()))));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11=1", "12=1")));

        assertEquals(0, evidence.matched());
        assertEquals(1, evidence.differed());
        assertEquals("其中 1 个品类最终中标的不是当时推荐的那家", evidence.detail());
    }

    /** 还没定标时没有既成事实：这一条要落在「无可比对」，不能算成被人改过 */
    @Test
    void inquiryWithoutAnyAwardedItemHasNoFact() {
        candidates("11", 101L, 102L);
        when(quoteMapper.selectByInquiryId(INQUIRY_ID)).thenReturn(List.of(
                quote(101L, item(11L, StatusEnum.QuoteStatus.LOST.getValue()))));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11=1")));

        assertEquals(0, evidence.matched());
        assertEquals(0, evidence.differed());
        assertEquals(1, evidence.noFact());
        assertNull(evidence.detail());
    }

    /** 后来加了一家报价也不会让历史结论错位：位次越界就当没有可比对 */
    @Test
    void indexBeyondTheQuotedSuppliersIsNotJudged() {
        candidates("11", 101L);
        won(101L, 11L);

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11=4")));

        assertEquals(1, evidence.noFact());
    }

    /** 草稿里根本没有推荐位（模型只给了理由、或整单弃权）时不查库，也不占分母 */
    @Test
    void draftWithoutRecommendationsStaysOutOfTheDenominator() {
        assertEquals(1, probe.loadDraftVsActual(row(null)).noFact());
        assertEquals(1, probe.loadDraftVsActual(row("{}")).noFact());
        assertEquals(1, probe.loadDraftVsActual(row("{\"recommended\":[]}")).noFact());
        assertEquals(1, probe.loadDraftVsActual(row("{\"recommended\":[{\"itemKey\":\"\",\"supplierIndex\":0}]}")).noFact());

        verifyNoInteractions(bidEvaluationSupport, quoteMapper);
    }

    /** 草稿被写成非 JSON 时按无可比对处理，不能让一页指标因为一条脏数据整块报错 */
    @Test
    void unreadableDraftFallsBackToNoFact() {
        AdoptionEvidence evidence = probe.loadDraftVsActual(row("不是 JSON"));

        assertEquals(1, evidence.noFact());
        verifyNoInteractions(bidEvaluationSupport, quoteMapper);
    }

    private void candidates(String itemKey, Long... supplierIds) {
        when(bidEvaluationSupport.candidateSuppliers(INQUIRY_ID))
                .thenReturn(Map.of(itemKey, List.of(supplierIds)));
    }

    private void won(Long supplierId, Long inquiryItemId) {
        when(quoteMapper.selectByInquiryId(INQUIRY_ID))
                .thenReturn(List.of(quote(supplierId, item(inquiryItemId, StatusEnum.QuoteStatus.WON.getValue()))));
    }

    private QuoteDTO quote(Long supplierId, QuoteItemDTO... items) {
        QuoteDTO quote = new QuoteDTO();
        quote.setSupplierId(supplierId);
        quote.setItems(List.of(items));
        return quote;
    }

    private QuoteItemDTO item(Long inquiryItemId, String status) {
        QuoteItemDTO item = new QuoteItemDTO();
        item.setInquiryItemId(inquiryItemId);
        item.setStatus(status);
        return item;
    }

    private AiTaskLog row(String draftValues) {
        AiTaskLog row = new AiTaskLog();
        row.setId(5L);
        row.setTaskType(AiTaskType.BID_EVALUATION.getCode());
        row.setBizId(INQUIRY_ID);
        row.setDraftValues(draftValues);
        return row;
    }

    private String draft(String... itemKeyAndIndex) {
        StringBuilder json = new StringBuilder("{\"recommended\":[");
        for (int i = 0; i < itemKeyAndIndex.length; i++) {
            String[] parts = itemKeyAndIndex[i].split("=");
            json.append(i == 0 ? "" : ",")
                    .append("{\"itemKey\":\"").append(parts[0])
                    .append("\",\"supplierIndex\":").append(parts[1]).append('}');
        }
        return json.append("]}").toString();
    }
}
