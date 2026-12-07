package com.supplychain.common.ai;

import lombok.Getter;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * AI 环节注册表：能力位、数据分级上限、字段白名单与端可见性都在这里登记，
 * 登记口径与 ai-integration-plan §3.1 的三项语义一一对应，改这里就是改契约。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Getter
public enum AiTaskType {

    /** 补货建议：数量来自统计，模型只补依据与结构化引用；依据属 LLM 自由文本，门店端不下发 */
    REPLENISHMENT("replenishment", "补货建议", true, false, true, 1, Risk.MEDIUM,
            ends(AiEnd.ADMIN, AiEnd.STORE),
            fields("storeCode", "lookbackDays", "rows", "productCode", "productName",
                    "specification", "unit", "netDemandQty", "avgDailyQty", "availableQty",
                    "pendingRecvQty", "leadDays", "safetyQty", "suggestedQty"),
            fields(),
            fields("storeCode", "rows")),

    /** 审批风险摘要：即用即失，不落草稿行 */
    APPROVAL_RISK("approval_risk", "审批风险摘要", true, false, false, 1, Risk.LOW,
            ends(AiEnd.ADMIN),
            fields("orderKey", "itemCount", "totalQty", "historyAvgQty", "duplicateFlag",
                    "stockCoverageDays", "urgencyLevel", "rows", "productCode", "quantity", "historyQty"),
            fields(),
            fields("orderKey")),

    /** 询价供应商名单：纯规则，模型不参与，因此不允许在本环节开 LLM 开关 */
    SUPPLIER_SHORTLIST("supplier_shortlist", "询价供应商名单", false, false, false, 1, Risk.LOW,
            ends(AiEnd.ADMIN), fields(), fields(), fields()),

    /** 门店分配：纯规则，沿用现有自动分配口径 */
    STORE_ALLOCATION("store_allocation", "门店分配建议", false, false, false, 1, Risk.LOW,
            ends(AiEnd.ADMIN), fields(), fields(), fields()),

    /** 报价识别：单价随重编码后的附件以像素出境，不走字段白名单，但发云端要求模型放开到 S2；
     *  表格通道由 POI 本地读出，价格不出境也不外呼。必需字段只看 payload 顶层，识别按整单发起，
     *  itemKey 在 rows 里逐行携带，因此不落进 required */
    QUOTE_OCR("quote_ocr", "报价识别", true, true, true, 2, Risk.MEDIUM,
            ends(AiEnd.SUPPLIER),
            fields("inquiryKey", "itemKey", "rows", "productCode", "productName",
                    "specification", "unit"),
            fields(),
            fields("inquiryKey", "rows")),

    /** 报价表头映射：POI 读得出单元格但对不齐列名时，只把表头行送模型认列。
     *  上送里没有单价与数量这些值，因此比 quote_ocr 低一档，云端模型不必放开到 S2；
     *  登记成独立环节而不是并入 quote_ocr，是为了让「一次表头映射」在调用记录里能单独看出来 */
    QUOTE_SHEET_MAPPING("quote_sheet_mapping", "报价表头映射", true, false, true, 1, Risk.LOW,
            ends(AiEnd.SUPPLIER),
            fields("headerSample", "targetColumns"),
            fields(),
            fields("headerSample", "targetColumns")),

    /** 评标建议：定标属高风险，前端必须走差异确认，不给一键全部采纳；供应商名出境前先匿名化成「供应商#N」；
     *  必需字段只看 payload 顶层，评标按整单发起，itemKey 在 rows 里逐行携带，因此不落进 required */
    BID_EVALUATION("bid_evaluation", "评标建议", true, false, true, 2, Risk.HIGH,
            ends(AiEnd.ADMIN),
            fields("inquiryKey", "itemKey", "rows", "supplierIndex", "supplierName", "supplyQuantity",
                    "leadDays", "deliveryMode", "warrantyDays", "priceIndex", "winRate", "performanceScore"),
            fields("winRate", "performanceScore"),
            fields("inquiryKey", "rows")),

    /** 采购单草稿预填：单价与毛利一律不进 payload，只引用既有行；
     *  必需字段只看 payload 顶层，草稿按整单发起，quoteItemKey 在 rows 里逐行携带，因此不落进 required */
    PURCHASE_ORDER_DRAFT("purchase_order_draft", "采购单草稿", true, false, true, 2, Risk.HIGH,
            ends(AiEnd.ADMIN),
            fields("quoteItemKey", "rows", "productCode", "productName", "specification", "unit",
                    "suggestedQuantity", "storeAllocation", "supplierIndex", "storeCode", "quantity"),
            fields("storeAllocation"),
            fields("rows")),

    /** 履约异常处理与回复草稿：收件人姓名与手机号不上送 */
    ABNORMAL_REPLY("abnormal_reply", "异常处理草稿", true, false, false, 1, Risk.LOW,
            ends(AiEnd.ADMIN, AiEnd.SUPPLIER),
            fields("abnormalKey", "abnormalType", "abnormalDesc", "orderKey", "itemCount",
                    "handleMethodOptions"),
            fields(),
            fields("abnormalKey")),

    RECEIPT_PREFILL("receipt_prefill", "收货预填", true, false, false, 1, Risk.LOW,
            ends(AiEnd.STORE),
            fields("orderKey", "rows", "productCode", "productName", "specification", "unit",
                    "expectedQty"),
            fields(),
            fields("orderKey")),

    /** 盘点差异提示：纯规则 */
    STOCKTAKE_HINT("stocktake_hint", "盘点差异提示", false, false, false, 1, Risk.LOW,
            ends(AiEnd.STORE), fields(), fields(), fields()),

    /** 销售导入表头映射：表头样本送模型前已剔除顾客与会员列 */
    SALES_IMPORT_MAPPING("sales_import_mapping", "销售导入映射", true, false, true, 1, Risk.LOW,
            ends(AiEnd.ADMIN),
            fields("headerSample", "targetColumns", "productCodeSample", "productNameSample"),
            fields(),
            fields("headerSample", "targetColumns")),

    /** 报表语义层问答：模型只产出受控查询描述，绝不产出 SQL */
    REPORT_QA("report_qa", "报表问答", true, false, true, 1, Risk.MEDIUM,
            ends(AiEnd.ADMIN),
            fields("question", "metricCodes", "dimensionCodes", "dateRange", "storeScope", "start", "end"),
            fields(),
            fields("question", "metricCodes")),

    /** 周报摘要：云端场景金额先区间化 */
    WEEKLY_SUMMARY("weekly_summary", "周报摘要", true, false, false, 1, Risk.LOW,
            ends(AiEnd.ADMIN),
            fields("weekRange", "purchaseAmountBand", "salesAmountBand", "grossMarginBand",
                    "inventoryTurnsBand", "abnormalCount"),
            fields(),
            fields("weekRange"));

    /** 落 ai_task_log.task_type，同时是提示词文件名 */
    private final String code;
    private final String label;

    /** 本环节是否会调用大模型；false 的环节写进 ai_llm_disabled_tasks 时保存要被拒 */
    private final boolean llmUsable;

    /** 需要视觉能力，选模型时硬性要求 capability 含 vision */
    private final boolean requireVision;

    /** 需要结构化草稿，选模型时要求 supports_json_mode=1，解析失败即 BAD_JSON 而不截花括号 */
    private final boolean requireJson;

    /** 本环节声明的最高数据分级（1 内部 / 2 商业敏感） */
    private final int dataLevel;

    private final Risk risk;

    /** 端可见性，entrances 窄接口按此下发 */
    private final Set<AiEnd> ends;

    /** 出境字段白名单，名单外的键一律剔除并记进 blocked_fields */
    private final Set<String> payloadFields;

    /** 白名单里属于 S2 的字段，模型 sensitivity_level 不足时整列剔除 */
    private final Set<String> sensitiveFields;

    /** 缺失即视为「拿不到必需输入」的字段，此时一律不外呼 */
    private final Set<String> requiredFields;

    AiTaskType(String code, String label, boolean llmUsable, boolean requireVision, boolean requireJson,
               int dataLevel, Risk risk, Set<AiEnd> ends, Set<String> payloadFields,
               Set<String> sensitiveFields, Set<String> requiredFields) {
        this.code = code;
        this.label = label;
        this.llmUsable = llmUsable;
        this.requireVision = requireVision;
        this.requireJson = requireJson;
        this.dataLevel = dataLevel;
        this.risk = risk;
        this.ends = ends;
        this.payloadFields = payloadFields;
        this.sensitiveFields = sensitiveFields;
        this.requiredFields = requiredFields;
    }

    /** 环节标识即界面与串联投递用的 key，未登记的一律拒发，禁止为未知环节发起外呼 */
    public static AiTaskType of(String code) {
        for (AiTaskType type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        return null;
    }

    /** 按声明顺序保存，entrances 下发与页面展示都跟着枚举里的书写顺序 */
    @SafeVarargs
    private static Set<AiEnd> ends(AiEnd... values) {
        Set<AiEnd> set = new LinkedHashSet<>();
        Collections.addAll(set, values);
        return Collections.unmodifiableSet(set);
    }

    private static Set<String> fields(String... names) {
        Set<String> set = new LinkedHashSet<>();
        Collections.addAll(set, names);
        return Collections.unmodifiableSet(set);
    }

    /**
     * 环节风险位：高风险环节前端必须逐字段确认
     */
    public enum Risk {
        LOW, MEDIUM, HIGH
    }
}
