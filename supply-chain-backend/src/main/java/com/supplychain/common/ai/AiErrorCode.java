package com.supplychain.common.ai;

import lombok.Getter;

/**
 * AI 调用错误码，落 ai_task_log.error_msg，前端按码给文案
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Getter
public enum AiErrorCode {

    /** 总闸关闭或本环节关了 LLM：不调用模型、不新建行，串联已挂的 pending 行按本码标为跳过 */
    AI_DISABLED("AI 未开启或该环节已关闭模型调用", false),

    /** 没有满足能力与分级要求的启用模型 */
    NO_MODEL("没有可用的 AI 模型，请到系统管理-AI 模型中添加", false),

    /** 出网前复扫命中 S3，或任务声明分级高于登记分级 */
    SENSITIVE_BLOCKED("数据含敏感字段，已阻止外发", false),

    /** 判定所需的输入缺失（门店归属、询价单、供应商范围），宁可不出建议也不按最宽范围放行 */
    MISSING_INPUT("缺少本次判定所需的输入，未调用模型", false),

    /** 模型回复里再次出现 S3 串：整条丢弃，不做打码后交付 */
    INBOUND_BLOCKED("模型回复含敏感内容，本次结果已丢弃", false),

    /** 模型只给了数字没给依据：人无法核对的建议不交付，避免拉低采纳率 */
    NO_RATIONALE("模型未给出依据，本次建议不交付", false),

    /** 依据文本没通过交付判据（超位宽 / 声称动作已完成 / 数字无法指认）：结构化值照常交付，说明位换成固定句子 */
    TEXT_UNVERIFIED("模型依据未通过复核，本次只交付结构化结果", false),

    TIMEOUT("模型响应超时", true),
    CONN_ERROR("无法连接模型服务", true),
    UPSTREAM_5XX("模型服务异常", true),
    RATE_LIMITED("模型调用频率或额度耗尽", true),
    UPSTREAM_4XX("模型请求被拒绝", false),
    UPSTREAM_AUTH("模型密钥无效或未开通该型号", false),
    BAD_JSON("模型返回内容无法解析", false),
    TOKEN_LIMIT("模型回复上限不够，正文被截断或为空", false),

    /** aiTaskExecutor 队列满 */
    QUEUE_BUSY("已有生成任务在跑，请稍后再试", false),

    /** 采纳后上游单据被撤销，行退回待采纳；不是失败，只是失效说明 */
    INVALIDATED("上游单据已撤销，建议退回待处置", false),

    /** AI_CREDENTIAL_KEY 缺失或密文无法解密 */
    CREDENTIAL_ERROR("模型密钥不可用，请检查 AI_CREDENTIAL_KEY 配置", false);

    private final String message;

    /** 只有网络与上游类错误允许重试：口径错、被拦截与坏 JSON 重跑也是同样结果 */
    private final boolean retryable;

    AiErrorCode(String message, boolean retryable) {
        this.message = message;
        this.retryable = retryable;
    }
}
