package com.supplychain.module.sales.support;

import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiCallResult;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.module.sales.vo.SaleImportMappingVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 销售导入认列要钉住的口径：常见中文表头不出网；顾客与会员列在组样本前就剔除；
 * 模型只补本地认不出的列，既不能抢已认到的列位，也不能凭一句话改列；
 * AI 关闸时本地认列照常可用，不缺列就不报错。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class SalesImportSupportTest {

    private static final long MAPPING_TASK_ID = 9201L;

    @Mock
    private AiGateway aiGateway;

    private SalesImportSupport support;

    @BeforeEach
    void setUp() {
        support = new SalesImportSupport(aiGateway);
    }

    @Test
    void commonAliasesResolveWithoutCallingGateway() {
        List<String> header = List.of("外部单号", "门店编码", "销售时间", "商品编码", "商品名称", "规格",
                "数量", "成交单价", "行折扣", "整单折扣", "备注");

        SalesImportSupport.Resolution resolution = support.resolve(header, true);

        verifyNoInteractions(aiGateway);
        assertEquals("LOCAL", resolution.aiStatus());
        assertNull(resolution.aiMessage());
        assertTrue(support.hasRequired(resolution.layout()));
        assertEquals(11, resolution.mappings().size());
        assertEquals(0, resolution.layout().get(SalesImportSupport.EXTERNAL_NO));
        assertEquals(3, resolution.layout().get(SalesImportSupport.PRODUCT_CODE));
        assertEquals(7, resolution.layout().get(SalesImportSupport.SALE_PRICE));
        assertEquals(8, resolution.layout().get(SalesImportSupport.LINE_DISCOUNT));
        assertEquals(9, resolution.layout().get(SalesImportSupport.DOC_DISCOUNT));
    }

    @Test
    @SuppressWarnings("unchecked")
    void piiColumnsNeverReachTheModelSample() {
        List<String> header = List.of("单号", "门店", "日期", "货品代码", "顾客姓名", "会员手机号", "Price");
        when(aiGateway.call(any())).thenReturn(mappingResult(List.of(
                mapping("货品代码", "productCode"),
                mapping("Price", "salePrice"))));

        SalesImportSupport.Resolution resolution = support.resolve(header, true);

        ArgumentCaptor<AiCallRequest> captor = ArgumentCaptor.forClass(AiCallRequest.class);
        verify(aiGateway).call(captor.capture());
        AiCallRequest request = captor.getValue();
        assertEquals(AiTaskType.SALES_IMPORT_MAPPING, request.getTask());
        assertEquals(AiBizType.SALES_IMPORT, request.getBizType());
        assertEquals(Set.of("mappings"), request.getOutputFields());
        List<String> sample = (List<String>) request.getPayload().get("headerSample");
        assertEquals(List.of("单号", "门店", "日期", "货品代码", "Price"), sample);
        assertFalse(sample.contains("顾客姓名"));
        assertFalse(sample.contains("会员手机号"));

        assertEquals("AI", resolution.aiStatus());
        assertEquals(3, resolution.layout().get(SalesImportSupport.PRODUCT_CODE));
        assertEquals(6, resolution.layout().get(SalesImportSupport.SALE_PRICE));
    }

    @Test
    void disabledAiLeavesLocalMappingIntact() {
        List<String> header = List.of("外部单号", "门店编码", "销售时间", "商品编码", "数量", "Price");
        when(aiGateway.call(any())).thenReturn(AiCallResult.fail(AiErrorCode.AI_DISABLED, null, null));

        SalesImportSupport.Resolution resolution = support.resolve(header, true);

        assertEquals("AI_DISABLED", resolution.aiStatus());
        assertNotNull(resolution.aiMessage());
        assertTrue(resolution.aiMessage().contains("未启用"));
        assertTrue(support.hasRequired(resolution.layout()));
        assertEquals(3, resolution.layout().get(SalesImportSupport.PRODUCT_CODE));
        assertEquals(4, resolution.layout().get(SalesImportSupport.QTY));
    }

    @Test
    void modelMappingCannotReassignColumnsResolvedLocally() {
        List<String> header = List.of("外部单号", "门店编码", "销售时间", "商品编码", "数量", "Price");
        when(aiGateway.call(any())).thenReturn(mappingResult(List.of(
                mapping("商品编码", "externalNo"),
                mapping("Price", "salePrice"))));

        SalesImportSupport.Resolution resolution = support.resolve(header, true);

        assertEquals(0, resolution.layout().get(SalesImportSupport.EXTERNAL_NO));
        assertEquals(5, resolution.layout().get(SalesImportSupport.SALE_PRICE));
        assertEquals("AI", resolution.aiStatus());
    }

    @Test
    void applyProvidedOnlyAcceptsVerbatimHeadersAndKnownTargets() {
        List<String> header = List.of("外部单号", "门店编码", "销售时间", "商品编码", "数量", "成交单价");

        Map<String, Integer> layout = support.applyProvided(header, List.of(
                new SaleImportMappingVO.MappingItem("外部单号", "externalNo"),
                new SaleImportMappingVO.MappingItem("不存在的列", "storeCode"),
                new SaleImportMappingVO.MappingItem("商品编码", "不存在的目标"),
                new SaleImportMappingVO.MappingItem("数量", "qty"),
                new SaleImportMappingVO.MappingItem("成交单价", "成交单价")));

        assertEquals(3, layout.size());
        assertEquals(0, layout.get(SalesImportSupport.EXTERNAL_NO));
        assertEquals(4, layout.get(SalesImportSupport.QTY));
        assertEquals(5, layout.get(SalesImportSupport.SALE_PRICE));
    }

    @Test
    void missingRequiredLabelsCallOutEveryUnfilledMustHaveColumn() {
        Map<String, Integer> layout = new LinkedHashMap<>();
        layout.put(SalesImportSupport.EXTERNAL_NO, 0);
        layout.put(SalesImportSupport.STORE_CODE, 1);

        List<String> missing = support.missingRequiredLabels(layout);

        assertTrue(missing.contains("销售时间"));
        assertTrue(missing.contains("数量"));
        assertTrue(missing.contains("商品编码或商品名称"));
        assertFalse(support.hasRequired(layout));
    }

    @Test
    void unmappedHeadersSkipsColumnsAlreadyUsed() {
        List<String> header = List.of("外部单号", "无关列");

        assertEquals(List.of("无关列"),
                support.unmappedHeaders(header, Map.of(SalesImportSupport.EXTERNAL_NO, 0)));
    }

    private static AiCallResult mappingResult(List<Map<String, Object>> mappings) {
        return AiCallResult.builder()
                .success(true)
                .aiTaskId(MAPPING_TASK_ID)
                .values(Map.<String, Object>of("mappings", mappings))
                .build();
    }

    private static Map<String, Object> mapping(String sourceHeader, String targetColumn) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("sourceHeader", sourceHeader);
        node.put("targetColumn", targetColumn);
        return node;
    }
}
