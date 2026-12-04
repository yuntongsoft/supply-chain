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
        assertTrue(out.usable());
    }

    /**
     * 契约口径：出口键集合必须**恰好等于**该环节白名单（分级不足的 S2 列除外）。
     * 这条管的是「没有第四个来源往 prompt 里塞键」，以及白名单里混进 S3 键时也要被拦住；
     * 白名单本身被改动能不能测出来见 {@link #bidEvaluationWhitelistIsTheOnlyGate()}。
     */
    @Test
    void promptKeysMustEqualWhitelistForEveryLlmTask() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        for (AiTaskType task : AiTaskType.values()) {
            if (!task.isLlmUsable() || task.getPayloadFields().isEmpty()) {
                continue;
            }
            Map<String, Object> wide = new LinkedHashMap<>();
            for (String field : task.getPayloadFields()) {
                wide.put(field, "rows".equals(field) ? List.of(row("productCode", "P01")) : "值-" + field);
            }
            wide.put("costPrice", "3.20");
            wide.put("mobile", FAKE_MOBILE);

            Set<String> sent = topKeys(mapper.readTree(
                    sanitizer.sanitize(task, wide, task.getDataLevel()).prompt()));

            Set<String> expected = new LinkedHashSet<>(task.getPayloadFields());
            if (task.getDataLevel() < 2) {
                expected.removeAll(task.getSensitiveFields());
            }
            assertEquals(expected, sent, task.getCode() + " 的出境键集合不等于白名单");
        }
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
        assertTrue(out.maskedChars() > 0);
        assertFalse(out.blocked());
        assertTrue(out.usable());
    }

    /** 打码只作用于字符串，数值形态的个人标识靠出网前复扫兜住并中止外呼 */
    @Test
    void numericIdentifierMustBeCaughtByRescanAndBlockExit() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("storeCode", "S001");
        payload.put("availableQty", Long.parseLong(FAKE_MOBILE));
        payload.put("rows", List.of(row("productCode", "P01")));

        AiSanitized out = sanitizer.sanitize(AiTaskType.REPLENISHMENT, payload, 1);

        assertTrue(out.blocked());
        assertTrue(out.blockedFields().contains("SCAN:MOBILE"));
        assertFalse(out.usable());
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
        assertTrue(out.usable());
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

    /** 空数组与空白串都算拿不到必需输入，此时网关不该外呼 */
    @Test
    void emptyRequiredInputsMustBeReportedAsMissing() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("inquiryKey", "IN-2026-001");
        payload.put("itemKey", "  ");
        payload.put("rows", List.of());

        AiSanitized out = sanitizer.sanitize(AiTaskType.BID_EVALUATION, payload, 2);

        assertTrue(out.missingInputs().contains("itemKey"));
        assertTrue(out.missingInputs().contains("rows"));
        assertFalse(out.missingInputs().contains("inquiryKey"));
        assertFalse(out.usable());
    }

    @Test
    void nullPayloadMustDegradeToEmptyPromptWithoutThrowing() {
        AiSanitized out = sanitizer.sanitize(AiTaskType.REPLENISHMENT, null, 1);

        assertEquals("{}", out.prompt());
        assertEquals(2, out.missingInputs().size());
        assertFalse(out.usable());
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
        payload.put("itemKey", "IT-2026-001");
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
