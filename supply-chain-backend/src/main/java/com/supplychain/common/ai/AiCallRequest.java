package com.supplychain.common.ai;

import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 一次 AI 起草请求。业务层只组装结构化 payload 与业务范围，不接触 HTTP 与密钥。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Data
@Builder
public class AiCallRequest {

    private AiTaskType task;

    /** 发起端，决定入站隐词与本端可见环节 */
    private AiEnd end;

    /** 业务单据类型，如 inquiry_order、purchase_request */
    private String bizType;

    private Long bizId;

    private Long storeId;

    private Long supplierId;

    /** 见 {@link AiTrigger} */
    private Integer triggerType;

    /** 调用侧声明的数据分级，高于环节登记上限即拒发，写错按缺陷报错而不是降级放行 */
    private Integer declaredLevel;

    /** 待脱敏的宽字段，白名单外的键在 AiDataSanitizer 里被剔除并留痕 */
    private Map<String, Object> payload;

    /** 业务层拼装的任务描述，与系统提示词一起进 messages */
    private String userPrompt;

    /**
     * 视觉通道的附件，已由 AiImageSupport 或 AiPdfSupport 卡上限、缩放并重编码成 data URL。
     * 价格以像素形态出境，不进 payload，因此不受字段白名单约束，但受本环节的分级上限与选模过滤约束。
     */
    private List<String> imageDataUrls;

    /** 强类型草稿类里真实存在的键，模型多返回的字段在此丢弃 */
    private Set<String> outputFields;

    /** 该环节专属的「声称动作已完成」短语，通用词表不收领域词，见 {@link AiTextGuard} */
    private List<String> textPhrases;

    /** 串联场景已写入的 status=0 行 ID，执行完更新它而不是新插一行 */
    private Long pendingLogId;

    /** 指定模型（连通测试用），为空时按能力与分级选 */
    private Long modelId;
}
