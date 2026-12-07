package com.supplychain.module.supplier.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.ai.AdoptionEvidence;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.dto.QuoteItemDTO;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.system.entity.AiTaskLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 报价识别的采纳效果：识别只到预填，供应商改完才提交，所以比的是提交后的报价行。
 * 未填价的占位行不算既成事实——否则「识别出 5 行、供应商只提交了 2 行」会被读成改了 3 行。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class QuoteRecognitionAdoptionProbeTest {

    private static final Long INQUIRY_ID = 12L;
    private static final Long SUPPLIER_ID = 101L;

    @Mock
    private QuoteMapper quoteMapper;

    private QuoteRecognitionAdoptionProbe probe;

    @BeforeEach
    void setUp() {
        probe = new QuoteRecognitionAdoptionProbe(quoteMapper, new ObjectMapper());
    }

    @Test
    void taskIsQuoteOcr() {
        assertEquals(AiTaskType.QUOTE_OCR, probe.task());
    }

    /** 单价与最大供货量都原样提交，才算按建议执行 */
    @Test
    void untouchedLineCountsAsAdvised() {
        submitted(item(11L, "12.50", "100"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11", "\"12.50\"", "\"100\"")));

        assertEquals(1, evidence.matched());
        assertEquals(0, evidence.differed());
        assertEquals(0, evidence.noFact());
        assertNull(evidence.detail());
    }

    /** 模型写 12.5、库里存 12.50 是同一个价，比较按数值而不是按字符串 */
    @Test
    void numberFormatIsNormalizedBeforeComparing() {
        submitted(item(11L, "12.50", "100"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11", "12.5", "100")));

        assertEquals(1, evidence.matched());
    }

    /** 供应商改了单价就是「与建议不同」，哪怕只有价格这一层可比 */
    @Test
    void changedPriceCountsAsDiffered() {
        submitted(item(11L, "11.80", "100"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11", "12.50", "100")));

        assertEquals(0, evidence.matched());
        assertEquals(1, evidence.differed());
        assertEquals("其中 1 行改过单价或最大供货量", evidence.detail());
    }

    /** 只改了供货量也算改过：两个字段任一处不一致就是人动过 */
    @Test
    void changedSupplyQuantityCountsAsDiffered() {
        submitted(item(11L, "12.50", "80"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11", "12.50", "100")));

        assertEquals(1, evidence.differed());
    }

    /** 草稿只有量没有价时，价格那一层不参与判定，不能拿空值去比 */
    @Test
    void onlyComparableFieldsAreJudged() {
        submitted(item(11L, "12.50", "100"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11", "null", "\"100\"")));

        assertEquals(1, evidence.matched());
    }

    /** 一行日志就是这一份报价的识别结果：改过一行就整份算「与建议不同」，改了几行落在那句说明里 */
    @Test
    void oneChangedLineMakesTheWholeQuoteDiffered() {
        when(quoteMapper.selectByInquiryAndSupplier(INQUIRY_ID, SUPPLIER_ID)).thenReturn(quote(
                item(11L, "12.50", "100"),
                item(12L, "9.00", "50")));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(
                "{\"items\":[" + draftLine("11", "12.50", "100") + "," + draftLine("12", "8.50", "50") + "]}"));

        assertEquals(0, evidence.matched());
        assertEquals(1, evidence.differed());
        assertEquals("其中 1 行改过单价或最大供货量", evidence.detail());
    }

    /** 「面议」这类原文读不成数字，整份草稿就没有可比值，不必去查报价 */
    @Test
    void nonNumericDraftLineIsNotJudged() {
        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11", "\"面议\"", "\"按量供货\"")));

        assertEquals(1, evidence.noFact());
        assertEquals(0, evidence.matched() + evidence.differed());
        verifyNoInteractions(quoteMapper);
    }

    /** 识别了但供应商还没提交报价：没有既成事实，按无可比对处理 */
    @Test
    void unsubmittedQuoteHasNoFact() {
        when(quoteMapper.selectByInquiryAndSupplier(INQUIRY_ID, SUPPLIER_ID)).thenReturn(null);

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11", "12.50", "100")));

        assertEquals(1, evidence.noFact());
    }

    /** 空价占位行是「还没填」，不是「填成 0」 */
    @Test
    void placeholderLinesAreNotFacts() {
        when(quoteMapper.selectByInquiryAndSupplier(INQUIRY_ID, SUPPLIER_ID)).thenReturn(quote(
                item(11L, null, "100"),
                item(12L, "0", null)));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11", "12.50", "100")));

        assertEquals(1, evidence.noFact());
    }

    /** 草稿里的明细在本次报价里找不到（商品被换过、单被重开）时不硬套到第一行 */
    @Test
    void unknownItemKeyIsSkipped() {
        submitted(item(99L, "12.50", "100"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row(draft("11", "12.50", "100")));

        assertEquals(1, evidence.noFact());
    }

    /** 记录没带发起供应商（后台代识别）时无从定位那份报价，也不该去查库 */
    @Test
    void logWithoutSupplierStaysOutOfTheDenominator() {
        AiTaskLog row = row(draft("11", "12.50", "100"));
        row.setSupplierId(null);

        assertEquals(1, probe.loadDraftVsActual(row).noFact());
        assertEquals(1, probe.loadDraftVsActual(row(null)).noFact());
        verifyNoInteractions(quoteMapper);
    }

    private void submitted(QuoteItemDTO... items) {
        when(quoteMapper.selectByInquiryAndSupplier(INQUIRY_ID, SUPPLIER_ID)).thenReturn(quote(items));
    }

    private QuoteDTO quote(QuoteItemDTO... items) {
        QuoteDTO quote = new QuoteDTO();
        quote.setSupplierId(SUPPLIER_ID);
        quote.setItems(List.of(items));
        return quote;
    }

    private QuoteItemDTO item(Long inquiryItemId, String unitPrice, String maxSupplyQuantity) {
        QuoteItemDTO item = new QuoteItemDTO();
        item.setInquiryItemId(inquiryItemId);
        item.setUnitPrice(unitPrice == null ? null : new BigDecimal(unitPrice));
        item.setMaxSupplyQuantity(maxSupplyQuantity == null ? null : new BigDecimal(maxSupplyQuantity));
        return item;
    }

    /** 草稿值的写法：模型有时给数字有时给带引号的字符串，两条路都要走通 */
    private String draftLine(String itemKey, String unitPrice, String maxSupplyQuantity) {
        return "{\"itemKey\":\"" + itemKey + "\",\"unitPrice\":" + unitPrice
                + ",\"maxSupplyQuantity\":" + maxSupplyQuantity + "}";
    }

    private String draft(String itemKey, String unitPrice, String maxSupplyQuantity) {
        return "{\"items\":[" + draftLine(itemKey, unitPrice, maxSupplyQuantity) + "]}";
    }

    private AiTaskLog row(String draftValues) {
        AiTaskLog row = new AiTaskLog();
        row.setId(7L);
        row.setTaskType(AiTaskType.QUOTE_OCR.getCode());
        row.setBizType(AiBizType.INQUIRY_ORDER);
        row.setBizId(INQUIRY_ID);
        row.setSupplierId(SUPPLIER_ID);
        row.setDraftValues(draftValues);
        return row;
    }
}
