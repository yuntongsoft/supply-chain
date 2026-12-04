package com.supplychain.module.system.service;

import com.supplychain.common.ai.AiEnd;
import com.supplychain.module.system.dto.AiEntranceDTO;
import com.supplychain.module.system.dto.AiSettingsDTO;
import com.supplychain.module.system.vo.AiSettingsSaveVO;

/**
 * AI 状态查询：管理端配置页与三端入口窄接口共用同一判定
 *
 * @author supply-chain
 * @since 2026-12-04
 */
public interface AiSettingsService {

    /**
     * 管理端「AI 模型管理」页的总闸状态、默认模型摘要与环节清单
     */
    AiSettingsDTO settings();

    /**
     * 保存两个开关键，返回保存后的状态供页面直接回显（含失败回退要比对的原值）
     */
    AiSettingsDTO saveSettings(AiSettingsSaveVO vo);

    /**
     * 指定端可见的 AI 入口清单，只回答显不显示、可不可用
     */
    AiEntranceDTO entrances(AiEnd end);
}
