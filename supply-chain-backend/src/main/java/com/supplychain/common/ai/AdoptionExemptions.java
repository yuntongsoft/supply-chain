package com.supplychain.common.ai;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 没有既成事实可比的环节登记表，与探针互斥且必须互补：
 * {@code AiAdoptionProbeCoverageTest} 遍历 {@link AiTaskType} 断言每个环节要么装了探针，
 * 要么出现在这里，两者都没有就让构建变红——否则页面上会出现一个永远空的 0%，
 * 读的人以为建议没人用。
 * <p>
 * 这里的说明句会原样出现在采纳效果视图上，所以只写人看得懂的话，不写表名、列名与枚举名。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
public final class AdoptionExemptions {

    private static final Map<AiTaskType, String> REASONS = build();

    private AdoptionExemptions() {
    }

    public static Map<AiTaskType, String> reasons() {
        return REASONS;
    }

    public static String reasonOf(AiTaskType task) {
        return REASONS.get(task);
    }

    private static Map<AiTaskType, String> build() {
        Map<AiTaskType, String> reasons = new LinkedHashMap<>();
        reasons.put(AiTaskType.APPROVAL_RISK, "只把核对信号写成一句话，看完即用，不落到单据上");
        reasons.put(AiTaskType.ABNORMAL_REPLY, "交付的是处理建议与回复文字，没有可逐项核对的数，只统计采纳与忽略");
        reasons.put(AiTaskType.REPORT_QA, "把中文提问翻译成一次查询，答案里的数字全部来自报表本身");
        reasons.put(AiTaskType.WEEKLY_SUMMARY, "把本周数字改写成一句话，数字来自同一张周报");
        reasons.put(AiTaskType.QUOTE_SHEET_MAPPING, "只认表头对应哪一列，认完即用，单价与数量由系统本地读出");
        reasons.put(AiTaskType.SALES_IMPORT_MAPPING, "只认表头对应哪一列，认完即用，销售明细由导入文件本身决定");
        reasons.put(AiTaskType.RECEIPT_PREFILL, "预填的是按采购单算出的预计数量，不调用模型，没有草稿行可比");
        reasons.put(AiTaskType.SUPPLIER_SHORTLIST, "纯规则结果，不调用模型，因此没有 AI 草稿可比");
        reasons.put(AiTaskType.STORE_ALLOCATION, "沿用现有自动分配口径，纯规则结果，没有 AI 草稿可比");
        reasons.put(AiTaskType.STOCKTAKE_HINT, "盘点差异提示按库存与流水算，纯规则结果，没有 AI 草稿可比");
        return Collections.unmodifiableMap(reasons);
    }
}
