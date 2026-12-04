package com.supplychain.module.system.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.util.List;

/**
 * AI 开关保存入参。两个字段落的是 sys_config 的两行，必须一次请求一起写：
 * 分两次调参数接口的话，总闸已开而环节串保存失败，库里就留下半套状态。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Data
@Schema(description = "AI 开关保存")
public class AiSettingsSaveVO {

    @NotNull(message = "AI 总开关取值不能为空")
    @Pattern(regexp = "[01]", message = "AI 总开关取值只能是 0（关闭）或 1（开启）")
    @Schema(description = "总开关：1-开启 0-关闭")
    private String enabled;

    @Schema(description = "关闭模型调用的环节标识，未列出的环节保持调用")
    private List<String> llmDisabledTasks;
}
