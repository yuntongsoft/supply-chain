package com.supplychain.module.purchase.service;

import com.supplychain.module.purchase.dto.ReplenishmentGenerateResultDTO;

/**
 * 补货建议生成。规则行始终产出，模型只补依据；生成与采纳回写都落在这个模块，
 * 不另起 AI 业务模块。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
public interface ReplenishmentService {

    /**
     * 管理端手动生成，与每日定时任务共用同一把锁；锁被占用时直接报「正在生成」。
     */
    ReplenishmentGenerateResultDTO generate();
}
