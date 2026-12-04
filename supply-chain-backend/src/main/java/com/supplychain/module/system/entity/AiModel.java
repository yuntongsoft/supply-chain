package com.supplychain.module.system.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 模型注册表实体，对应 ai_model 表
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_model")
public class AiModel extends BaseEntity {

    @TableField("model_name")
    private String modelName;

    @TableField("provider")
    private String provider;

    /** 0-本地/内网 1-国内云 2-海外云，决定脱敏默认策略与 base_url 协议校验 */
    @TableField("endpoint_type")
    private Integer endpointType;

    @TableField("base_url")
    private String baseUrl;

    /** AES-GCM 密文，接口只返回掩码 */
    @TableField("api_key_cipher")
    private String apiKeyCipher;

    @TableField("model_id")
    private String modelId;

    /** 逗号分隔能力位：chat、vision */
    @TableField("capability")
    private String capability;

    /** 0-否 1-是，由连通测试探测 */
    @TableField("supports_json_mode")
    private Integer supportsJsonMode;

    /** 该模型允许上送的最高数据分级，新增一律从 1 起 */
    @TableField("sensitivity_level")
    private Integer sensitivityLevel;

    @TableField("max_tokens")
    private Integer maxTokens;

    /** 0 表示沿用 ai.default-timeout-ms */
    @TableField("timeout_ms")
    private Integer timeoutMs;

    @TableField("temperature")
    private BigDecimal temperature;

    @TableField("priority")
    private Integer priority;

    /** 0-启用 1-停用，沿用配置类表约定 */
    @TableField("status")
    private String status;

    /** 0-否 1-是，文本与视觉各只有一个默认 */
    @TableField("is_default")
    private Integer isDefault;

    /** 0-未测试 1-通过 2-失败 */
    @TableField("last_test_status")
    private Integer lastTestStatus;

    @TableField("last_test_time")
    private LocalDateTime lastTestTime;

    /** 结论句按 §6.1 归一并先替换密钥后入库，列表页直接渲染这一列 */
    @TableField(value = "last_test_msg", updateStrategy = FieldStrategy.ALWAYS)
    private String lastTestMsg;

    @TableField("remark")
    private String remark;
}
