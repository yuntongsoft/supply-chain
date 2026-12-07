package com.supplychain.module.system.service.impl;

import com.supplychain.common.ai.AdoptionEvidence;
import com.supplychain.common.ai.AdoptionEvidenceProbe;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiTaskLedger;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.config.AiProperties;
import com.supplychain.module.system.dto.AiAdoptionMetricDTO;
import com.supplychain.module.system.entity.AiTaskLog;
import com.supplychain.module.system.mapper.AiTaskLogMapper;
import com.supplychain.module.system.vo.AiAdoptionMetricQueryVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 采纳效果口径：plan §7 的三个分母在这里钉死。
 * 这一页的数字没有第二处可以对照，一旦分母混进未处置的行，指标只会安静地变好或变差，没人会去复核。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class AiAdoptionMetricServiceImplTest {

    private static final Pattern DEVELOPER_IDENTIFIER = Pattern.compile("[A-Za-z]{3,}|_");

    @Mock
    private AiTaskLogMapper aiTaskLogMapper;

    private AiAdoptionMetricServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AiAdoptionMetricServiceImpl(aiTaskLogMapper, List.of(), new AiProperties());
    }

    /** 待处置的 5 条不进分母：否则刚生成还没人看的草稿会把采纳率拉成上线时长的函数 */
    @Test
    void adoptionRateDividesByDisposedRowsOnly() {
        when(aiTaskLogMapper.countTaskStatus(any(), any())).thenReturn(List.of(
                status(AiTaskType.BID_EVALUATION, AiTaskLedger.STATUS_PENDING, 2),
                status(AiTaskType.BID_EVALUATION, AiTaskLedger.STATUS_GENERATED, 5),
                status(AiTaskType.BID_EVALUATION, AiTaskLedger.STATUS_ADOPTED, 3),
                status(AiTaskType.BID_EVALUATION, AiTaskLedger.STATUS_IGNORED, 1),
                status(AiTaskType.BID_EVALUATION, AiTaskLedger.STATUS_FAILED, 4)));
        when(aiTaskLogMapper.countReasonByTask(any(), any())).thenReturn(List.of());
        when(aiTaskLogMapper.countChainedStatus(any(), any())).thenReturn(List.of());
        service = new AiAdoptionMetricServiceImpl(aiTaskLogMapper,
                List.of(new FakeProbe(AiTaskType.BID_EVALUATION, List.of(
                        AdoptionEvidence.ofLines(1, 0, 0, null),
                        AdoptionEvidence.ofLines(0, 1, 0, "其中 1 行改过数量"),
                        AdoptionEvidence.ofLines(1, 0, 0, null)), null)), new AiProperties());
        when(aiTaskLogMapper.selectAdoptedSample(eq("bid_evaluation"), any(), any(), anyInt()))
                .thenReturn(List.of(adopted(1L), adopted(2L), adopted(3L)));

        AiAdoptionMetricDTO.TaskEffect bid = effect(AiTaskType.BID_EVALUATION);

        assertEquals(9L, bid.getGenerated());
        assertEquals(5L, bid.getPending());
        assertEquals(4L, bid.getFailed());
        assertEquals(2, bid.getAsAdvised());
        assertEquals(1, bid.getDiffered());
        // 已采纳 3 + 已忽略 1 = 已处置 4，未处置与失败的行都不在分母里
        assertEquals(new BigDecimal("50.0"), bid.getAdoptionRate());
        assertEquals(new BigDecimal("33.3"), bid.getModifyRate());
        // 差异只来自一次生成时，原样用探针那句：改的是哪个字段只有环节自己知道
        assertEquals("其中 1 行改过数量", bid.getDiffNote());
        assertTrue(bid.getComparable());
    }

    /** 没装探针的环节报「不适用」而不是 0%：读的人会把 0% 理解成建议没人用 */
    @Test
    void taskWithoutProbeReportsWhyInsteadOfAZeroRate() {
        when(aiTaskLogMapper.countTaskStatus(any(), any())).thenReturn(List.of(
                status(AiTaskType.SUPPLIER_SHORTLIST, AiTaskLedger.STATUS_ADOPTED, 6)));
        when(aiTaskLogMapper.countReasonByTask(any(), any())).thenReturn(List.of());
        when(aiTaskLogMapper.countChainedStatus(any(), any())).thenReturn(List.of());

        AiAdoptionMetricDTO.TaskEffect shortlist = effect(AiTaskType.SUPPLIER_SHORTLIST);

        assertFalse(shortlist.getComparable());
        assertNull(shortlist.getAdoptionRate());
        assertNull(shortlist.getModifyRate());
        assertNotNull(shortlist.getNotApplicableReason());
        assertFalse(DEVELOPER_IDENTIFIER.matcher(shortlist.getNotApplicableReason()).find());
        assertEquals(6L, shortlist.getAdopted());
    }

    /** 补货的一行日志是一批建议：条数按建议行计，批次级的失败不能混进同一列 */
    @Test
    void batchTaskCountsSuggestionRowsAndLeavesBatchFailuresToTheReasonTable() {
        when(aiTaskLogMapper.countTaskStatus(any(), any())).thenReturn(List.of(
                status(AiTaskType.REPLENISHMENT, AiTaskLedger.STATUS_GENERATED, 2),
                status(AiTaskType.REPLENISHMENT, AiTaskLedger.STATUS_ADOPTED, 1),
                status(AiTaskType.REPLENISHMENT, AiTaskLedger.STATUS_FAILED, 3)));
        when(aiTaskLogMapper.countReasonByTask(any(), any())).thenReturn(List.of());
        when(aiTaskLogMapper.countChainedStatus(any(), any())).thenReturn(List.of());
        service = new AiAdoptionMetricServiceImpl(aiTaskLogMapper, List.of(new FakeProbe(
                AiTaskType.REPLENISHMENT,
                List.of(AdoptionEvidence.ofLines(40, 6, 3, "其中 6 条改过要货数量")),
                new AdoptionEvidenceProbe.Volume(62, 50, 4, 8, 11))), new AiProperties());
        when(aiTaskLogMapper.selectAdoptedSample(eq("replenishment"), any(), any(), anyInt()))
                .thenReturn(List.of(adopted(7L)));

        AiAdoptionMetricDTO.TaskEffect replenishment = effect(AiTaskType.REPLENISHMENT);

        assertEquals(62L, replenishment.getGenerated());
        assertEquals(50L, replenishment.getAdopted());
        assertEquals(4L, replenishment.getIgnored());
        assertEquals(8L, replenishment.getPending());
        assertEquals(11L, replenishment.getInsufficient());
        assertNull(replenishment.getFailed());
        assertNotNull(replenishment.getCountNote());
        // 分母是建议条数：采纳 50 + 忽略 4 里再剔掉 3 条查不到实际单据的，40 条原样按建议执行
        assertEquals(new BigDecimal("78.4"), replenishment.getAdoptionRate());
        assertEquals(new BigDecimal("13.0"), replenishment.getModifyRate());
    }

    /** 一次生成几十条建议时，被改的条数分散在几次生成里也要说出来，否则读的人以为只改了一处 */
    @Test
    void batchSampleSumsAcrossGenerations() {
        when(aiTaskLogMapper.countTaskStatus(any(), any())).thenReturn(List.of(
                status(AiTaskType.REPLENISHMENT, AiTaskLedger.STATUS_ADOPTED, 3)));
        when(aiTaskLogMapper.countReasonByTask(any(), any())).thenReturn(List.of());
        when(aiTaskLogMapper.countChainedStatus(any(), any())).thenReturn(List.of());
        service = new AiAdoptionMetricServiceImpl(aiTaskLogMapper, List.of(new FakeProbe(
                AiTaskType.REPLENISHMENT,
                List.of(AdoptionEvidence.ofLines(9, 2, 0, "其中 2 条改过要货数量"),
                        AdoptionEvidence.ofLines(8, 3, 1, "其中 3 条改过要货数量"),
                        AdoptionEvidence.ofLines(10, 0, 0, null)),
                new AdoptionEvidenceProbe.Volume(90, 33, 12, 45, 6))), new AiProperties());
        when(aiTaskLogMapper.selectAdoptedSample(eq("replenishment"), any(), any(), anyInt()))
                .thenReturn(List.of(adopted(1L), adopted(2L), adopted(3L)));

        AiAdoptionMetricDTO.TaskEffect replenishment = effect(AiTaskType.REPLENISHMENT);

        assertEquals(27, replenishment.getAsAdvised());
        assertEquals(5, replenishment.getDiffered());
        assertEquals(1, replenishment.getNoActualRecord());
        assertEquals("共 5 条与建议不同，分布在 2 次生成里", replenishment.getDiffNote());
        // 分母换成建议条数：33 采纳 + 12 忽略 − 1 条查不到实际单据 = 44 条可比对的已处置建议
        assertEquals(new BigDecimal("61.4"), replenishment.getAdoptionRate());
        assertEquals(new BigDecimal("15.6"), replenishment.getModifyRate());
    }

    /** 样本被限量截断时必须留一句，否则「回查到的差异条数」会被读成全量结论 */
    @Test
    void truncatedSampleSaysSo() {
        when(aiTaskLogMapper.countTaskStatus(any(), any())).thenReturn(List.of(
                status(AiTaskType.BID_EVALUATION, AiTaskLedger.STATUS_ADOPTED, 260)));
        when(aiTaskLogMapper.countReasonByTask(any(), any())).thenReturn(List.of());
        when(aiTaskLogMapper.countChainedStatus(any(), any())).thenReturn(List.of());
        service = new AiAdoptionMetricServiceImpl(aiTaskLogMapper,
                List.of(new FakeProbe(AiTaskType.BID_EVALUATION, List.of(), null)), new AiProperties());
        when(aiTaskLogMapper.selectAdoptedSample(eq("bid_evaluation"), any(), any(), anyInt()))
                .thenReturn(IntStream.rangeClosed(1, 200).mapToObj(this::adopted).toList());

        AiAdoptionMetricDTO.TaskEffect bid = effect(AiTaskType.BID_EVALUATION);

        assertEquals(200, bid.getNoActualRecord());
        assertEquals("已采纳记录多于 200 条，只回查了最近 200 条", bid.getSampleNote());
        // 分子只覆盖样本、分母是整个区间，这种比例报出来只会误导，所以宁可不给
        assertNull(bid.getAdoptionRate());
    }

    /** 环节下线后账本里还有历史行，不并出来的话表格合计会小于区间总数 */
    @Test
    void retiredTaskRowsAreKeptInPlainSight() {
        Map<String, Object> retired = status(AiTaskType.BID_EVALUATION, AiTaskLedger.STATUS_ADOPTED, 3);
        retired.put("taskType", "legacy_flow");
        when(aiTaskLogMapper.countTaskStatus(any(), any())).thenReturn(List.of(retired));
        when(aiTaskLogMapper.countReasonByTask(any(), any())).thenReturn(List.of());
        when(aiTaskLogMapper.countChainedStatus(any(), any())).thenReturn(List.of());

        AiAdoptionMetricDTO dto = service.metrics(new AiAdoptionMetricQueryVO());

        AiAdoptionMetricDTO.TaskEffect row = dto.getTasks().get(dto.getTasks().size() - 1);
        assertEquals("已下线环节", row.getTaskLabel());
        assertEquals(3L, row.getAdopted());
        assertFalse(row.getComparable());
        assertEquals(3L, dto.getTotalRows());
    }

    /** 安全拦截的三档在截断前先合计：列出的原因行少了，卡片上的数字不能跟着少 */
    @Test
    void securityTotalsAreComputedBeforeTheReasonRowsAreCapped() {
        when(aiTaskLogMapper.countTaskStatus(any(), any())).thenReturn(List.of());
        when(aiTaskLogMapper.countChainedStatus(any(), any())).thenReturn(List.of());
        List<Map<String, Object>> reasons = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            reasons.add(reason(i % 2 == 0 ? AiErrorCode.SENSITIVE_BLOCKED.name() : AiErrorCode.TIMEOUT.name(),
                    AiTaskLedger.STATUS_FAILED, 4));
        }
        when(aiTaskLogMapper.countReasonByTask(any(), any())).thenReturn(reasons);

        AiAdoptionMetricDTO dto = service.metrics(new AiAdoptionMetricQueryVO());

        // 13 组出网拦截 × 每组 4 条，列出来的行少了也不能带着合计一起少
        assertEquals(52L, dto.getSecurity().getOutboundBlocked());
        assertEquals(20, dto.getReasons().size());
        assertNotNull(dto.getReasonNote());
    }

    /** 依据未过复核、采纳后退回都交付过结果：只在数据安全里数一次，不能再列进「没跑成的原因」 */
    @Test
    void rowsThatGotADeliveredResultAreNotListedAsFailures() {
        when(aiTaskLogMapper.countTaskStatus(any(), any())).thenReturn(List.of());
        when(aiTaskLogMapper.countChainedStatus(any(), any())).thenReturn(List.of());
        when(aiTaskLogMapper.countReasonByTask(any(), any())).thenReturn(List.of(
                reason(AiErrorCode.TEXT_UNVERIFIED.name(), AiTaskLedger.STATUS_GENERATED, 2),
                reason(AiErrorCode.INVALIDATED.name(), AiTaskLedger.STATUS_GENERATED, 7),
                reason(AiErrorCode.SENSITIVE_BLOCKED.name(), AiTaskLedger.STATUS_FAILED, 5)));

        AiAdoptionMetricDTO dto = service.metrics(new AiAdoptionMetricQueryVO());

        assertEquals(2L, dto.getSecurity().getRationaleUnverified());
        assertEquals(1, dto.getReasons().size());
        assertEquals(AiErrorCode.SENSITIVE_BLOCKED.name(), dto.getReasons().get(0).getErrorCode());
    }

    /** 原因分布不能出现没登记过的码：新增码时要一起给人看的那句话 */
    @Test
    void knownReasonCodesGetTheirPlainTextLabel() {
        when(aiTaskLogMapper.countTaskStatus(any(), any())).thenReturn(List.of());
        when(aiTaskLogMapper.countChainedStatus(any(), any())).thenReturn(List.of());
        when(aiTaskLogMapper.countReasonByTask(any(), any())).thenReturn(List.of(
                reason(AiErrorCode.SENSITIVE_BLOCKED.name(), AiTaskLedger.STATUS_FAILED, 3),
                reason(null, AiTaskLedger.STATUS_FAILED, 1),
                reason("SOMETHING_REMOVED", AiTaskLedger.STATUS_FAILED, 1)));

        AiAdoptionMetricDTO dto = service.metrics(new AiAdoptionMetricQueryVO());

        assertEquals(AiErrorCode.SENSITIVE_BLOCKED.getMessage(), dto.getReasons().get(0).getReasonLabel());
        assertEquals("未记录原因", dto.getReasons().get(1).getReasonLabel());
        assertFalse(dto.getReasons().get(2).getReasonLabel().matches(".*[A-Za-z_].*"),
                "改过名的原因也不把码摆给管理员，原文留在调用记录列表");
        assertFalse(dto.getReasons().get(0).getReasonLabel().contains("SENSITIVE_BLOCKED"));
    }

    /** 串联行卡在待执行时，页面要给出最早一条的时间与「调度只投递」这句解释 */
    @Test
    void chainedRowsStillQueuedAreExplainedWithTheOldestOne() {
        when(aiTaskLogMapper.countTaskStatus(any(), any())).thenReturn(List.of());
        when(aiTaskLogMapper.countReasonByTask(any(), any())).thenReturn(List.of());
        Map<String, Object> pending = new LinkedHashMap<>();
        pending.put("status", AiTaskLedger.STATUS_PENDING);
        pending.put("total", 3L);
        pending.put("earliest", LocalDateTime.now().minusHours(9));
        when(aiTaskLogMapper.countChainedStatus(any(), any())).thenReturn(List.of(pending));

        AiAdoptionMetricDTO.Chained chained = service.metrics(new AiAdoptionMetricQueryVO()).getChained();

        assertEquals(3L, chained.getPending());
        assertNotNull(chained.getOldestPendingTime());
        assertTrue(chained.getNote().contains("3 条串联任务没跑完"));
    }

    /** 时间窗与调用记录页共用一条规则，两个入口不能各算各的 */
    @Test
    void windowFallsBackToSevenDaysAndSaysSo() {
        when(aiTaskLogMapper.countTaskStatus(any(), any())).thenReturn(List.of());
        when(aiTaskLogMapper.countReasonByTask(any(), any())).thenReturn(List.of());
        when(aiTaskLogMapper.countChainedStatus(any(), any())).thenReturn(List.of());
        AiAdoptionMetricQueryVO query = new AiAdoptionMetricQueryVO();
        query.setEndTime(LocalDateTime.of(2026, 12, 7, 12, 0));

        AiAdoptionMetricDTO dto = service.metrics(query);

        assertEquals(LocalDateTime.of(2026, 11, 30, 12, 0), dto.getStartTime());
        assertTrue(dto.getWindowNote().contains("未选开始时间"));
    }

    private AiAdoptionMetricDTO.TaskEffect effect(AiTaskType type) {
        AiAdoptionMetricDTO dto = service.metrics(new AiAdoptionMetricQueryVO());
        return dto.getTasks().stream()
                .filter(row -> type.getCode().equals(row.getTaskType()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("出参缺少环节行 " + type.name()));
    }

    private static Map<String, Object> status(AiTaskType type, int status, long total) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("taskType", type.getCode());
        row.put("status", status);
        row.put("total", total);
        return row;
    }

    private static Map<String, Object> reason(String code, int status, long total) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("taskType", AiTaskType.QUOTE_OCR.getCode());
        row.put("errorCode", code);
        row.put("status", status);
        row.put("total", total);
        return row;
    }

    private AiTaskLog adopted(long id) {
        AiTaskLog row = new AiTaskLog();
        row.setId(id);
        row.setStatus(AiTaskLedger.STATUS_ADOPTED);
        return row;
    }

    /** 探针由环节自己实现，测试里只关心指标服务怎么汇总它们的三个数 */
    private static final class FakeProbe implements AdoptionEvidenceProbe {

        private final AiTaskType task;
        private final Deque<AdoptionEvidence> results;
        private final AdoptionEvidenceProbe.Volume volume;

        private FakeProbe(AiTaskType task, List<AdoptionEvidence> results,
                          AdoptionEvidenceProbe.Volume volume) {
            this.task = task;
            this.results = new ArrayDeque<>(results);
            this.volume = volume;
        }

        @Override
        public AiTaskType task() {
            return task;
        }

        @Override
        public AdoptionEvidence loadDraftVsActual(AiTaskLog row) {
            return results.isEmpty() ? AdoptionEvidence.withoutFact() : results.poll();
        }

        @Override
        public Volume windowVolume(LocalDateTime start, LocalDateTime end) {
            return volume;
        }
    }
}
