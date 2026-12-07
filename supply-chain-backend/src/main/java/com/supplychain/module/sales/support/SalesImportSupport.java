package com.supplychain.module.sales.support;

import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiCallResult;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.ai.AiTrigger;
import com.supplychain.module.sales.vo.SaleImportMappingVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 销售导入的表头认列：先按别名表在本地认，认不全时只把表头列名送模型补一次。
 * 上送里只有列名、没有单元格取值，顾客与会员列在组样本前就被剔除；
 * 认列结论回显给前端确认后，导入提交不再调用模型，只按确认过的映射重放，保证「预览即落库」。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SalesImportSupport {

    public static final String EXTERNAL_NO = "externalNo";
    public static final String STORE_CODE = "storeCode";
    public static final String SALE_TIME = "saleTime";
    public static final String PRODUCT_CODE = "productCode";
    public static final String PRODUCT_NAME = "productName";
    public static final String SPECIFICATION = "specification";
    public static final String QTY = "qty";
    public static final String SALE_PRICE = "salePrice";
    public static final String DOC_DISCOUNT = "docDiscount";
    public static final String LINE_DISCOUNT = "lineDiscount";
    public static final String REMARK = "remark";

    /** 目标列标识 → 中文名，列表里展示与送模型都用中文名 */
    private static final Map<String, String> LABELS = new LinkedHashMap<>();

    /** 归一后的中文名或英文标识 → 目标列标识，模型直接回中文名或英文标识都能接 */
    private static final Map<String, String> TARGET_BY_KEY = new LinkedHashMap<>();

    /** 认列顺序即优先级：「整单折扣」要排在「折扣」前，否则会被行折扣的短别名抢走 */
    private static final List<String> TARGET_ORDER = List.of(
            EXTERNAL_NO, STORE_CODE, SALE_TIME, PRODUCT_CODE, PRODUCT_NAME, SPECIFICATION,
            QTY, SALE_PRICE, DOC_DISCOUNT, LINE_DISCOUNT, REMARK);

    private static final Map<String, String[]> ALIASES = new LinkedHashMap<>();

    /**
     * 顾客与会员列的关键词：这些列既不是销售导入要的固定列，也可能是个人信息，
     * 组样本送模型前直接剔除，而不是靠事后打码
     */
    private static final String[] PII_HEADER_WORDS = {
            "顾客", "客户", "会员", "手机", "电话", "座机", "传真", "收货人", "收件人", "联系人",
            "地址", "身份证", "邮箱", "email", "phone", "mobile", "tel", "member", "address",
            "customer", "vip", "微信", "wechat", "openid"
    };

    /** 首行送模型的列数上限与单列长度上限，超宽或超长的列既不送也不认 */
    private static final int MAX_HEADER_CELLS = 30;
    private static final int MAX_HEADER_CHARS = 40;

    private static final Set<String> MAPPING_OUTPUT_FIELDS = Set.of("mappings");

    static {
        LABELS.put(EXTERNAL_NO, "外部单号");
        LABELS.put(STORE_CODE, "门店编码");
        LABELS.put(SALE_TIME, "销售时间");
        LABELS.put(PRODUCT_CODE, "商品编码");
        LABELS.put(PRODUCT_NAME, "商品名称");
        LABELS.put(SPECIFICATION, "规格");
        LABELS.put(QTY, "数量");
        LABELS.put(SALE_PRICE, "成交单价");
        LABELS.put(DOC_DISCOUNT, "整单折扣");
        LABELS.put(LINE_DISCOUNT, "行折扣");
        LABELS.put(REMARK, "备注");

        ALIASES.put(EXTERNAL_NO, new String[]{
                "外部单号", "外部订单号", "原单号", "小票号", "交易单号", "订单编号", "单据编号", "销售单号", "单号"});
        ALIASES.put(STORE_CODE, new String[]{
                "门店编码", "门店编号", "门店代码", "店铺编码", "店铺编号", "门店", "店铺"});
        ALIASES.put(SALE_TIME, new String[]{
                "销售时间", "交易时间", "成交时间", "销售日期", "交易日期", "日期", "时间"});
        ALIASES.put(PRODUCT_CODE, new String[]{
                "商品编码", "产品编码", "物料编码", "商品编号", "产品编号", "货号", "条码", "条形码", "sku", "编码", "编号"});
        ALIASES.put(PRODUCT_NAME, new String[]{
                "商品名称", "产品名称", "物料名称", "货品名称", "品名", "名称", "商品"});
        ALIASES.put(SPECIFICATION, new String[]{"规格型号", "规格", "型号"});
        ALIASES.put(QTY, new String[]{"销售数量", "成交数量", "数量", "件数"});
        ALIASES.put(SALE_PRICE, new String[]{"成交单价", "销售单价", "售价", "单价", "价格"});
        ALIASES.put(DOC_DISCOUNT, new String[]{"整单折扣", "整单优惠", "总折扣", "单据折扣"});
        ALIASES.put(LINE_DISCOUNT, new String[]{"行折扣", "折扣金额", "行优惠", "折扣"});
        ALIASES.put(REMARK, new String[]{"备注说明", "备注", "说明"});

        LABELS.forEach((code, label) -> {
            TARGET_BY_KEY.put(normalize(code), code);
            TARGET_BY_KEY.put(normalize(label), code);
        });
    }

    private final AiGateway aiGateway;

    /**
     * 解析表头。本地别名表先认一遍；认不全且允许调用模型时，只把列名送模型补认剩余列。
     * 关闸、无模型、模型答非所问都只让 aiStatus 变一下，不抛异常——标准表头不依赖 AI 也要能导。
     */
    public Resolution resolve(List<String> header, boolean allowAi) {
        Map<String, Integer> layout = resolveLocal(header);
        List<String> missing = unresolvedTargets(layout);
        String aiStatus = "LOCAL";
        String aiMessage = null;
        if (!missing.isEmpty() && allowAi) {
            AiApplied applied = callAi(header, missing, layout);
            aiStatus = applied.status();
            aiMessage = applied.message();
            if (!applied.layout().isEmpty()) {
                layout.putAll(applied.layout());
            }
        }
        return new Resolution(layout, mappingsOf(layout, header), aiStatus, aiMessage);
    }

    /**
     * 提交时按前端确认过的映射重放：只认文件首行逐字命中的原表头，目标列允许写中文名或英文标识。
     * 表头原文对不上说明文件已换过，宁可让这一列空着也不能凭一句话改列位。
     */
    public Map<String, Integer> applyProvided(List<String> header, Collection<SaleImportMappingVO.MappingItem> provided) {
        Map<String, Integer> layout = new LinkedHashMap<>();
        if (provided == null || provided.isEmpty()) {
            return layout;
        }
        Set<Integer> taken = new LinkedHashSet<>();
        for (SaleImportMappingVO.MappingItem item : provided) {
            if (item == null) {
                continue;
            }
            String code = codeOf(item.getTargetColumn());
            String source = normalize(item.getSourceHeader());
            if (code == null || source.isEmpty() || layout.containsKey(code)) {
                continue;
            }
            for (int index = 0; index < header.size(); index++) {
                if (!taken.contains(index) && source.equals(normalize(header.get(index)))) {
                    layout.put(code, index);
                    taken.add(index);
                    break;
                }
            }
        }
        return layout;
    }

    /** 缺列提示只列填不进去的必需项；认不出规格与备注不影响导入 */
    public List<String> missingRequiredLabels(Map<String, Integer> layout) {
        List<String> missing = new ArrayList<>(4);
        if (!layout.containsKey(EXTERNAL_NO)) {
            missing.add(LABELS.get(EXTERNAL_NO));
        }
        if (!layout.containsKey(STORE_CODE)) {
            missing.add(LABELS.get(STORE_CODE));
        }
        if (!layout.containsKey(SALE_TIME)) {
            missing.add(LABELS.get(SALE_TIME));
        }
        if (!layout.containsKey(QTY)) {
            missing.add(LABELS.get(QTY));
        }
        if (!layout.containsKey(PRODUCT_CODE) && !layout.containsKey(PRODUCT_NAME)) {
            missing.add(LABELS.get(PRODUCT_CODE) + "或" + LABELS.get(PRODUCT_NAME));
        }
        return missing;
    }

    public boolean hasRequired(Map<String, Integer> layout) {
        return missingRequiredLabels(layout).isEmpty();
    }

    public List<String> labelsOf(Collection<String> codes) {
        List<String> labels = new ArrayList<>(codes == null ? 0 : codes.size());
        if (codes != null) {
            for (String code : codes) {
                String label = LABELS.get(code);
                if (label != null) {
                    labels.add(label);
                }
            }
        }
        return labels;
    }

    public List<String> unmappedHeaders(List<String> header, Map<String, Integer> layout) {
        Set<Integer> used = new LinkedHashSet<>(layout.values());
        List<String> unmapped = new ArrayList<>();
        for (int index = 0; index < header.size(); index++) {
            String raw = text(header.get(index));
            if (raw != null && !used.contains(index)) {
                unmapped.add(raw);
            }
        }
        return unmapped;
    }

    /**
     * 归一：全角折半角，只留数字、字母与汉字并转小写。
     * 「商品编码」「商品编码SKU」「Product Code」要落到同一个可比较形态上
     */
    public static String normalize(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            if (c >= 0xFF01 && c <= 0xFF5E) {
                c = (char) (c - 0xFEE0);
            }
            if (Character.isLetterOrDigit(c)) {
                out.append(Character.toLowerCase(c));
            }
        }
        return out.toString();
    }

    private Map<String, Integer> resolveLocal(List<String> header) {
        Map<String, Integer> layout = new LinkedHashMap<>();
        Set<Integer> taken = new LinkedHashSet<>();
        for (String target : TARGET_ORDER) {
            String[] aliases = ALIASES.get(target);
            // 两轮：先整格等于别名，再包含别名。一轮做完会让「数量」抢在「销售数量」之前
            for (int pass = 0; pass < 2 && !layout.containsKey(target); pass++) {
                for (int index = 0; index < header.size(); index++) {
                    if (taken.contains(index) || !headerHit(header.get(index), aliases, pass == 0)) {
                        continue;
                    }
                    layout.put(target, index);
                    taken.add(index);
                    break;
                }
            }
        }
        return layout;
    }

    private boolean headerHit(String cell, String[] aliases, boolean exactOnly) {
        String header = normalize(cell);
        if (header.isEmpty()) {
            return false;
        }
        if (PRODUCT_CODE.equals(aliases[0]) && isProductNameHeader(header)) {
            return false;
        }
        for (String alias : aliases) {
            String normalized = normalize(alias);
            if (exactOnly ? header.equals(normalized) : header.contains(normalized)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 「商品名称」「品名」这类列不能被商品编码的「名称」「编码」泛别名抢走，
     * 名称类词根出现在编码列的判定里说明这一列其实是名称
     */
    private static boolean isProductNameHeader(String header) {
        return header.contains("名称") || header.contains("品名");
    }

    private List<String> unresolvedTargets(Map<String, Integer> layout) {
        List<String> missing = new ArrayList<>();
        for (String target : TARGET_ORDER) {
            if (!layout.containsKey(target)) {
                missing.add(target);
            }
        }
        return missing;
    }

    private AiApplied callAi(List<String> header, List<String> missingTargets, Map<String, Integer> layout) {
        List<String> sample = aiSample(header);
        if (sample.isEmpty()) {
            return AiApplied.none("LOCAL", null);
        }
        List<String> targetLabels = new ArrayList<>(missingTargets.size());
        for (String target : missingTargets) {
            targetLabels.add(LABELS.get(target));
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("headerSample", sample);
        payload.put("targetColumns", targetLabels);
        AiCallResult result;
        try {
            result = aiGateway.call(AiCallRequest.builder()
                    .task(AiTaskType.SALES_IMPORT_MAPPING)
                    .end(AiEnd.ADMIN)
                    .bizType(AiBizType.SALES_IMPORT)
                    .triggerType(AiTrigger.CLICK.code())
                    .payload(payload)
                    .userPrompt("请按系统说明把这些表头映射到：" + String.join("、", targetLabels) + "，只输出 JSON 对象。")
                    .outputFields(MAPPING_OUTPUT_FIELDS)
                    .build());
        } catch (Exception e) {
            log.warn("[销售导入] 表头映射模型调用异常，按本地认列继续: {}", e.getMessage());
            return AiApplied.none("ERROR", "表头识别未完成，请调整表头后重新预检");
        }
        if (result == null || !result.isSuccess()) {
            AiErrorCode code = result == null ? null : result.getErrorCode();
            return AiApplied.none(code == null ? "ERROR" : code.name(), aiFailureMessage(code));
        }
        Map<String, Integer> applied = applyMappings(result.listValue("mappings"), header, missingTargets, layout);
        if (applied.isEmpty()) {
            return AiApplied.none("UNRECOGNIZED", "AI 没能识别出剩余的表头，请调整表头后重试");
        }
        return new AiApplied(applied, "AI", null);
    }

    /**
     * 模型映射只补本地认不出的目标列，表头原文必须在首行逐字命中，目标列必须是登记过的固定列。
     * 已占用的列不重复认；模型给不出的列保持缺失，由缺列提示交回人工处理。
     */
    private Map<String, Integer> applyMappings(Collection<?> nodes, List<String> header,
                                               List<String> allowedTargets, Map<String, Integer> layout) {
        Set<String> allowed = new LinkedHashSet<>(allowedTargets);
        Set<Integer> taken = new LinkedHashSet<>(layout.values());
        Map<String, Integer> applied = new LinkedHashMap<>();
        for (Object node : nodes) {
            if (!(node instanceof Map<?, ?> map)) {
                continue;
            }
            String source = text(map.get("sourceHeader"));
            String code = codeOf(text(map.get("targetColumn")));
            if (source == null || code == null || !allowed.contains(code) || applied.containsKey(code)) {
                continue;
            }
            String normalized = normalize(source);
            if (normalized.isEmpty()) {
                continue;
            }
            for (int index = 0; index < header.size(); index++) {
                if (!taken.contains(index) && normalized.equals(normalize(header.get(index)))) {
                    applied.put(code, index);
                    taken.add(index);
                    break;
                }
            }
        }
        return applied;
    }

    private List<String> aiSample(List<String> header) {
        List<String> sample = new ArrayList<>();
        for (String cell : header) {
            String raw = text(cell);
            if (raw == null || isPiiHeader(raw)) {
                continue;
            }
            sample.add(raw.length() <= MAX_HEADER_CHARS ? raw : raw.substring(0, MAX_HEADER_CHARS));
            if (sample.size() >= MAX_HEADER_CELLS) {
                break;
            }
        }
        return sample;
    }

    private static boolean isPiiHeader(String header) {
        String normalized = normalize(header);
        if (normalized.isEmpty()) {
            return false;
        }
        for (String word : PII_HEADER_WORDS) {
            if (normalized.contains(normalize(word))) {
                return true;
            }
        }
        return false;
    }

    private List<SaleImportMappingVO.MappingItem> mappingsOf(Map<String, Integer> layout, List<String> header) {
        List<SaleImportMappingVO.MappingItem> mappings = new ArrayList<>(layout.size());
        for (String target : TARGET_ORDER) {
            Integer index = layout.get(target);
            if (index == null || index >= header.size()) {
                continue;
            }
            mappings.add(new SaleImportMappingVO.MappingItem(header.get(index), target));
        }
        return mappings;
    }

    private static String codeOf(String target) {
        return target == null ? null : TARGET_BY_KEY.get(normalize(target));
    }

    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        String raw = String.valueOf(value).trim();
        return raw.isEmpty() ? null : raw;
    }

    private static String aiFailureMessage(AiErrorCode code) {
        if (code == AiErrorCode.AI_DISABLED || code == AiErrorCode.NO_MODEL) {
            return "AI 辅助识别未启用，请把表头改成常见写法后重新预检";
        }
        return "AI 辅助识别暂不可用，请把表头改成常见写法后重试";
    }

    /** 一次认列的结果：补上的列、来源标识与一句说明 */
    public record Resolution(Map<String, Integer> layout, List<SaleImportMappingVO.MappingItem> mappings,
                             String aiStatus, String aiMessage) {
    }

    private record AiApplied(Map<String, Integer> layout, String status, String message) {

        private static AiApplied none(String status, String message) {
            return new AiApplied(Map.of(), status, message);
        }
    }
}
