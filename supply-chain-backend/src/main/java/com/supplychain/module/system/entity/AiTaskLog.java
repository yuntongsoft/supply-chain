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
 * AI 调用审计实体，对应 ai_task_log 表。
 * 默认只存摘要、字符数与计数，不存业务表原文；draft_values 只装结构化引用。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_task_log")
public class AiTaskLog extends BaseEntity {

    @TableField("task_type")
    private String taskType;

    @TableField("biz_type")
    private String bizType;

    @TableField("biz_id")
    private Long bizId;

    @TableField("store_id")
    private Long storeId;

    @TableField("supplier_id")
    private Long supplierId;

    /** 发起端：admin/store/supplier，入站隐词与审计都要用它 */
    @TableField("end_code")
    private String endCode;

    /** 本次声明的数据分级 */
    @TableField("need_level")
    private Integer needLevel;

    @TableField("model_id")
    private Long modelId;

    /** 当时的模型显示名快照，改名或删行后历史仍可读 */
    @TableField("model")
    private String model;

    @TableField("prompt_version")
    private String promptVersion;

    @TableField("sanitizer_version")
    private String sanitizerVersion;

    /** 0-手动点击 1-定时批量 2-上游串联 */
    @TableField("trigger_type")
    private Integer triggerType;

    /** 0-待执行/生成中 1-已生成 2-已采纳 3-已忽略 4-失败或跳过 */
    @TableField("status")
    private Integer status;

    @TableField("confidence")
    private BigDecimal confidence;

    @TableField("input_digest")
    private String inputDigest;

    @TableField("payload_digest")
    private String payloadDigest;

    @TableField("masked_chars")
    private Integer maskedChars;

    @TableField("blocked_fields")
    private String blockedFields;

    @TableField("prompt_chars")
    private Integer promptChars;

    @TableField("reply_chars")
    private Integer replyChars;

    /** 未外呼的行记 0，不能把本地判断耗时算成调用延迟 */
    @TableField("duration_ms")
    private Long durationMs;

    @TableField("token_input")
    private Integer tokenInput;

    @TableField("token_output")
    private Integer tokenOutput;

    @TableField("adopted_by")
    private Long adoptedBy;

    @TableField("adopted_time")
    private LocalDateTime adoptedTime;

    /** AiErrorCode 枚举名，固定值域供指标分组 */
    @TableField("error_msg")
    private String errorMsg;

    /** 给人看的那句结论，写入前按列宽截断 */
    @TableField("error_detail")
    private String errorDetail;

    /** 结构化引用（推荐的 quote_id、明细键、门店 ID 与数量、建议量），不复制金额与自由文本 */
    @TableField(value = "draft_values", updateStrategy = FieldStrategy.ALWAYS)
    private String draftValues;

    /** 模型依据文本，过完入站过滤才写，仅管理端下发 */
    @TableField(value = "rationale", updateStrategy = FieldStrategy.ALWAYS)
    private String rationale;
}
