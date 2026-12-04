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

    @Test
    void updateWithoutIdMustSkipSqlAndReportFailure() {
        assertFalse(ledger.update(null, new AiTaskLog()));
        verify(aiTaskLogMapper, never()).updateById(any(AiTaskLog.class));
    }

    @Test
    void updateFailureMustReturnFalseInsteadOfThrowing() {
        doThrow(new RuntimeException("Deadlock found when trying to get lock"))
                .when(aiTaskLogMapper).updateById(any(AiTaskLog.class));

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
        // 采纳只改状态与采纳人，不得顺手清空上一轮的 rationale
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

    @Test
    void findPendingMustFallBackToNoDuplicateOnError() {
        when(aiTaskLogMapper.selectOne(any())).thenThrow(new RuntimeException("Communications link failure"));

        assertNull(ledger.findPending(AiTaskType.PURCHASE_ORDER_DRAFT.getCode(), "purchase_order", 4L));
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
    void findGeneratedMustFallBackToNewRowOnError() {
        when(aiTaskLogMapper.selectOne(any())).thenThrow(new RuntimeException("Table doesn't exist"));

        assertNull(ledger.findGenerated(AiTaskType.QUOTE_OCR.getCode(), "inquiry_quote", 3L));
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
