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

    /**
     * 采纳效果视图：环节 × 状态 的行数，一次取回整个时间窗，不 join 业务表。
     * 页面上的「生成/采纳/忽略」直接由这组数算出，批量环节另有行级口径覆盖。
     */
    List<Map<String, Object>> countTaskStatus(@Param("start") LocalDateTime start,
                                              @Param("end") LocalDateTime end);

    /**
     * 失败与拦截原因分布：带原因的行的，以及状态为失败却没落原因的行
     */
    List<Map<String, Object>> countReasonByTask(@Param("start") LocalDateTime start,
                                                @Param("end") LocalDateTime end);

    /**
     * 串联产生的行（手动点击以外）的执行情况：状态分布与最早一条待执行的产生时间，
     * 调度只投递不调用模型，卡住的行只能靠这里看见
     */
    List<Map<String, Object>> countChainedStatus(@Param("start") LocalDateTime start,
                                                 @Param("end") LocalDateTime end);

    /**
     * 已采纳行样本，交给各环节探针回查既成事实。
     * 只取比对要用的列并限量：一环节几行草稿时全表读回来说不上快，draft_values 还可能很长。
     */
    List<AiTaskLog> selectAdoptedSample(@Param("taskType") String taskType,
                                        @Param("start") LocalDateTime start,
                                        @Param("end") LocalDateTime end,
                                        @Param("limit") int limit);
}
