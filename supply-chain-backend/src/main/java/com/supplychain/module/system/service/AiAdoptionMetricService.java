package com.supplychain.module.system.service;

import com.supplychain.module.system.dto.AiAdoptionMetricDTO;
import com.supplychain.module.system.vo.AiAdoptionMetricQueryVO;

/**
 * AI 采纳效果与安全审计统计，plan §7 三个指标的唯一口径入口。
 * 调用记录页只回答「这一条发生了什么」，本服务回答「这个环节有没有人用、改了多少」，
 * 两处各算各的分母迟早会给出两个不同的采纳率。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
public interface AiAdoptionMetricService {

    AiAdoptionMetricDTO metrics(AiAdoptionMetricQueryVO query);
}
