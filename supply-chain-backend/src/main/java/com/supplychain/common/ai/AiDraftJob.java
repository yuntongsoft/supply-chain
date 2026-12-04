package com.supplychain.common.ai;

import com.supplychain.module.system.entity.AiTaskLog;

/**
 * 下游草稿的组装者。一个 {@link AiTaskType} 最多一个实现，由
 * {@link AiDraftPipeline} 按环节标识装配。
 * <p>
 * 实现必须是「只凭滞留行就能重建请求」的纯读取：兜底任务在进程重启后跑，
 * 内存里的上下文早没了，能从库里读回来的才算可重放。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
public interface AiDraftJob {

    /**
     * 本实现负责的环节；没有登记的环节不参与串联投递
     */
    AiTaskType task();

    /**
     * 依据滞留行重建一次起草请求（pendingLogId 与 triggerType 由投递方填，实现不要设置）
     *
     * @return null 表示上游单据已关闭、已撤回或输入不再满足，本次按跳过处理
     */
    AiCallRequest request(AiTaskLog pendingRow);
}
