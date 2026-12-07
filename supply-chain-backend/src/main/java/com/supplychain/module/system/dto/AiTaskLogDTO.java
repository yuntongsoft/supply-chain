package com.supplychain.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 调用记录出参。业务单号、门店与供应商名是顺着 biz_id/store_id/supplier_id 回查出来的，
 * 审计表本身只存 ID——这里不能出现第二份真相。
 *
 * @author supply-chain
 * @since 2026-12-06
 */
@Data
@Schema(description = "AI 调用记录")
public class AiTaskLogDTO {

    @Schema(description = "记录 ID")
    private Long id;

    @Schema(description = "环节标识")
    private String taskType;

    /** 取自 AiTaskType.label，不在前端硬编码环节名 */
    @Schema(description = "环节名称")
    private String taskLabel;

    @Schema(description = "业务对象类型")
    private String bizType;

    @Schema(description = "业务对象 ID")
    private Long bizId;

    /** 询价单号/采购单号/要货单号，单据已物理删除时为空 */
    @Schema(description = "业务单号")
    private String bizNo;

    @Schema(description = "门店 ID")
    private Long storeId;

    @Schema(description = "门店名称")
    private String storeName;

    @Schema(description = "供应商 ID")
    private Long supplierId;

    @Schema(description = "供应商名称")
    private String supplierName;

    @Schema(description = "发起端：admin/store/supplier")
    private String endCode;

    @Schema(description = "本次声明的数据分级")
    private Integer needLevel;

    @Schema(description = "模型 ID")
    private Long modelId;

    /** 当时的模型显示名快照，模型改名或删行后这一行仍读得懂 */
    @Schema(description = "模型名称")
    private String model;

    @Schema(description = "提示词版本")
    private String promptVersion;

    @Schema(description = "脱敏器版本")
    private String sanitizerVersion;

    @Schema(description = "触发方式：0-手动点击 1-定时批量 2-上游串联")
    private Integer triggerType;

    @Schema(description = "状态：0-待执行/生成中 1-已生成 2-已采纳 3-已忽略 4-失败或跳过")
    private Integer status;

    @Schema(description = "置信度")
    private BigDecimal confidence;

    /** 未调用模型的行是 0，不能把本地判断耗时读成调用延迟 */
    @Schema(description = "耗时毫秒")
    private Long durationMs;

    @Schema(description = "上送字符数")
    private Integer promptChars;

    @Schema(description = "回复字符数")
    private Integer replyChars;

    @Schema(description = "输入 token")
    private Integer tokenInput;

    @Schema(description = "输出 token")
    private Integer tokenOutput;

    @Schema(description = "打码字符数")
    private Integer maskedChars;

    /** FIELD:/LEVEL:/SCAN: 前缀串，说明哪些键被剔掉了 */
    @Schema(description = "被剔除的字段留痕")
    private String blockedFields;

    @Schema(description = "结论码，AiErrorCode 枚举名")
    private String errorMsg;

    @Schema(description = "给人看的结论句")
    private String errorDetail;

    /** 结构化引用（推荐行、门店与数量），修改率就是拿它与业务既成事实回查比对 */
    @Schema(description = "草稿结构化引用")
    private String draftValues;

    /** 只在管理端下发，门店端与供应商端的出参类没有这一字段 */
    @Schema(description = "模型依据文本")
    private String rationale;

    @Schema(description = "采纳人 ID")
    private Long adoptedBy;

    @Schema(description = "采纳人姓名")
    private String adoptedName;

    @Schema(description = "采纳时间")
    private LocalDateTime adoptedTime;

    @Schema(description = "调用时间")
    private LocalDateTime createTime;
}
