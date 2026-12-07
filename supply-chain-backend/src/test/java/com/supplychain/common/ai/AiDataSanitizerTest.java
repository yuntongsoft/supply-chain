package com.supplychain.common.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 出境数据的契约测试：白名单是 S2 出境的唯一守点，正则打码管不住「库里本来就有的成本字段」。
 * 用例里的手机号、身份证、卡号都是伪造样本，与任何真实主体无关。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
class AiDataSanitizerTest {

    private static final String FAKE_MOBILE = "13812345678";
    private static final String FAKE_ID_CARD = "110101199003074571";
    private static final String FAKE_BANK_CARD = "6222021234567890123";
    private static final String FAKE_EMAIL = "wangwu@example.com";

    private final AiDataSanitizer sanitizer = new AiDataSanitizer(new ObjectMapper());

    @Test
    void unregisteredKeysMustNeverReachPrompt() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("storeCode", "S001");
        payload.put("rows", List.of(row("productCode", "P01", "productName", "土豆")));
        payload.put("costPrice", "3.20");
        payload.put("purchaseAmount", "12000.00");
        payload.put("supplierContactMobileNote", "无");

        AiSanitized out = sanitizer.sanitize(AiTaskType.REPLENISHMENT, payload, 2);

        assertFalse(out.prompt().contains("costPrice"));
        assertFalse(out.prompt().contains("3.20"));
        assertFalse(out.prompt().contains("12000.00"));
        assertTrue(out.prompt().contains("土豆"));
        assertTrue(out.blockedFields().contains("FIELD:costPrice"));
        assertTrue(out.blockedFields().contains("FIELD:purchaseAmount"));
        assertTrue(out.blockedFields().contains("FIELD:supplierContactMobileNote"));
        assertFalse(out.blocked());
        assertTrue(out.missingInputs().isEmpty());
    }

    /**
     * 出境键的期望集一律写死字面量：登记在 AiTaskType 里再拿来当期望值，白名单怎么改都不会失败，等于没测。
     * 载荷按「字面量 ∪ 登记表」组装，所以少一行会少一键、多一行会多一键，两个方向都能变红。
     */
    private static final Map<String, Set<String>> EXIT_KEYS = Map.ofEntries(
            Map.entry("replenishment", Set.of("storeCode", "lookbackDays", "rows", "productCode", "productName",
                    "specification", "unit", "netDemandQty", "avgDailyQty", "availableQty",
                    "pendingRecvQty", "leadDays", "safetyQty", "suggestedQty")),
            Map.entry("approval_risk", Set.of("orderKey", "itemCount", "totalQty", "historyDays",
                    "historyAvgQty", "lookbackDays", "reviewDays", "duplicateFlag", "duplicateCount",
                    "stockCoverageDays", "urgencyLevel", "rows", "productCode", "quantity", "historyQty",
                    "multiple", "coverageDays")),
            Map.entry("quote_ocr", Set.of("inquiryKey", "itemKey", "rows", "productCode",
                    "productName", "specification", "unit")),
            Map.entry("quote_sheet_mapping", Set.of("headerSample", "targetColumns")),
            Map.entry("bid_evaluation", Set.of("inquiryKey", "itemKey", "rows", "supplierIndex", "supplierName",
                    "supplyQuantity", "leadDays", "deliveryMode", "warrantyDays", "priceIndex", "winRate",
                    "performanceScore")),
            Map.entry("purchase_order_draft", Set.of("quoteItemKey", "rows", "productCode", "productName",
                    "specification", "unit", "suggestedQuantity", "storeAllocation", "supplierIndex", "storeCode",
                    "quantity")),
            Map.entry("abnormal_reply", Set.of("abnormalKey", "abnormalType", "abnormalTypeOptions",
                    "abnormalDesc", "orderKey", "itemCount", "handleMethodOptions")),
            Map.entry("sales_import_mapping", Set.of("headerSample", "targetColumns", "productCodeSample",
                    "productNameSample")),
            Map.entry("report_qa", Set.of("question", "today", "datasets", "code", "name", "unit",
                    "summary", "detail")),
            Map.entry("weekly_summary", Set.of("weekRange", "purchaseAmountBand", "purchaseTrend",
                    "salesAmountBand", "salesTrend", "grossMarginBand", "inventoryAmountBand",
                    "inventoryCoverBand", "abnormalCount")));

    @Test
    void exitKeysMustEqualTheLiteralWhitelistForEveryLlmTask() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        assertEquals(EXIT_KEYS.keySet(), registeredLlmCodes(), "字面量期望集与 AiTaskType 的 llmUsable 登记对不上");

        for (Map.Entry<String, Set<String>> entry : EXIT_KEYS.entrySet()) {
            AiTaskType task = AiTaskType.of(entry.getKey());
            Map<String, Object> wide = new LinkedHashMap<>();
            Set<String> feed = new LinkedHashSet<>(entry.getValue());
            feed.addAll(task.getPayloadFields());
            for (String field : feed) {
                wide.put(field, "rows".equals(field) ? List.of(row("productCode", "P01")) : "值-" + field);
            }
            wide.put("costPrice", "3.20");
            wide.put("mobile", FAKE_MOBILE);

            AiSanitized out = sanitizer.sanitize(task, wide, task.getDataLevel());
            Set<String> sent = topKeys(mapper.readTree(out.prompt()));

            assertEquals(entry.getValue(), sent, task.getCode() + " 的出境键与字面量期望集不一致");
            assertFalse(out.prompt().contains("3.20"), task.getCode() + " 把未登记的成本字段带出境了");
            assertFalse(out.prompt().contains(FAKE_MOBILE), task.getCode() + " 把个人标识带出境了");
            assertTrue(out.blockedFields().contains("FIELD:costPrice"), task.getCode() + " 没留下剔除留痕");
            // 未登记键是「剔掉这一列」，不是「整条拒发」：误判成 blocked 会让这个环节永远调用不了模型
            assertFalse(out.blocked(), task.getCode() + " 被误判为整条拒发");
        }
    }

    private Set<String> registeredLlmCodes() {
        Set<String> codes = new LinkedHashSet<>();
        for (AiTaskType task : AiTaskType.values()) {
            if (task.isLlmUsable() && !task.getPayloadFields().isEmpty()) {
                codes.add(task.getCode());
            }
        }
        return codes;
    }

    /**
     * 白名单是逐字登记的出境清单：这里的期望值是写死的字面量，
     * 从 AiTaskType 里删掉任一行出境字段，本用例就会少一个键而变红。
     */
    @Test
    void bidEvaluationWhitelistIsTheOnlyGate() throws Exception {
        Map<String, Object> wide = new LinkedHashMap<>();
        wide.put("inquiryKey", "INQ-1");
        wide.put("itemKey", "IT-1");
        wide.put("supplierIndex", 1);
        wide.put("leadDays", 3);
        wide.put("rows", List.of(row("supplierName", "绿源蔬菜", "priceIndex", 0.75)));
        wide.put("costPrice", "3.20");
        wide.put("idCard", FAKE_ID_CARD);

        AiSanitized out = sanitizer.sanitize(AiTaskType.BID_EVALUATION, wide, 2);

        assertEquals(Set.of("inquiryKey", "itemKey", "supplierIndex", "leadDays", "rows"),
                topKeys(new ObjectMapper().readTree(out.prompt())));
        assertTrue(out.blockedFields().contains("FIELD:costPrice"));
        assertTrue(out.blockedFields().contains("PII:idCard"));
    }

    private Set<String> topKeys(JsonNode node) {
        Set<String> keys = new LinkedHashSet<>();
        node.fieldNames().forEachRemaining(keys::add);
        return keys;
    }

    /** S2 字段在分级不足的模型上整列剔除，套在明细数组里也一样 */
    @Test
    void s2FieldsMustBeDroppedRowByRowWhenModelLevelIsBelowTwo() {
        Map<String, Object> payload = bidPayload(List.of(
                row("supplierName", "绿源蔬菜", "winRate", 0.86, "performanceScore", 92, "priceIndex", 0.75)));

        AiSanitized low = sanitizer.sanitize(AiTaskType.BID_EVALUATION, payload, 1);
        assertTrue(low.blockedFields().contains("LEVEL:winRate"));
        assertTrue(low.blockedFields().contains("LEVEL:performanceScore"));
        assertFalse(low.prompt().contains("winRate"));
        assertFalse(low.prompt().contains("0.86"));
        assertFalse(low.prompt().contains("performanceScore"));
        assertTrue(low.prompt().contains("priceIndex"));

        AiSanitized high = sanitizer.sanitize(AiTaskType.BID_EVALUATION, payload, 2);
        assertTrue(high.prompt().contains("winRate"));
        assertFalse(high.blockedFields().contains("LEVEL:winRate"));
    }

    /** PII 键判定在白名单之前，留痕要能区分「个人标识」与「没登记的字段」 */
    @Test
    void personalIdentifierKeysMustBeRemovedEvenWhenWhitelistWouldAllowThem() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("storeCode", "S001");
        payload.put("mobile", FAKE_MOBILE);
        payload.put("rows", List.of(row("productCode", "P01", "phone", FAKE_MOBILE,
                "Email", FAKE_EMAIL, "idCard", FAKE_ID_CARD)));

        AiSanitized out = sanitizer.sanitize(AiTaskType.REPLENISHMENT, payload, 1);

        assertTrue(out.blockedFields().contains("PII:mobile"));
        assertTrue(out.blockedFields().contains("PII:phone"));
        assertTrue(out.blockedFields().contains("PII:Email"));
        assertTrue(out.blockedFields().contains("PII:idCard"));
        assertFalse(out.blockedFields().contains("FIELD:phone"));
        assertFalse(out.prompt().contains(FAKE_MOBILE));
        assertFalse(out.prompt().contains("wangwu"));
        assertFalse(out.prompt().contains(FAKE_ID_CARD));
    }

    /** 白名单内的自由文本里夹带的个人标识只能打码，不能整字段放行 */
    @Test
    void identifiersInsideWhitelistedFreeTextMustBeMasked() {
        Map<String, Object> payload = row("abnormalKey", "AB-2026-001", "abnormalType", "迟到",
                "orderKey", "PO-001");
        payload.put("abnormalDesc", "司机手机" + FAKE_MOBILE + "，身份证" + FAKE_ID_CARD
                + "，邮箱" + FAKE_EMAIL + "，结算卡" + FAKE_BANK_CARD);

        AiSanitized out = sanitizer.sanitize(AiTaskType.ABNORMAL_REPLY, payload, 1);

        assertFalse(out.prompt().contains(FAKE_MOBILE));
        assertFalse(out.prompt().contains(FAKE_ID_CARD));
        assertFalse(out.prompt().contains(FAKE_EMAIL));
        assertFalse(out.prompt().contains(FAKE_BANK_CARD));
        assertTrue(out.prompt().contains("138****5678"));
        assertTrue(out.prompt().contains("w***@example.com"));
        assertTrue(out.blockedFields().containsAll(List.of("MOBILE", "ID_CARD", "EMAIL", "BANK_CARD")));
        // masked_chars 按命中的原字符数累计：手机号与身份证打码后等长，按长度差会得到 0
        assertEquals(FAKE_MOBILE.length() + FAKE_ID_CARD.length() + FAKE_EMAIL.length() + FAKE_BANK_CARD.length(),
                out.maskedChars());
        assertFalse(out.blocked());
    }

    /** 打码只作用于字符串，数值形态的个人标识靠出网前复扫兜住并中止模型调用 */
    @Test
    void numericIdentifierMustBeCaughtByRescanAndBlockExit() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("storeCode", "S001");
        payload.put("availableQty", Long.parseLong(FAKE_MOBILE));
        payload.put("rows", List.of(row("productCode", "P01")));

        AiSanitized out = sanitizer.sanitize(AiTaskType.REPLENISHMENT, payload, 1);

        assertTrue(out.blocked());
        assertTrue(out.blockedFields().contains("SCAN:MOBILE"));
    }

    /** 条码与长数量是合法业务数值，误判成 S3 会把整个环节拒发 */
    @Test
    void longNumericBusinessCodesMustNotTriggerRescan() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("storeCode", "S001");
        payload.put("rows", List.of(row("productCode", "6901234567892", "productName", "土豆",
                "netDemandQty", "12000.00", "availableQty", 1234567890)));
        payload.put("lookbackDays", 28);

        AiSanitized out = sanitizer.sanitize(AiTaskType.REPLENISHMENT, payload, 1);

        assertFalse(out.blocked());
        assertTrue(out.missingInputs().isEmpty());
    }

    @Test
    void supplierNamesMustExitOnlyAsAliases() {
        Map<String, Object> payload = bidPayload(List.of(
                row("supplierName", "绿源蔬菜", "priceIndex", 0.75),
                row("supplierName", "绿源蔬菜", "priceIndex", 0.60),
                row("supplierName", "鑫农果品", "priceIndex", 0.90)));

        AiSanitized out = sanitizer.sanitize(AiTaskType.BID_EVALUATION, payload, 2);

        assertFalse(out.prompt().contains("绿源蔬菜"));
        assertFalse(out.prompt().contains("鑫农果品"));
        assertEquals(2, countOccurrences(out.prompt(), "供应商#1"));
        assertTrue(out.prompt().contains("供应商#2"));
        assertEquals(2, out.aliases().size());
        assertEquals("绿源蔬菜", out.aliases().get("供应商#1"));
        assertEquals("鑫农果品", out.aliases().get("供应商#2"));
        assertEquals("鑫农果品 交期最短", sanitizer.restore("供应商#2 交期最短", out.aliases()));
    }

    /** 映射只在单次调用内存活，否则并发请求会把别家的真实名回填给当前发起端 */
    @Test
    void aliasesMustNotSurviveAcrossCalls() {
        Map<String, Object> first = bidPayload(List.of(row("supplierName", "绿源蔬菜", "priceIndex", 0.75)));
        Map<String, Object> second = bidPayload(List.of(row("supplierName", "顺鑫生鲜", "priceIndex", 0.80)));

        AiSanitized a = sanitizer.sanitize(AiTaskType.BID_EVALUATION, first, 2);
        AiSanitized b = sanitizer.sanitize(AiTaskType.BID_EVALUATION, second, 2);

        assertEquals("绿源蔬菜", a.aliases().get("供应商#1"));
        assertEquals("顺鑫生鲜", b.aliases().get("供应商#1"));
        assertEquals(1, b.aliases().size());
    }

    /** 空数组与空白串都算拿不到必需输入，此时网关不该调用模型 */
    @Test
    void emptyRequiredInputsMustBeReportedAsMissing() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("inquiryKey", "  ");
        payload.put("rows", List.of());

        AiSanitized out = sanitizer.sanitize(AiTaskType.BID_EVALUATION, payload, 2);

        assertEquals(2, out.missingInputs().size());
        assertTrue(out.missingInputs().contains("inquiryKey"));
        assertTrue(out.missingInputs().contains("rows"));
    }

    /**
     * 评标按整单发起，明细代号只在 rows 里逐行出现：required 只裁顶层键，
     * 把 itemKey 登记成必需输入会让真实载荷永远调用不了模型，这里按出网形态正面拦一次。
     */
    @Test
    void perItemKeyInsideRowsMustNotBeTreatedAsMissingTopLevelInput() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("inquiryKey", "IN-2026-001");
        payload.put("rows", List.of(
                row("itemKey", "IT-2026-001", "supplierIndex", 1, "priceIndex", 0.75, "leadDays", 3),
                row("itemKey", "IT-2026-002", "supplierIndex", 2, "priceIndex", 0.90, "leadDays", 5)));

        AiSanitized out = sanitizer.sanitize(AiTaskType.BID_EVALUATION, payload, 2);

        assertTrue(out.missingInputs().isEmpty());
        assertFalse(out.blocked());
        assertTrue(out.prompt().contains("IT-2026-001"));
        assertTrue(out.prompt().contains("IT-2026-002"));
    }

    @Test
    void nullPayloadMustDegradeToEmptyPromptWithoutThrowing() {
        AiSanitized out = sanitizer.sanitize(AiTaskType.REPLENISHMENT, null, 1);

        assertEquals("{}", out.prompt());
        assertEquals(2, out.missingInputs().size());
    }

    /** 入站命中 S3 是整条丢弃，不做「打码后照样交付」 */
    @Test
    void inboundReplyCarryingPersonalDataMustBeDiscarded() {
        assertNull(sanitizer.inboundFilter("建议按近 7 日均量补货，司机电话" + FAKE_MOBILE, AiEnd.ADMIN));
        assertNull(sanitizer.inboundFilter("接口鉴权失败 sk-abcdefghij1234", AiEnd.STORE));
        assertNull(sanitizer.inboundFilter(null, AiEnd.ADMIN));
        assertEquals("按近 7 日均量补足缺口", sanitizer.inboundFilter("按近 7 日均量补足缺口", AiEnd.STORE));
    }

    @Test
    void businessWordsMustBeHiddenOnlyForNonAdminEnds() {
        String text = "该商品毛利率偏低，进价高于同城水平";

        assertEquals(text, sanitizer.inboundFilter(text, AiEnd.ADMIN));

        String hidden = sanitizer.inboundFilter(text, AiEnd.STORE);
        assertFalse(hidden.contains("毛利"));
        assertFalse(hidden.contains("进价"));
        assertTrue(hidden.contains("该商品"));
        assertTrue(hidden.contains("偏低"));
    }

    private Map<String, Object> bidPayload(List<Map<String, Object>> rows) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("inquiryKey", "IN-2026-001");
        payload.put("rows", rows);
        return payload;
    }

    private Map<String, Object> row(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return map;
    }

    private int countOccurrences(String text, String token) {
        int count = 0;
        int index = text.indexOf(token);
        while (index >= 0) {
            count++;
            index = text.indexOf(token, index + token.length());
        }
        return count;
    }
}
