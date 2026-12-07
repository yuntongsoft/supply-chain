package com.supplychain.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 环节状态：管理端配置页与三端 entrances 共用同一条判定结果
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "AI 环节状态")
public class AiTaskStateDTO {

    /** 环节标识，前端只认这个 key，不接受接口路径或权限码当 key */
    @Schema(description = "环节标识")
    private String code;

    @Schema(description = "环节名称")
    private String label;

    /** 本环节是否会调用大模型：false 表示纯规则产出，不受总闸约束 */
    @Schema(description = "是否会调用大模型")
    private Boolean llmUsable;

    /** AiReadiness.Code 名，前端按码给文案，不解析 message */
    @Schema(description = "状态码：READY/RULE_ONLY/AI_DISABLED/TASK_DISABLED/NO_MODEL/CREDENTIAL")
    private String reason;

    @Schema(description = "状态说明")
    private String message;

    /** 是否可出 AI 建议：与 enabled 分开，开启但没配模型时是 false */
    @Schema(description = "本环节是否可用")
    private Boolean ready;

    /**
     * AiTaskType.Risk 名：高风险环节（定标、采购价）前端要走强制差异确认，不给一键全部采纳。
     * 随 entrances 下发而不是只放在挂 system:ai:view 的配置接口里——没配置权限的采购员同样要能判定，
     * 否则前端只能硬编码一份风险等级当第二真相。
     */
    @Schema(description = "环节风险位：LOW/MEDIUM/HIGH")
    private String riskLevel;
}
