package com.supplychain.module.supplier.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiCallResult;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.dict.dto.DictItemDTO;
import com.supplychain.module.dict.service.DictService;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.supplier.dto.SupplierQuoteRecognitionDTO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 报价识别的两条通道各自要钉住的口径：表格通道的值一律由 POI 本地读出，列名对不齐时模型只补认列
 * （上送里没有单价与数量），图片通道只把 AiErrorCode 自带的固定文案给供应商，上游细节留在 ai_task_log。
 * 匹配侧钉住「宁可留空也不猜」：同名不同规格不唯一、模型编的明细编号不采信、买方需求量不当可供量、
 * 越界单价与读不成数字的质保都要回显原文而不是填 0。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class AiQuoteRecognitionSupportTest {

    private static final long INQUIRY_ID = 57L;
    private static final long SUPPLIER_ID = 3L;
    private static final long ITEM_MILK = 101L;
    private static final long ITEM_APPLE_80 = 102L;
    private static final long ITEM_APPLE_85 = 103L;
    private static final long AI_TASK_ID = 9001L;
    private static final long MAPPING_TASK_ID = 9101L;

    @Mock
    private InquiryOrderMapper inquiryOrderMapper;
    @Mock
    private InquiryOrderItemMapper inquiryOrderItemMapper;
    @Mock
    private ProductSupplierBindingMapper productSupplierBindingMapper;
    @Mock
    private QuoteMapper quoteMapper;
    @Mock
    private DictService dictService;
    @Mock
    private AiGateway aiGateway;

    private AiQuoteRecognitionSupport support;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, InquiryOrder.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, InquiryOrderItem.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, ProductSupplierBinding.class));
    }

    @BeforeEach
    void setUp() {
        support = new AiQuoteRecognitionSupport(inquiryOrderMapper, inquiryOrderItemMapper,
                productSupplierBindingMapper, quoteMapper, dictService, aiGateway);
    }

    @Test
    void sheetChannelNeverTouchesTheGateway() {
        givenOpenInquiry();
        givenItems(milk(), apple80());
        givenWarrantyDict();

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品编码,商品名称,规格,单价,可供量,质保,备注\n"
                        + "P0011,蒙牛纯牛奶,250ml*24盒,3.50,200,30天,含税\n"), null);

        verifyNoInteractions(aiGateway);
        assertEquals("SHEET", dto.getChannel());
        assertEquals("LOCAL", dto.getAiReason());
        assertNull(dto.getAiTaskId());
        assertEquals(1, dto.getItems().size());
        SupplierQuoteRecognitionDTO.Suggestion row = dto.getItems().get(0);
        assertEquals(ITEM_MILK, row.getInquiryItemId());
        assertEquals(new BigDecimal("3.50"), row.getUnitPrice());
        assertEquals(new BigDecimal("200"), row.getMaxSupplyQuantity());
        assertEquals("DAYS_30", row.getWarranty());
        assertEquals("含税", row.getRemark());
        assertNull(row.getNote());
        assertTrue(dto.getUnmatched().isEmpty());
    }

    @Test
    void demandQuantityColumnIsNeverReadAsSupplyQuantity() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品名称,单价,询价数量,可供数量\n蒙牛纯牛奶,4.20,100,800\n"), null);

        SupplierQuoteRecognitionDTO.Suggestion row = dto.getItems().get(0);
        assertEquals(new BigDecimal("800"), row.getMaxSupplyQuantity());

        SupplierQuoteRecognitionDTO onlyDemand = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品名称,单价,询价数量\n蒙牛纯牛奶,4.20,100\n"), null);
        assertNull(onlyDemand.getItems().get(0).getMaxSupplyQuantity());
    }

    @Test
    void sameNameDifferentSpecNeedsSpecToMatch() {
        givenOpenInquiry();
        givenItems(apple80(), apple85());
        givenWarrantyDict();

        SupplierQuoteRecognitionDTO bare = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品名称,单价\n红富士苹果,6.00\n"), null);
        assertTrue(bare.getItems().isEmpty());
        assertEquals(1, bare.getUnmatched().size());
        assertEquals("红富士苹果", bare.getUnmatched().get(0).getSourceName());
        assertEquals("询价明细里没有这件商品", bare.getUnmatched().get(0).getReason());

        SupplierQuoteRecognitionDTO withSpec = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品名称,规格,单价\n红富士苹果,85mm,6.00\n"), null);
        assertEquals(1, withSpec.getItems().size());
        assertEquals(ITEM_APPLE_85, withSpec.getItems().get(0).getInquiryItemId());
    }

    @Test
    void outOfRangeAndUnreadableValuesFallBackToManual() {
        givenOpenInquiry();
        givenItems(milk(), apple80(), apple85());
        givenWarrantyDict();

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品编码,商品名称,单价,可供量,质保\n"
                        + "P0011,蒙牛纯牛奶,面议,200,一个月\n"
                        + "P0080,红富士苹果,0,200,DAYS_7\n"
                        + "P0085,红富士苹果,999999999,0.001,30 天质保\n"), null);

        Map<Long, SupplierQuoteRecognitionDTO.Suggestion> byItem = new LinkedHashMap<>();
        dto.getItems().forEach(row -> byItem.put(row.getInquiryItemId(), row));

        SupplierQuoteRecognitionDTO.Suggestion talk = byItem.get(ITEM_MILK);
        assertNull(talk.getUnitPrice());
        assertTrue(talk.getNote().contains("单价「面议」读不成数字"));
        assertTrue(talk.getNote().contains("质保「一个月」不在选项里"));
        assertNull(talk.getWarranty());

        SupplierQuoteRecognitionDTO.Suggestion zero = byItem.get(ITEM_APPLE_80);
        assertNull(zero.getUnitPrice());
        assertTrue(zero.getNote().contains("单价不是正数"));
        assertEquals("DAYS_7", zero.getWarranty());

        SupplierQuoteRecognitionDTO.Suggestion huge = byItem.get(ITEM_APPLE_85);
        assertNull(huge.getUnitPrice());
        assertNull(huge.getMaxSupplyQuantity());
        assertTrue(huge.getNote().contains("单价超出可填上限"));
        assertTrue(huge.getNote().contains("可供量小于 0.01"));
        assertEquals("DAYS_30", huge.getWarranty());
    }

    @Test
    void priceTextKeepsUnitAndSeparators() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品名称,单价\n蒙牛纯牛奶,\"1,250.00元/箱\"\n"), null);

        assertEquals(new BigDecimal("1250.00"), dto.getItems().get(0).getUnitPrice());
    }

    /** 表格里的单价常是公式结果（8.57142857），原样回填会被输入框的位数校验挡下，供应商只能重录 */
    @Test
    void valuesBeyondTheColumnScaleAreNarrowedWithANote() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品名称,单价,可供量\n蒙牛纯牛奶,8.57142857,100.567\n"), null);

        SupplierQuoteRecognitionDTO.Suggestion row = dto.getItems().get(0);
        assertEquals(new BigDecimal("8.5714"), row.getUnitPrice());
        assertEquals(new BigDecimal("100.57"), row.getMaxSupplyQuantity());
        assertTrue(row.getNote().contains("单价按可填位数取整为 8.5714"), row.getNote());
        assertTrue(row.getNote().contains("可供量按可填位数取整为 100.57"), row.getNote());
    }

    @Test
    void duplicateRowsFillOnlyTheFirst() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品名称,单价\n蒙牛纯牛奶,3.00\n蒙牛纯牛奶,3.60\n"), null);

        assertEquals(1, dto.getItems().size());
        assertEquals(new BigDecimal("3.00"), dto.getItems().get(0).getUnitPrice());
        assertEquals(1, dto.getUnmatched().size());
        assertTrue(dto.getUnmatched().get(0).getReason().contains("只填了先出现的那行"));
    }

    @Test
    void headerWithoutPriceColumnSaysWhichColumnIsMissing() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();
        givenMappingRefused();

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("名称,说明\n蒙牛纯牛奶,现货\n"), null);

        assertEquals("SHEET", dto.getChannel());
        assertEquals("HEADER_UNREADABLE", dto.getAiReason());
        assertNull(dto.getAiTaskId());
        assertTrue(dto.getAiMessage().contains("「单价」"));
        assertTrue(dto.getItems().isEmpty());
    }

    @Test
    void headerWithoutAnyProductColumnSaysBoth() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();
        givenMappingRefused();

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("供应商,联系电话,单价\n鑫源,010,3.00\n"), null);

        assertEquals("HEADER_UNREADABLE", dto.getAiReason());
        assertNull(dto.getAiTaskId());
        assertTrue(dto.getAiMessage().contains("「商品编码」或「商品名称」"));
    }

    /**
     * 别名表认不出「Price」这类列名时，值仍然从 POI 那一格取：模型只负责指认列的位置，
     * 表头映射交付后 aiTaskId 要能带回去，否则提交时这一行永远停在待采纳
     */
    @Test
    void modelMappingRescuesHeadersTheAliasTableMisses() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();
        when(aiGateway.call(any())).thenReturn(mappingResult(List.of(
                mapping("货品代码", "productCode"),
                mapping("品项", "productName"),
                mapping("Price", "unitPrice"))));

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("货品代码,品项,Price\nP0011,蒙牛纯牛奶,3.50\n"), null);

        ArgumentCaptor<AiCallRequest> captor = ArgumentCaptor.forClass(AiCallRequest.class);
        verify(aiGateway).call(captor.capture());
        assertEquals(AiTaskType.QUOTE_SHEET_MAPPING, captor.getValue().getTask());
        assertEquals(List.of("货品代码", "品项", "Price"), captor.getValue().getPayload().get("headerSample"));
        assertFalse(captor.getValue().getPayload().containsValue("3.50"), "认列请求把单价带出境了");
        assertTrue(captor.getValue().getImageDataUrls() == null || captor.getValue().getImageDataUrls().isEmpty());

        assertEquals("SHEET", dto.getChannel());
        assertEquals("HEADER_MAPPED", dto.getAiReason());
        assertEquals(MAPPING_TASK_ID, dto.getAiTaskId());
        assertEquals(new BigDecimal("3.50"), dto.getItems().get(0).getUnitPrice());
        assertEquals(ITEM_MILK, dto.getItems().get(0).getInquiryItemId());
    }

    /** 模型把「询价数量」指到可供量上时不接：本地别名表已经拒过一次的列，换个人来指也不能进 */
    @Test
    void modelMappingCannotPutDemandQuantityIntoSupplyQuantity() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();
        when(aiGateway.call(any())).thenReturn(mappingResult(List.of(
                mapping("售价", "unitPrice"),
                mapping("询价数量", "maxSupplyQuantity"))));

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品名称,售价,询价数量\n蒙牛纯牛奶,4.20,100\n"), null);

        assertEquals("HEADER_MAPPED", dto.getAiReason());
        assertEquals(new BigDecimal("4.20"), dto.getItems().get(0).getUnitPrice());
        assertNull(dto.getItems().get(0).getMaxSupplyQuantity());
    }

    /**
     * 列认出来了但每格的值都读不成数字，供应商实际一个数都没接过来，
     * 这时把 aiTaskId 带出去只会把「上传过附件」记成「采纳过建议」
     */
    @Test
    void mappingWithoutAnyPrefilledValueIsNotCountedAsAdopted() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();
        when(aiGateway.call(any())).thenReturn(mappingResult(List.of(
                mapping("品项", "productName"),
                mapping("Price", "unitPrice"))));

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("品项,Price\n蒙牛纯牛奶,待议价\n"), null);

        assertEquals("HEADER_MAPPED", dto.getAiReason());
        assertNull(dto.getAiTaskId());
        assertNull(dto.getItems().get(0).getUnitPrice());
        assertTrue(dto.getItems().get(0).getNote().contains("读不成数字"), dto.getItems().get(0).getNote());
    }

    /** 表头原文对不上首行、目标字段不在别名表里，都算没认回来，不能凭模型的一句话改列位 */
    @Test
    void modelMappingMustMatchAnActualHeaderAndKnownTarget() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();
        when(aiGateway.call(any())).thenReturn(mappingResult(List.of(
                mapping("成本价", "unitPrice"),
                mapping("售价", "taxNo"))));

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品名称,售价\n蒙牛纯牛奶,4.20\n"), null);

        assertEquals("HEADER_UNREADABLE", dto.getAiReason());
        assertNull(dto.getAiTaskId());
        assertTrue(dto.getItems().isEmpty());
    }

    @Test
    void sheetWithoutDataRowsSaysSo() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品名称,单价\n"), null);

        assertEquals("NONE", dto.getAiReason());
        assertTrue(dto.getAiMessage().contains("第一行是表头"));
    }

    /** 一行都没认上时不逐条回显，只给一句「先把这两列填上」；能认上一行时才值得按行列出 */
    @Test
    void rowWithoutNameAndCodeStillPointsAtTheLine() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();

        SupplierQuoteRecognitionDTO mixed = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品编码,商品名称,单价\nP0011,蒙牛纯牛奶,3.00\n,,7.00\n"), null);

        assertEquals(1, mixed.getItems().size());
        assertEquals(1, mixed.getUnmatched().size());
        assertEquals("第 3 行", mixed.getUnmatched().get(0).getSourceName());
        assertTrue(mixed.getUnmatched().get(0).getReason().contains("没有商品名称也没有编码"));

        SupplierQuoteRecognitionDTO nameless = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品编码,商品名称,单价\n,,3.00\n,,7.00\n"), null);

        assertEquals("NONE", nameless.getAiReason());
        assertTrue(nameless.getAiMessage().contains("每一行都缺商品名称与编码"));
        assertTrue(nameless.getUnmatched().isEmpty());
    }

    @Test
    void imageChannelCarriesImagesAndBoundedPayload() {
        givenOpenInquiry();
        givenItems(milk(), apple80());
        givenWarrantyDict();
        when(aiGateway.call(any())).thenReturn(modelResult(
                List.of(modelRow("999", null, "蒙牛纯牛奶", "55.00", "DAYS_30")),
                List.of()));

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID, png(), null);

        ArgumentCaptor<AiCallRequest> captor = ArgumentCaptor.forClass(AiCallRequest.class);
        verify(aiGateway).call(captor.capture());
        AiCallRequest request = captor.getValue();
        assertTrue(request.getImageDataUrls().get(0).startsWith("data:image/jpeg;base64,"));
        assertEquals(ITEM_MILK, dto.getItems().get(0).getInquiryItemId());
        assertEquals("IMAGE", dto.getChannel());
        assertEquals("READY", dto.getAiReason());
        assertEquals(AI_TASK_ID, dto.getAiTaskId());

        Map<String, Object> payload = request.getPayload();
        assertEquals("XJ20261207001", payload.get("inquiryKey"));
        List<Map<String, Object>> rows = (List<Map<String, Object>>) payload.get("rows");
        assertEquals(2, rows.size());
        assertEquals(String.valueOf(ITEM_MILK), rows.get(0).get("itemKey"));
    }

    @Test
    void modelReasonTextIsReplacedByServerWording() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();
        when(aiGateway.call(any())).thenReturn(modelResult(
                List.of(),
                List.of(Map.of("sourceName", "可口可乐 330ml", "reason", "图片太糊了看不清楚"))));

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID, png(), null);

        assertEquals(1, dto.getUnmatched().size());
        assertEquals("可口可乐 330ml", dto.getUnmatched().get(0).getSourceName());
        assertEquals("图片里的这一行没对上本次询价的商品", dto.getUnmatched().get(0).getReason());
        assertTrue(dto.getItems().isEmpty());
    }

    @Test
    void imageChannelWithoutAnyRowAsksForACloserShot() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();
        when(aiGateway.call(any())).thenReturn(modelResult(List.of(), List.of()));

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID, png(), null);

        assertEquals("NONE", dto.getAiReason());
        assertTrue(dto.getAiMessage().contains("拍近一点"));
    }

    @Test
    void imageChannelFailureGivesSupplierSomethingToDo() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();
        when(aiGateway.call(any())).thenReturn(AiCallResult.fail(
                AiErrorCode.NO_MODEL, "HTTP 500 from 10.0.0.9:8000/v1/chat/completions", null));

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID, png(), null);

        assertEquals("IMAGE", dto.getChannel());
        assertEquals("NO_MODEL", dto.getAiReason());
        assertEquals("报价识别暂不可用，请先手工填写报价", dto.getAiMessage());
        assertTrue(dto.getItems().isEmpty());
    }

    /**
     * 「模型未给出依据，本次建议不交付」是 ai_task_log 给管理员看的口径，供应商看不到模型输出无从核对，
     * 只能告诉他这一步没成、下一步做什么
     */
    @Test
    void noRationaleFailureKeepsTheAuditWordingOutOfSupplierHands() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();
        when(aiGateway.call(any())).thenReturn(AiCallResult.fail(
                AiErrorCode.NO_RATIONALE, "values without rationale", null));

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID, png(), null);

        assertEquals("NO_RATIONALE", dto.getAiReason());
        assertTrue(dto.getAiMessage().contains("手工填写"), dto.getAiMessage());
        assertFalse(dto.getAiMessage().contains("依据"), dto.getAiMessage());
    }

    @Test
    void closedInquiryIsRejectedBeforeTheAttachmentIsRead() {
        InquiryOrder inquiry = new InquiryOrder();
        inquiry.setId(INQUIRY_ID);
        inquiry.setDeadline(LocalDateTime.now().minusHours(1));
        when(inquiryOrderMapper.selectById(INQUIRY_ID)).thenReturn(inquiry);

        BusinessException error = assertThrows(BusinessException.class,
                () -> support.recognize(INQUIRY_ID, SUPPLIER_ID, csv("商品名称,单价\n"), null));

        assertEquals("INQUIRY_CLOSED", error.getErrorCode());
        verifyNoInteractions(inquiryOrderItemMapper, productSupplierBindingMapper, dictService, aiGateway);
    }

    @Test
    void submittedQuoteMustBeWithdrawnFirst() {
        givenOpenInquiry();
        QuoteDTO quoted = new QuoteDTO();
        quoted.setStatus("1");
        when(quoteMapper.selectByInquiryAndSupplier(INQUIRY_ID, SUPPLIER_ID)).thenReturn(quoted);

        BusinessException error = assertThrows(BusinessException.class,
                () -> support.recognize(INQUIRY_ID, SUPPLIER_ID, csv("商品名称,单价\n"), null));

        assertEquals("QUOTE_ALREADY_SUBMITTED", error.getErrorCode());
    }

    @Test
    void missingInquiryIsNotFound() {
        when(inquiryOrderMapper.selectById(INQUIRY_ID)).thenReturn(null);

        BusinessException error = assertThrows(BusinessException.class,
                () -> support.recognize(INQUIRY_ID, SUPPLIER_ID, csv("商品名称,单价\n"), null));

        assertEquals("RESOURCE_NOT_FOUND", error.getErrorCode());
    }

    @Test
    void nothingBoundToThisSupplierStopsBeforeParsing() {
        givenOpenInquiry();
        when(inquiryOrderItemMapper.selectList(any())).thenReturn(List.of(milk()));
        when(productSupplierBindingMapper.selectList(any())).thenReturn(List.of());

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品名称,单价\n蒙牛纯牛奶,3.00\n"), null);

        assertEquals("NO_ITEMS", dto.getAiReason());
        assertTrue(dto.getAiMessage().contains("无法识别"));
        verifyNoInteractions(dictService, aiGateway);
    }

    @Test
    void attachmentGuards() {
        givenOpenInquiry();
        givenItems(milk());

        assertEquals("AI_QUOTE_FILE_EMPTY", assertThrows(BusinessException.class,
                () -> support.recognize(INQUIRY_ID, SUPPLIER_ID,
                        new MockMultipartFile("file", "a.csv", "text/csv", new byte[0]), null)).getErrorCode());

        givenWarrantyDict();
        assertEquals("AI_QUOTE_FILE_TOO_LARGE", assertThrows(BusinessException.class,
                () -> support.recognize(INQUIRY_ID, SUPPLIER_ID,
                        new MockMultipartFile("file", "a.csv", "text/csv", new byte[8 * 1024 * 1024 + 1]),
                        null)).getErrorCode());

        BusinessException unsupported = assertThrows(BusinessException.class,
                () -> support.recognize(INQUIRY_ID, SUPPLIER_ID,
                        new MockMultipartFile("file", "报价.docx", "application/vnd.openxmlformats-officedocument"
                                + ".wordprocessingml.document", "PK body".getBytes(StandardCharsets.UTF_8)), null));
        assertEquals("AI_QUOTE_FILE_UNSUPPORTED", unsupported.getErrorCode());
        assertTrue(unsupported.getMessage().contains("csv"));
        assertTrue(unsupported.getMessage().contains("PDF"));
    }

    /**
     * PDF 与图片共用同一次视觉调用，但通道要分开标：管理员在调用记录里看的是这份附件怎么进来的
     */
    @Test
    void pdfPagesGoThroughTheVisionChannel() throws IOException {
        givenOpenInquiry();
        givenItems(milk(), apple80());
        givenWarrantyDict();
        when(aiGateway.call(any())).thenReturn(modelResult(
                List.of(modelRow(String.valueOf(ITEM_MILK), null, "蒙牛纯牛奶", "55.00", "30天")),
                List.of(Map.of("sourceName", "雪碧 500ml"))));

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID, pdf(2), null);

        ArgumentCaptor<AiCallRequest> captor = ArgumentCaptor.forClass(AiCallRequest.class);
        verify(aiGateway).call(captor.capture());
        assertEquals(2, captor.getValue().getImageDataUrls().size());
        assertTrue(captor.getValue().getUserPrompt().contains("共 2 页"));
        assertEquals("PDF", dto.getChannel());
        assertEquals("READY", dto.getAiReason());
        assertNull(dto.getAiMessage());
        assertEquals("PDF 页面里的这一行没对上本次询价的商品", dto.getUnmatched().get(0).getReason());
    }

    @Test
    void pdfBeyondThePageCapSaysWhichPagesWereRead() throws IOException {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();
        when(aiGateway.call(any())).thenReturn(modelResult(
                List.of(modelRow(String.valueOf(ITEM_MILK), null, "蒙牛纯牛奶", "55.00", null)), List.of()));

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID, pdf(5), null);

        ArgumentCaptor<AiCallRequest> captor = ArgumentCaptor.forClass(AiCallRequest.class);
        verify(aiGateway).call(captor.capture());
        assertEquals(3, captor.getValue().getImageDataUrls().size());
        assertEquals("PDF", dto.getChannel());
        assertTrue(dto.getAiMessage().contains("共 5 页"), dto.getAiMessage());
        assertTrue(dto.getAiMessage().contains("只识别了前 3 页"), dto.getAiMessage());
    }

    @Test
    void pdfWithoutAnyRowDoesNotAskForACloserShot() throws IOException {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();
        when(aiGateway.call(any())).thenReturn(modelResult(List.of(), List.of()));

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID, pdf(1), null);

        assertEquals("NONE", dto.getAiReason());
        assertTrue(dto.getAiMessage().contains("PDF 页面"), dto.getAiMessage());
        assertFalse(dto.getAiMessage().contains("拍近一点"));
    }

    private static MultipartFile pdf(int pages) throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            for (int index = 0; index < pages; index++) {
                document.addPage(new PDPage(PDRectangle.A4));
            }
            document.save(buffer);
            return new MockMultipartFile("file", "报价单.pdf", "application/pdf", buffer.toByteArray());
        }
    }

    @Test
    void blobNameFallsBackToDeclaredExtensionThenContentType() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();
        String body = "商品名称,单价\n蒙牛纯牛奶,3.00\n";

        SupplierQuoteRecognitionDTO declared = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                new MockMultipartFile("file", "blob", null, body.getBytes(StandardCharsets.UTF_8)), "csv");
        assertEquals("SHEET", declared.getChannel());

        SupplierQuoteRecognitionDTO byMime = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                new MockMultipartFile("file", "8f3a2b", "text/csv", body.getBytes(StandardCharsets.UTF_8)), null);
        assertEquals("SHEET", byMime.getChannel());
        assertEquals(new BigDecimal("3.00"), byMime.getItems().get(0).getUnitPrice());
    }

    @Test
    void remarkIsCutToTheColumnLimit() {
        givenOpenInquiry();
        givenItems(milk());
        givenWarrantyDict();
        String longRemark = "无".repeat(600);

        SupplierQuoteRecognitionDTO dto = support.recognize(INQUIRY_ID, SUPPLIER_ID,
                csv("商品名称,单价,备注\n蒙牛纯牛奶,3.00," + longRemark + "\n"), null);

        assertEquals(500, dto.getItems().get(0).getRemark().length());
    }

    private void givenOpenInquiry() {
        InquiryOrder inquiry = new InquiryOrder();
        inquiry.setId(INQUIRY_ID);
        inquiry.setInquiryNo("XJ20261207001");
        inquiry.setDeadline(LocalDateTime.now().plusDays(1));
        when(inquiryOrderMapper.selectById(INQUIRY_ID)).thenReturn(inquiry);
    }

    private void givenItems(InquiryOrderItem... items) {
        when(inquiryOrderItemMapper.selectList(any())).thenReturn(List.of(items));
        List<ProductSupplierBinding> bindings = new ArrayList<>();
        for (InquiryOrderItem item : items) {
            ProductSupplierBinding binding = new ProductSupplierBinding();
            binding.setProductId(item.getProductId());
            binding.setSupplierId(SUPPLIER_ID);
            binding.setStatus("0");
            bindings.add(binding);
        }
        when(productSupplierBindingMapper.selectList(any())).thenReturn(bindings);
    }

    private void givenWarrantyDict() {
        when(dictService.getItems("warranty_plan")).thenReturn(List.of(
                dictItem("无质保", "NONE"),
                dictItem("7 天质保", "DAYS_7"),
                dictItem("30 天质保", "DAYS_30"),
                dictItem("一年质保", "YEAR_1")));
    }

    private static DictItemDTO dictItem(String label, String code) {
        DictItemDTO item = new DictItemDTO();
        item.setItemLabel(label);
        item.setItemValue(code);
        item.setItemCode(code);
        return item;
    }

    private static InquiryOrderItem milk() {
        return item(ITEM_MILK, 11L, "P0011", "蒙牛纯牛奶", "250ml*24盒", "箱");
    }

    private static InquiryOrderItem apple80() {
        return item(ITEM_APPLE_80, 21L, "P0080", "红富士苹果", "80mm", "斤");
    }

    private static InquiryOrderItem apple85() {
        return item(ITEM_APPLE_85, 22L, "P0085", "红富士苹果", "85mm", "斤");
    }

    private static InquiryOrderItem item(Long id, Long productId, String code, String name,
                                         String spec, String unit) {
        InquiryOrderItem item = new InquiryOrderItem();
        item.setId(id);
        item.setInquiryId(INQUIRY_ID);
        item.setProductId(productId);
        item.setProductCode(code);
        item.setProductName(name);
        item.setSpecification(spec);
        item.setUnit(unit);
        item.setQuantity(new BigDecimal("100"));
        return item;
    }

    private static MockMultipartFile csv(String content) {
        return new MockMultipartFile("file", "报价单.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
    }

    /** 图片通道要过真实解码与重编码，这里给一张最小的 PNG */
    private static MultipartFile png() {
        try {
            BufferedImage image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            ImageIO.write(image, "png", buffer);
            return new MockMultipartFile("file", "价目表.png", "image/png", buffer.toByteArray());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static AiCallResult modelResult(List<?> items, List<?> unmatched) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("items", items);
        values.put("unmatched", unmatched);
        return AiCallResult.builder()
                .success(true)
                .aiTaskId(AI_TASK_ID)
                .values(values)
                .build();
    }

    /** 表头映射的出参只有 mappings：rationale 与 unmatched 都在网关按 outputFields 剔掉了 */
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

    /** 关闸、没配模型、模型答非所问都走这一条：表格通道不能因为 AI 不可用就报不了价 */
    private void givenMappingRefused() {
        when(aiGateway.call(any())).thenReturn(AiCallResult.fail(AiErrorCode.AI_DISABLED, null, null));
    }

    private static Map<String, Object> modelRow(String itemKey, String code, String name,
                                                String price, String warranty) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("itemKey", itemKey);
        row.put("productCode", code);
        row.put("productName", name);
        row.put("unitPrice", price);
        row.put("warranty", warranty);
        return row;
    }
}
