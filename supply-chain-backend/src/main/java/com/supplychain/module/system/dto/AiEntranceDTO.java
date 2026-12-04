package com.supplychain.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * AI 入口窄接口出参：只回答「本端这些环节要不要显示 AI 入口与徽标」。
 * 不含模型名、密钥、模型分级上限与调用指标——门店与供应商端拿到这些也没有可用之处，
 * 而接口能被直接调，前端的 v-if 挡不住。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "AI 入口状态")
public class AiEntranceDTO {

    @Schema(description = "发起端：admin/store/supplier")
    private String end;

    @Schema(description = "AI 总开关是否开启")
    private Boolean enabled;

    @Schema(description = "本端是否至少有一个环节可出 AI 建议")
    private Boolean ready;

    /** 全局未就绪时的一句成因，供页面在入口全部隐藏时解释原因 */
    @Schema(description = "整体不可用的成因码")
    private String reason;

    @Schema(description = "本端可见环节及其状态")
    private List<AiTaskStateDTO> tasks;
}
