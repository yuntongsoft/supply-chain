package com.supplychain.common.ai;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.module.system.entity.AiTaskLog;
import com.supplychain.module.system.mapper.AiTaskLogMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ai_task_log 写入面：列宽截断、默认值补齐、条件更新是这张表仅有的三道正确性闸门，
 * 少一道就会出现「1406 拦掉整行」或「重复采纳覆盖首次采纳人」。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@ExtendWith(MockitoExtension.class)
class AiTaskLedgerTest {

    private static final long ROW_ID = 5L;

    /** blocked_fields 列宽：生产侧常量是私有的，测试按迁移脚本的列定义断言 */
    private static final int BLOCKED_FIELDS_COL_MAX = 500;

    @Mock
    private AiTaskLogMapper aiTaskLogMapper;

    private AiTaskLedger ledger;

    /**
     * 脱离 MyBatis-Plus 容器时 lambda 列缓存不会装填，
     * LambdaUpdateWrapper.set 解析列名会直接抛「can not find lambda cache」
     */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, AiTaskLog.class));
    }

    @BeforeEach
    void setUp() {
        ledger = new AiTaskLedger(aiTaskLogMapper);
    }

    @Test
    void recordMustFillAuditDefaultsAndReturnRowId() {
        AiTaskLog row = new AiTaskLog();
        row.setTaskType(AiTaskType.REPLENISHMENT.getCode());
        when(aiTaskLogMapper.insert(any(AiTaskLog.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, AiTaskLog.class).setId(77L);
            return 1;
        });

        assertEquals(77L, ledger.record(row).longValue());
        assertEquals(AiTaskLedger.STATUS_PENDING, row.getStatus().intValue());
        assertEquals(AiPatterns.VERSION, row.getSanitizerVersion());
        assertEquals(AiPromptCatalog.VERSION, row.getPromptVersion());
        assertEquals(0, row.getTriggerType().intValue());
    }

    @Test
    void recordFailureMustNotBreakBusinessCall() {
        when(aiTaskLogMapper.insert(any(AiTaskLog.class)))
                .thenThrow(new RuntimeException("Data too long for column 'blocked_fields'"));

        assertNull(ledger.record(new AiTaskLog()));
    }

    @Test
    void insertPendingMustSwallowMissingTable() {
        when(aiTaskLogMapper.insert(any(AiTaskLog.class)))
                .thenThrow(new RuntimeException("Table 'gitee_supply_chain.ai_task_log' doesn't exist"));

        assertNull(ledger.insertPending(new AiTaskLog()));
    }

    @Test
    void updateMustTruncateToColumnWidth() {
        AiTaskLog patch = new AiTaskLog();
        patch.setBlockedFields("X".repeat(BLOCKED_FIELDS_COL_MAX + 40));
        patch.setErrorDetail("Y".repeat(AiTaskLedger.ERROR_DETAIL_MAX + 40));

        assertTrue(ledger.update(9L, patch));

        assertEquals(BLOCKED_FIELDS_COL_MAX, patch.getBlockedFields().length());
        assertEquals(AiTaskLedger.ERROR_DETAIL_MAX, patch.getErrorDetail().length());
        assertTrue(patch.getBlockedFields().endsWith("…"));
        assertEquals(9L, patch.getId().longValue());
    }

    /**
     * 被拦截或调用失败时 patch 不带这两列，默认策略下会被整个跳过，
     * 上一轮的草稿还挂在行上，前端就把它当本轮结果交付了
     */
    @Test
    void updateWithoutNewResultMustStillClearLastRound() {
        AiTaskLog patch = new AiTaskLog();
        patch.setStatus(AiTaskLedger.STATUS_FAILED);

        assertTrue(ledger.update(9L, patch));

        UpdateCall call = updateCall();
        assertTrue(call.wrapper().getSqlSet().contains("draft_values="), () -> "实际 SET: " + call.wrapper().getSqlSet());
        assertTrue(call.wrapper().getSqlSet().contains("rationale="), () -> "实际 SET: " + call.wrapper().getSqlSet());
        assertTrue(call.wrapper().getParamNameValuePairs().containsValue(9L));
    }

    /**
     * 本轮有结论时两列由实体自己带出，包装器不能再挂同一列，
     * 否则 MySQL 报 1110「Column specified twice」
     */
    @Test
    void updateWithNewResultMustNotDuplicateThoseColumns() {
        AiTaskLog patch = new AiTaskLog();
        patch.setStatus(AiTaskLedger.STATUS_GENERATED);
        patch.setDraftValues("{\"quoteId\":3}");
        patch.setRationale("交期最短");

        assertTrue(ledger.update(9L, patch));

        String sqlSet = updateCall().wrapper().getSqlSet();
        assertTrue(sqlSet == null || sqlSet.isEmpty());
        // 靠把 patch 置空来实现抹空也能过上一条断言，但那是把调用方的对象改了
        assertEquals("{\"quoteId\":3}", patch.getDraftValues());
        assertEquals("交期最短", patch.getRationale());
    }

    /**
     * 列上挂 FieldStrategy.ALWAYS 会让 updateById 无条件把这两列写进 SET，
     * 于是采纳、跳过这类只改状态的语句一起抹掉上一轮结论，§7 修改率就再也比对不出来了
     */
    @Test
    void entityGeneratedSetMustGuardThoseTwoColumns() {
        String sqlSet = TableInfoHelper.getTableInfo(AiTaskLog.class).getAllSqlSet(true, "et.");
        assertTrue(sqlSet.contains("<if"), "实体 SET 片段未带条件标记，断言方式需要重定：" + sqlSet);
        String unconditional = sqlSet.replaceAll("<if[^>]*>[\\s\\S]*?</if>", "");
        assertFalse(unconditional.contains("draft_values="), () -> "draft_values 被无条件写出: " + unconditional);
        assertFalse(unconditional.contains("rationale="), () -> "rationale 被无条件写出: " + unconditional);
        // 有值时仍要落库，不能被条件标记挡掉（策略写成 NEVER 会让列整个消失，负断言就空过了）
        assertTrue(sqlSet.contains("draft_values=#{"));
        assertTrue(sqlSet.contains("rationale=#{"));
    }

    @Test
    void updateWithoutIdMustSkipSqlAndReportFailure() {
        assertFalse(ledger.update(null, new AiTaskLog()));
        verify(aiTaskLogMapper, never()).update(any(), any());
    }

    @Test
    void updateFailureMustReturnFalseInsteadOfThrowing() {
        doThrow(new RuntimeException("Deadlock found when trying to get lock"))
                .when(aiTaskLogMapper).update(any(AiTaskLog.class), any(LambdaUpdateWrapper.class));

        assertFalse(ledger.update(9L, new AiTaskLog()));
    }

    @Test
    void adoptMustGuardGeneratedStatusAndKeepFirstAdopter() {
        stubUpdate(0);

        assertEquals(0, ledger.adopt(ROW_ID, 8L));

        UpdateCall call = updateCall();
        assertEquals(AiTaskLedger.STATUS_ADOPTED, call.patch().getStatus().intValue());
        assertEquals(8L, call.patch().getAdoptedBy().longValue());
        assertNotNull(call.patch().getAdoptedTime());
        assertTrue(call.wrapper().getParamNameValuePairs().containsValue(AiTaskLedger.STATUS_GENERATED));
        assertTrue(call.wrapper().getParamNameValuePairs().containsValue(ROW_ID));
        // 采纳只写 patch 里那几列，不额外挂 SET 片段：上一轮的 rationale 要留着复盘
        assertTrue(call.wrapper().getSqlSet() == null || call.wrapper().getSqlSet().isEmpty());
    }

    @Test
    void adoptWithNullIdMustNotTouchTable() {
        assertEquals(0, ledger.adopt(null, 8L));
        verify(aiTaskLogMapper, never()).update(any(), any());
    }

    @Test
    void invalidateByBizMustRevertAdoptedRowsAndClearAdoption() {
        AiTaskLog adopted = new AiTaskLog();
        adopted.setId(ROW_ID);
        when(aiTaskLogMapper.selectList(any())).thenReturn(List.of(adopted));
        stubUpdate(1);

        assertEquals(1, ledger.invalidateByBiz("inquiry_order", 12L, null, null, "询价已关闭"));

        UpdateCall call = updateCall();
        assertEquals(AiTaskLedger.STATUS_GENERATED, call.patch().getStatus().intValue());
        assertEquals(AiErrorCode.INVALIDATED.name(), call.patch().getErrorMsg());
        assertEquals("询价已关闭", call.patch().getErrorDetail());
        assertNull(call.patch().getAdoptedBy());
        assertTrue(call.wrapper().getSqlSet().contains("adopted_by="));
        assertTrue(call.wrapper().getSqlSet().contains("adopted_time="));
        assertTrue(call.wrapper().getParamNameValuePairs().containsValue(AiTaskLedger.STATUS_ADOPTED));
    }

    /**
     * 撤回报价只能退这家供应商自己的识别草稿：过滤条件少写一个，
     * 就会把总部已经落地的评标采纳一起抹掉，采纳率凭空掉一格
     */
    @Test
    void invalidateFiltersMustBePartOfTheQuery() {
        when(aiTaskLogMapper.selectList(any())).thenReturn(List.of());

        assertEquals(0, ledger.invalidateByBiz("inquiry_order", 12L,
                AiTaskType.QUOTE_OCR.getCode(), 7L, "供应商已撤回报价"));

        ArgumentCaptor<LambdaQueryWrapper<AiTaskLog>> wrapper = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(aiTaskLogMapper).selectList(wrapper.capture());
        String sql = wrapper.getValue().getSqlSegment();
        assertTrue(sql.contains("task_type ="));
        assertTrue(sql.contains("supplier_id ="));
        assertTrue(wrapper.getValue().getParamNameValuePairs().containsValue(AiTaskType.QUOTE_OCR.getCode()));
        assertTrue(wrapper.getValue().getParamNameValuePairs().containsValue(7L));
    }

    @Test
    void invalidateWithoutBizKeyMustNotTouchTable() {
        assertEquals(0, ledger.invalidateByBiz(null, 12L, null, null, "询价已关闭"));
        assertEquals(0, ledger.invalidateByBiz("inquiry_order", null, null, null, "询价已关闭"));
        verify(aiTaskLogMapper, never()).selectList(any());
    }

    @Test
    void invalidateMustSwallowMissingTable() {
        when(aiTaskLogMapper.selectList(any()))
                .thenThrow(new RuntimeException("Table 'gitee_supply_chain.ai_task_log' doesn't exist"));

        assertEquals(0, ledger.invalidateByBiz("inquiry_order", 12L, null, null, "询价已关闭"));
    }

    /** 串联去重与「续写上一轮」都建立在读上：读不到就当作没有，记账表的故障不能挡住业务动作 */
    @Test
    void dedupReadsMustFallBackToNothingOnError() {
        when(aiTaskLogMapper.selectOne(any())).thenThrow(new RuntimeException("Communications link failure"));

        assertNull(ledger.findPending(AiTaskType.PURCHASE_ORDER_DRAFT.getCode(), "purchase_order", 4L));
        assertNull(ledger.findGenerated(AiTaskType.QUOTE_OCR.getCode(), "inquiry_quote", 3L, "admin"));
    }

    /**
     * 同一张工单两端各自起草回复时，读回的必须是本端那一行：不带发起端就会让供应商端顶掉采购员的行，
     * 采购员重开弹窗拿到的是对方口吻的正文。传 null 才表示不限端。
     */
    @Test
    @SuppressWarnings("unchecked")
    void generatedLookupCarriesTheEndThatAsked() {
        when(aiTaskLogMapper.selectOne(any())).thenReturn(null);

        ledger.findGenerated(AiTaskType.ABNORMAL_REPLY.getCode(), "purchase_abnormal", 50L,
                AiEnd.SUPPLIER.getCode());
        ledger.findGenerated(AiTaskType.BID_EVALUATION.getCode(), "inquiry_order", 12L, null);

        ArgumentCaptor<LambdaQueryWrapper<AiTaskLog>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(aiTaskLogMapper, times(2)).selectOne(captor.capture());
        List<LambdaQueryWrapper<AiTaskLog>> wrappers = captor.getAllValues();
        assertTrue(wrappers.get(0).getSqlSegment().contains("end_code"));
        assertTrue(wrappers.get(0).getParamNameValuePairs().containsValue(AiEnd.SUPPLIER.getCode()));
        assertFalse(wrappers.get(1).getSqlSegment().contains("end_code"));
    }

    @Test
    void staleScanMustOnlyCoverChainedPendingRows() {
        when(aiTaskLogMapper.selectList(any())).thenReturn(List.of());

        assertEquals(0, ledger.findStalePending(5).size());

        ArgumentCaptor<LambdaQueryWrapper<AiTaskLog>> wrapper = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(aiTaskLogMapper).selectList(wrapper.capture());
        LambdaQueryWrapper<AiTaskLog> value = wrapper.getValue();
        // eq 的条件值是惰性登记的，不先取一次 SQL 片段就断言不到
        String sql = value.getSqlSegment();
        assertTrue(value.getParamNameValuePairs().containsValue(AiTaskLedger.STATUS_PENDING));
        assertTrue(value.getParamNameValuePairs().containsValue(AiTrigger.CHAINED.code()));
        assertTrue(sql.contains("LIMIT 50"));
    }

    @Test
    void staleScanMustReturnEmptyOnMissingTable() {
        when(aiTaskLogMapper.selectList(any())).thenThrow(new RuntimeException("Table doesn't exist"));

        assertTrue(ledger.findStalePending(5).isEmpty());
    }

    @Test
    void nonPositiveStaleWindowMustStillCutInPast() {
        when(aiTaskLogMapper.selectList(any())).thenReturn(List.of());

        ledger.findStalePending(-30);

        ArgumentCaptor<LambdaQueryWrapper<AiTaskLog>> wrapper = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(aiTaskLogMapper).selectList(wrapper.capture());
        // 时间条件是惰性登记进 paramNameValuePairs 的，不先取一次 SQL 片段就断言不到
        wrapper.getValue().getSqlSegment();
        assertTrue(wrapper.getValue().getParamNameValuePairs().values().stream()
                .filter(LocalDateTime.class::isInstance)
                .map(LocalDateTime.class::cast)
                .allMatch(time -> time.isBefore(LocalDateTime.now())));
    }

    @Test
    void skipMustOnlyTouchPendingRows() {
        stubUpdate(1);

        assertEquals(1, ledger.skip(4L, AiErrorCode.AI_DISABLED, "AI 全局开关已关闭"));

        UpdateCall call = updateCall();
        assertEquals(AiTaskLedger.STATUS_FAILED, call.patch().getStatus().intValue());
        assertEquals(AiErrorCode.AI_DISABLED.name(), call.patch().getErrorMsg());
        assertEquals(0L, call.patch().getDurationMs().longValue());
        assertTrue(call.wrapper().getParamNameValuePairs().containsValue(AiTaskLedger.STATUS_PENDING));
    }

    @Test
    void skipOnAlreadyHandledRowMustReturnZero() {
        stubUpdate(0);
        assertEquals(0, ledger.skip(4L, AiErrorCode.QUEUE_BUSY, "已有生成任务在跑"));
    }

    @Test
    void findMustReturnNullInsteadOfThrowingWhenTableMissing() {
        when(aiTaskLogMapper.selectById(ROW_ID))
                .thenThrow(new RuntimeException("Table 'gitee_supply_chain.ai_task_log' doesn't exist"));

        assertNull(ledger.find(ROW_ID));
        assertNull(ledger.find(null));
    }

    @Test
    void digestMustBeStableThirtyTwoChars() {
        String first = ledger.digest("{\"qty\":10}");
        assertNotNull(first);
        assertEquals(32, first.length());
        assertEquals(first, ledger.digest("{\"qty\":10}"));
        assertNotEquals(first, ledger.digest("{\"qty\":11}"));
        assertNull(ledger.digest(null));
    }

    private void stubUpdate(int affected) {
        when(aiTaskLogMapper.update(any(AiTaskLog.class), any(LambdaUpdateWrapper.class))).thenReturn(affected);
    }

    @SuppressWarnings("unchecked")
    private UpdateCall updateCall() {
        ArgumentCaptor<AiTaskLog> patch = ArgumentCaptor.forClass(AiTaskLog.class);
        ArgumentCaptor<LambdaUpdateWrapper<AiTaskLog>> wrapper = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(aiTaskLogMapper).update(patch.capture(), wrapper.capture());
        LambdaUpdateWrapper<AiTaskLog> value = wrapper.getValue();
        // eq 的条件值是惰性登记进 paramNameValuePairs 的，不先取一次 SQL 片段就断言不到
        return new UpdateCall(patch.getValue(), value, value.getSqlSegment());
    }

    private record UpdateCall(AiTaskLog patch, LambdaUpdateWrapper<AiTaskLog> wrapper, String sqlSegment) {
    }
}
