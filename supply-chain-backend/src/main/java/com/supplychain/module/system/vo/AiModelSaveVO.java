package com.supplychain.module.system.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * AI 模型新增/编辑入参
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Data
@Schema(description = "AI 模型保存入参")
public class AiModelSaveVO {

    @Schema(description = "模型ID，新增不传")
    private Long id;

    @NotBlank(message = "模型显示名不能为空")
    @Size(max = 100, message = "模型显示名不能超过 100 字")
    @Schema(description = "展示名")
    private String modelName;

    @Size(max = 50, message = "接入实现不能超过 50 字")
    @Schema(description = "接入实现：openaiCompatible/ollama/其他 OpenAI 兼容")
    private String provider;

    @NotNull(message = "请选择接入类型")
    @Min(value = 0, message = "接入类型只能是 0-本地/内网、1-国内云、2-海外云")
    @Max(value = 2, message = "接入类型只能是 0-本地/内网、1-国内云、2-海外云")
    @Schema(description = "接入类型：0-本地/内网 1-国内云 2-海外云")
    private Integer endpointType;

    @NotBlank(message = "模型地址不能为空")
    @Size(max = 300, message = "模型地址不能超过 300 字")
    @Schema(description = "基址，保存时剥离端点后缀与尾斜杠")
    private String baseUrl;

    /** 明文密钥只在内存里过一遍即加密落库；空值表示不变更，任何接口都不回显 */
    @Size(max = 500, message = "密钥长度超出上限")
    @Schema(description = "模型密钥，留空表示不变更")
    private String apiKey;

    @NotBlank(message = "模型标识不能为空")
    @Size(max = 100, message = "模型标识不能超过 100 字")
    @Schema(description = "传给接口的实际模型标识")
    private String modelId;

    @Size(max = 50, message = "能力位不能超过 50 字")
    @Schema(description = "能力位，逗号分隔：chat、vision")
    private String capability;

    /** 连通测试能探就以探测为准；上游不认 response_format 但确实出合法 JSON 的端点，只有这里能声明 */
    @Min(value = 0, message = "JSON 输出只能是 0-不支持 或 1-支持")
    @Max(value = 1, message = "JSON 输出只能是 0-不支持 或 1-支持")
    @Schema(description = "是否支持 JSON 输出：0-否 1-是，留空表示不变更")
    private Integer supportsJsonMode;

    /** 新增一律从 S1 起，放开到 S2 必须是保存之后的另一次编辑 */
    @Min(value = 1, message = "数据分级只能是 1-内部 或 2-商业敏感")
    @Max(value = 2, message = "数据分级只能是 1-内部 或 2-商业敏感")
    @Schema(description = "允许上送的最高数据分级")
    private Integer sensitivityLevel;

    @Min(value = 1, message = "max_tokens 至少为 1")
    @Max(value = 200000, message = "max_tokens 超出上限")
    @Schema(description = "单次回复长度上限")
    private Integer maxTokens;

    @Min(value = 0, message = "超时不能为负数")
    @Max(value = 600000, message = "超时不能超过 10 分钟")
    @Schema(description = "单次请求超时，0 表示沿用全局默认")
    private Integer timeoutMs;

    @DecimalMin(value = "0", message = "temperature 取值在 0 到 2 之间")
    @DecimalMax(value = "2", message = "temperature 取值在 0 到 2 之间")
    @Schema(description = "采样温度")
    private BigDecimal temperature;

    @Min(value = 0, message = "优先级不能为负数")
    @Max(value = 9999, message = "优先级不能超过 9999")
    @Schema(description = "同能力下的选用顺序，越小越先")
    private Integer priority;

    @Schema(description = "状态：0-启用 1-停用")
    private String status;

    @Schema(description = "是否默认模型：0-否 1-是")
    private Integer isDefault;

    @Size(max = 500, message = "备注不能超过 500 字")
    @Schema(description = "备注")
    private String remark;
}
