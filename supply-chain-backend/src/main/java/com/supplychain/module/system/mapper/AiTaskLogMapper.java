package com.supplychain.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.module.system.dto.AiTaskLogDTO;
import com.supplychain.module.system.entity.AiTaskLog;
import com.supplychain.module.system.vo.AiTaskLogQueryVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * AI 调用审计 Mapper，写入一律经 common/ai 的 AiTaskLedger
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Mapper
public interface AiTaskLogMapper extends BaseMapper<AiTaskLog> {

    /**
     * 保留期清理绕过逻辑删除：BaseMapper 的 delete 会把 `deleted` 置 1，
     * 残留行仍参与重新生成的查重，只有物理删除才真正缩短这张表。
     */
    @Delete("DELETE FROM ai_task_log WHERE create_time < #{before}")
    int deleteBefore(@Param("before") LocalDateTime before);

    /**
     * 审计页分页：单号与门店/供应商名顺着 ID 回查，Java 侧因此不认识任何业务 Mapper
     */
    List<AiTaskLogDTO> selectLogPage(Page<AiTaskLogDTO> page, @Param("q") AiTaskLogQueryVO query);

    /**
     * 审计页状态分布，与分页共用同一段筛选（不含 status）
     */
    List<Map<String, Object>> countByStatus(@Param("q") AiTaskLogQueryVO query);
}
