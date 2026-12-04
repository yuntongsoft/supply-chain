package com.supplychain.common.ai;

import com.supplychain.common.config.AiProperties;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.system.mapper.AiTaskLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * ai_task_log 保留期清理。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiTaskLogRetention {

    private final AiTaskLogMapper aiTaskLogMapper;
    private final AiProperties properties;
    private final DistributedLock distributedLock;

    @Scheduled(cron = "0 30 3 * * ?")
    public void purgeDaily() {
        distributedLock.tryExecuteWithLock("purgeAiTaskLog", this::purge);
    }

    /**
     * 物理删除而不是逻辑删除：这张表只有摘要与结构化引用，留久了没有消费方，
     * 而软删的残留行仍会参与重新生成的查重，等于让过期审计影响新草稿。
     * 迁移未执行的库直接吞掉，清理失败不能影响业务。
     */
    int purge() {
        int days = Math.max(1, properties.getLogRetentionDays());
        try {
            int rows = aiTaskLogMapper.deleteBefore(LocalDateTime.now().minusDays(days));
            if (rows > 0) {
                log.info("[AI记账] 清理 {} 天前的调用审计 {} 行", days, rows);
            }
            return rows;
        } catch (Exception e) {
            log.warn("[AI记账] 审计清理未完成，下次再试: {}", e.getMessage());
            return 0;
        }
    }
}
