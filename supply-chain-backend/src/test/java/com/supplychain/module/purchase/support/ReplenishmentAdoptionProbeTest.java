package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.ai.AdoptionEvidence;
import com.supplychain.common.ai.AdoptionEvidenceProbe;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.module.purchase.entity.PurchaseRequestItem;
import com.supplychain.module.purchase.entity.ReplenishmentSuggestion;
import com.supplychain.module.purchase.mapper.PurchaseRequestItemMapper;
import com.supplychain.module.purchase.mapper.ReplenishmentSuggestionMapper;
import com.supplychain.module.system.entity.AiTaskLog;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 补货建议的采纳效果：一行日志代表某门店当日整批建议，所以按建议行计数，
 * 「改没过建议」看的是门店最终提交的要货数量，而不是模型写的那段依据。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class ReplenishmentAdoptionProbeTest {

    private static final Long LOG_ID = 31L;

    @Mock
    private ReplenishmentSuggestionMapper suggestionMapper;
    @Mock
    private PurchaseRequestItemMapper requestItemMapper;

    private ReplenishmentAdoptionProbe probe;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, ReplenishmentSuggestion.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, PurchaseRequestItem.class));
    }

    @BeforeEach
    void setUp() {
        probe = new ReplenishmentAdoptionProbe(suggestionMapper, requestItemMapper);
    }

    @Test
    void taskIsReplenishment() {
        assertEquals(AiTaskType.REPLENISHMENT, probe.task());
    }

    /** 门店按建议量提交，才算按建议执行 */
    @Test
    void unchangedRequestedQuantityCountsAsAdvised() {
        adopted(suggestion(1L, 500L, 88L, "20"));
        requested(item(88L, 500L, "20"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row());

        assertEquals(1, evidence.matched());
        assertEquals(0, evidence.differed());
        assertEquals(0, evidence.noFact());
        assertNull(evidence.detail());
    }

    /** 数量写 20 与建议 20.00 是同一个量，比较按数值口径 */
    @Test
    void quantityIsComparedAsNumberNotText() {
        adopted(suggestion(1L, 500L, 88L, "20.00"));
        requested(item(88L, 500L, "20"));

        assertEquals(1, probe.loadDraftVsActual(row()).matched());
    }

    /** 门店改了要货数量：这才是「与建议不同」，改的是数量不是模型那段话 */
    @Test
    void changedRequestedQuantityCountsAsDiffered() {
        adopted(suggestion(1L, 500L, 88L, "20"));
        requested(item(88L, 500L, "15"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row());

        assertEquals(0, evidence.matched());
        assertEquals(1, evidence.differed());
        assertEquals("其中 1 条改过要货数量", evidence.detail());
    }

    /** 同商品被拆成两行时，门店真正要的量是合计，不能逐行比对建议量 */
    @Test
    void splitRequestLinesAreSummedBeforeComparing() {
        adopted(suggestion(1L, 500L, 88L, "100"));
        requested(item(88L, 500L, "60"), item(88L, 500L, "40"));

        assertEquals(1, probe.loadDraftVsActual(row()).matched());
    }

    /** 跨张要货单时按「哪张单的哪个商品」归并，不能把两张单的量加在一起 */
    @Test
    void quantityIsMatchedPerRequest() {
        adopted(suggestion(1L, 500L, 88L, "100"));
        requested(item(88L, 500L, "60"), item(88L, 777L, "40"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row());

        assertEquals(1, evidence.differed());
    }

    /** 采纳回写没带要货单：这一条没有可比的实际单据，不并入分母也不判改过 */
    @Test
    void suggestionWithoutRequestHasNoFact() {
        adopted(suggestion(1L, null, 88L, "20"));

        AdoptionEvidence evidence = probe.loadDraftVsActual(row());

        assertEquals(1, evidence.noFact());
        assertEquals(0, evidence.matched() + evidence.differed());
        verifyNoInteractions(requestItemMapper);
    }

    /** 纯规则给出的行没有建议量，人提交了也不该算成「按建议执行」 */
    @Test
    void suggestionWithoutQuantityIsNotJudged() {
        adopted(suggestion(1L, 500L, 88L, null));
        requested(item(88L, 500L, "20"));

        assertEquals(1, probe.loadDraftVsActual(row()).noFact());
    }

    /** 要货单里没有这个商品（明细被删过）时没有落点，按无可比对处理 */
    @Test
    void productMissingFromRequestIsNotJudged() {
        adopted(suggestion(1L, 500L, 88L, "20"));
        requested(item(999L, 500L, "20"));

        assertEquals(1, probe.loadDraftVsActual(row()).noFact());
    }

    /** 整批没有一行被采纳（全忽略或建议被重算覆盖）时不占分母 */
    @Test
    void batchWithoutAdoptedRowHasNoFact() {
        when(suggestionMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        assertEquals(1, probe.loadDraftVsActual(row()).noFact());
        verifyNoInteractions(requestItemMapper);
    }

    @Test
    void logWithoutIdentityIsNotJudged() {
        assertEquals(1, probe.loadDraftVsActual(null).noFact());
        assertEquals(1, probe.loadDraftVsActual(new AiTaskLog()).noFact());
        verifyNoInteractions(suggestionMapper, requestItemMapper);
    }

    /** 行级计数按建议行：数据不足那一档不算「生成」，否则分母里混进没给出建议量的行 */
    @Test
    void windowVolumeBucketsBySuggestionStatus() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<QueryWrapper<ReplenishmentSuggestion>> captor = ArgumentCaptor.forClass(QueryWrapper.class);
        when(suggestionMapper.selectMaps(captor.capture())).thenReturn(List.of(
                bucket(ReplenishmentSuggestion.STATUS_PENDING, 2L),
                bucket(ReplenishmentSuggestion.STATUS_ADOPTED, 1L),
                bucket(ReplenishmentSuggestion.STATUS_IGNORED, 1L),
                bucket(ReplenishmentSuggestion.STATUS_INSUFFICIENT, 7L)));
        AdoptionEvidenceProbe.Volume volume =
                probe.windowVolume(LocalDateTime.now().minusDays(7), LocalDateTime.now());

        assertEquals(2L, volume.pending());
        assertEquals(1L, volume.adopted());
        assertEquals(1L, volume.ignored());
        assertEquals(4L, volume.generated());
        assertEquals(7L, volume.insufficient());
        // 分桶必须在 SQL 侧完成：把区间内每行的状态搬回 JVM 再数，指标页一开就是几十万次行传输
        QueryWrapper<ReplenishmentSuggestion> wrapper = captor.getValue();
        assertTrue(wrapper.getSqlSelect() != null && wrapper.getSqlSelect().contains("COUNT(*)"),
                String.valueOf(wrapper.getSqlSelect()));
        assertTrue(wrapper.getSqlSegment().contains("GROUP BY"), wrapper.getSqlSegment());
    }

    private void adopted(ReplenishmentSuggestion... rows) {
        when(suggestionMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(rows));
    }

    private void requested(PurchaseRequestItem... rows) {
        when(requestItemMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(rows));
    }

    private ReplenishmentSuggestion suggestion(Long id, Long requestId, Long productId, String suggestedQty) {
        ReplenishmentSuggestion row = new ReplenishmentSuggestion();
        row.setId(id);
        row.setRequestId(requestId);
        row.setProductId(productId);
        row.setSuggestedQty(suggestedQty == null ? null : new BigDecimal(suggestedQty));
        row.setStatus(ReplenishmentSuggestion.STATUS_ADOPTED);
        row.setAiTaskId(LOG_ID);
        return row;
    }

    private Map<String, Object> bucket(int status, long total) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("status", status);
        row.put("total", total);
        return row;
    }

    private PurchaseRequestItem item(Long productId, Long requestId, String quantity) {
        PurchaseRequestItem item = new PurchaseRequestItem();
        item.setProductId(productId);
        item.setRequestId(requestId);
        item.setQuantity(new BigDecimal(quantity));
        return item;
    }

    private AiTaskLog row() {
        AiTaskLog row = new AiTaskLog();
        row.setId(LOG_ID);
        row.setTaskType(AiTaskType.REPLENISHMENT.getCode());
        return row;
    }
}
