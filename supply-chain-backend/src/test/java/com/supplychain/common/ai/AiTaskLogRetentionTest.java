package com.supplychain.common.ai;

import com.supplychain.common.config.AiProperties;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.system.mapper.AiTaskLogMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 保留期清理要守的三件事：窗口按配置算、抢不到锁不动数据、库没迁移也不能把调度线程带崩。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
class AiTaskLogRetentionTest {

    private AiTaskLogMapper mapper;
    private AiProperties properties;
    private DistributedLock distributedLock;
    private AiTaskLogRetention retention;

    @BeforeEach
    void setUp() {
        mapper = mock(AiTaskLogMapper.class);
        properties = new AiProperties();
        distributedLock = mock(DistributedLock.class);
        lenient().when(distributedLock.tryExecuteWithLock(anyString(), any(Runnable.class)))
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return true;
                });
        retention = new AiTaskLogRetention(mapper, properties, distributedLock);
    }

    @Test
    void purgeMustCutAtConfiguredWindowAndReportDeletedRows() {
        properties.setLogRetentionDays(30);
        AtomicReference<LocalDateTime> cutoff = new AtomicReference<>();
        when(mapper.deleteBefore(any())).thenAnswer(invocation -> {
            cutoff.set(invocation.getArgument(0));
            return 7;
        });

        assertEquals(7, retention.purge());
        assertTrue(cutoff.get().isBefore(LocalDateTime.now().minusDays(29)),
                "清理窗口按 ai.log-retention-days 计算，30 天不能算成 29 天以内");
    }

    @Test
    void nonPositiveRetentionMustFallBackToOneDayInsteadOfWipingToday() {
        properties.setLogRetentionDays(0);
        AtomicReference<LocalDateTime> cutoff = new AtomicReference<>();
        when(mapper.deleteBefore(any())).thenAnswer(invocation -> {
            cutoff.set(invocation.getArgument(0));
            return 0;
        });

        retention.purge();
        LocalDateTime now = LocalDateTime.now();
        assertTrue(cutoff.get().isBefore(now.minusHours(23)),
                "配置写成 0 或负数时按 1 天兜底，不能把当天的审计一起删掉");
        assertTrue(cutoff.get().isAfter(now.minusDays(2)), "兜底是 1 天而不是把保留期拉长");
    }

    @Test
    void scheduleMustRunInsideTheLock() {
        when(mapper.deleteBefore(any())).thenReturn(3);

        retention.purgeDaily();

        verify(distributedLock).tryExecuteWithLock(eq("purgeAiTaskLog"), any(Runnable.class));
        verify(mapper).deleteBefore(any());
    }

    @Test
    void busyLockMustSkipWithoutTouchingRows() {
        when(distributedLock.tryExecuteWithLock(anyString(), any(Runnable.class))).thenReturn(false);

        retention.purgeDaily();

        verify(mapper, never()).deleteBefore(any());
    }

    @Test
    void missingTableMustNotBreakTheSchedule() {
        when(mapper.deleteBefore(any())).thenThrow(new RuntimeException("Table 'gitee_supply_chain.ai_task_log' doesn't exist"));
        assertEquals(0, retention.purge(), "迁移未执行时清理静默跳过，不能把调度线程带崩");
    }
}
