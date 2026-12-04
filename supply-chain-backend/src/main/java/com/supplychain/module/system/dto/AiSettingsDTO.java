package com.supplychain.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 管理页出参：总闸状态、就绪状态与默认模型摘要。
 * enabled 与 ready 是两个字段，不能合并成一个布尔——已开启但未就绪、已关闭在页面上的处置动作完全不同。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "AI 配置状态")
public class AiSettingsDTO {

    /** sys_config 的 ai_global_enabled 是否为 '1' */
    @Schema(description = "AI 总开关是否开启")
    private Boolean enabled;

    /** AiSwitchGuard.Reason 名：ON/ROW_MISSING/ROW_DISABLED/VALUE_OFF/TABLE_MISSING */
    @Schema(description = "总开关状态码")
    private String switchReason;

    @Schema(description = "总开关状态说明")
    private String switchMessage;

    /** 至少有一个环节可以出 AI 建议 */
    @Schema(description = "AI 是否已就绪")
    private Boolean ready;

    @Schema(description = "未就绪成因")
    private String readyMessage;

    /** AI_CREDENTIAL_KEY 是否可用，口令缺失时保存模型会被拒 */
    @Schema(description = "模型密钥口令是否可用")
    private Boolean credentialReady;

    @Schema(description = "启用的模型数量")
    private Integer enabledModelCount;

    @Schema(description = "默认模型展示名")
    private String defaultModelName;

    @Schema(description = "默认模型的型号标识")
    private String defaultModelId;

    /** 0-本地/内网 1-国内云 2-海外云，管理员要靠它确认这次上送是否出境 */
    @Schema(description = "默认模型接入类型")
    private Integer endpointType;

    @Schema(description = "默认模型允许的最高数据分级")
    private Integer sensitivityLevel;

    @Schema(description = "默认模型是否支持 JSON 输出")
    private Boolean supportsJsonMode;

    /** 0-未测试 1-通过 2-失败，未通过时页面要挡住「开启总闸」 */
    @Schema(description = "默认模型最近连通测试结论")
    private Integer lastTestStatus;

    @Schema(description = "默认模型最近测试时间")
    private LocalDateTime lastTestTime;

    @Schema(description = "默认模型最近测试结论")
    private String lastTestMsg;

    /** ai_llm_disabled_tasks 逗号串里的环节标识 */
    @Schema(description = "已按环节关闭模型调用的清单")
    private List<String> llmDisabledTasks;

    @Schema(description = "各环节状态")
    private List<AiTaskStateDTO> tasks;
}
