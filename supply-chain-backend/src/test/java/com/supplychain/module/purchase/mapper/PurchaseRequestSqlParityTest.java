package com.supplychain.module.purchase.mapper;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 要货单在 XML 里的归期口径门禁：门店列表的本月要货数与 AI 审批风险的回溯窗口
 * 都要落在提交时刻上，写回 create_time 就会出现「报表算本期、列表按录入日筛不出来」。
 *
 * @author LiuShengDong
 * @since 2026-12-16
 */
class PurchaseRequestSqlParityTest {

    private static final String REQUEST_NS = "com.supplychain.module.purchase.mapper.PurchaseRequestMapper";
    private static final String RISK_NS = "com.supplychain.module.purchase.mapper.ApprovalRiskMapper";

    private static Configuration mapperConfiguration;

    @BeforeAll
    static void loadMapperXml() {
        mapperConfiguration = new MybatisConfiguration();
        for (String resource : List.of("mapper/PurchaseRequestMapper.xml", "mapper/ApprovalRiskMapper.xml")) {
            try (InputStream in = PurchaseRequestSqlParityTest.class.getClassLoader().getResourceAsStream(resource)) {
                assertNotNull(in, "找不到 " + resource + "，要货归期就无法自检");
                new XMLMapperBuilder(in, mapperConfiguration, resource, mapperConfiguration.getSqlFragments()).parse();
            } catch (Exception e) {
                throw new IllegalStateException("解析 " + resource + " 失败", e);
            }
        }
    }

    @Test
    void monthlyRequestCountUsesSubmitTime() {
        String sql = sql(REQUEST_NS + ".countByStoreIds", Map.of(
                "storeIds", List.of(1L, 2L),
                "startTime", LocalDateTime.of(2026, 12, 1, 0, 0),
                "endTime", LocalDateTime.of(2026, 12, 31, 23, 59, 59)));

        assertTrue(sql.contains("COALESCE(submit_time, create_time) >= ?"), sql);
        assertTrue(sql.contains("COALESCE(submit_time, create_time) <= ?"), sql);
        assertTrue(sql.contains("deleted = 0"), sql);
    }

    @Test
    void approvalRiskWindowsUseSubmitTime() {
        Map<String, Object> params = Map.of(
                "startTime", LocalDateTime.of(2026, 11, 16, 0, 0),
                "storeIds", List.of(1L),
                "productIds", List.of(2L));

        String history = sql(RISK_NS + ".selectRequestHistory", params);
        assertTrue(history.contains("COALESCE(pr.submit_time, pr.create_time) >= ?"), history);

        String duplicates = sql(RISK_NS + ".selectDuplicateRequests", params);
        assertTrue(duplicates.contains("COALESCE(pr.submit_time, pr.create_time) >= ?"), duplicates);
    }

    private static String sql(String statementId, Map<String, Object> params) {
        return mapperConfiguration.getMappedStatement(statementId).getBoundSql(params)
                .getSql().replaceAll("\\s+", " ");
    }
}
