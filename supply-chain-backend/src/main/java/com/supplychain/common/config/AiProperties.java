package com.supplychain.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * AI 接入参数。开关与模型连接信息都在库里（sys_config / ai_model），
 * 这里只留加密口令、超时重试与本地 mock 等进程级参数。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Data
@Component
@ConfigurationProperties(prefix = "ai")
public class AiProperties {

    /** 模型密钥加密口令，来自环境变量 AI_CREDENTIAL_KEY，缺失时拒绝保存与解密 */
    private String credentialKey = "";

    /** 排障开关：开启也只记脱敏后摘要，不记业务原文 */
    private boolean logPayload = false;

    /** 模型未单独配置 timeout_ms 时的默认超时 */
    private int defaultTimeoutMs = 15000;

    /** 网络与上游类错误的重试次数上限，0 表示不重试 */
    private int retry = 1;

    /** 本地开发用：返回固定响应，不产生任何模型调用 */
    private boolean mock = false;

    /** ai_task_log 保留天数 */
    private int logRetentionDays = 180;
}
