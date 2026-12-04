package com.supplychain.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 模型出参：密钥密文不出这张表，只有「是否已配置」与固定掩码
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Data
@Schema(description = "AI 模型")
public class AiModelDTO {

    @Schema(description = "模型ID")
    private Long id;

    @Schema(description = "展示名")
    private String modelName;

    @Schema(description = "接入实现")
    private String provider;

    @Schema(description = "接入类型：0-本地/内网 1-国内云 2-海外云")
    private Integer endpointType;

    @Schema(description = "模型基址")
    private String baseUrl;

    @Schema(description = "实际模型标识")
    private String modelId;

    @Schema(description = "能力位，逗号分隔")
    private String capability;

    @Schema(description = "是否支持 JSON 输出（连通测试探测）")
    private Integer supportsJsonMode;

    @Schema(description = "允许上送的最高数据分级")
    private Integer sensitivityLevel;

    @Schema(description = "单次回复长度上限")
    private Integer maxTokens;

    @Schema(description = "单次请求超时")
    private Integer timeoutMs;

    @Schema(description = "采样温度")
    private BigDecimal temperature;

    @Schema(description = "选用顺序")
    private Integer priority;

    @Schema(description = "状态：0-启用 1-停用")
    private String status;

    @Schema(description = "是否默认模型：0-否 1-是")
    private Integer isDefault;

    @Schema(description = "连通测试：0-未测试 1-通过 2-失败")
    private Integer lastTestStatus;

    @Schema(description = "最近测试时间")
    private LocalDateTime lastTestTime;

    @Schema(description = "最近测试结论")
    private String lastTestMsg;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "是否已配置密钥")
    private Boolean hasApiKey;

    /** 固定掩码：密钥只写不回显，长度也不告诉前端，避免多一次猜测空间 */
    @Schema(description = "密钥掩码")
    private String apiKeyMask;
}
