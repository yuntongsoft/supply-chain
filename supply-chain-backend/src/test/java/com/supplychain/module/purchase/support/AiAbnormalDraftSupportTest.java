package com.supplychain.module.purchase.support;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiCallResult;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.purchase.dto.AiAbnormalDraftDTO;
import com.supplychain.module.purchase.dto.SupplierAbnormalDraftDTO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderAbnormalMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.system.dto.AiDraftDTO;
import com.supplychain.module.system.service.AiTaskLogQueryService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 异常处理草稿的三条口径：出境键只能是登记表里那几个、收件人联系方式一个都不许出现，
 * 归类与处置方式只在系统清单内取值，以及任何分支都不写业务表。
 * 出境键写死字面量是故意的——payload 形状变了而白名单没跟着改，这里就该变红。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class AiAbnormalDraftSupportTest {

    private static final long ABNORMAL_ID = 50L;
    private static final long ORDER_ID = 900L;
    private static final long STORE_ID = 1L;
    private static final long SUPPLIER_ID = 30L;
    private static final long DRAFT_ID = 8801L;

    /** 管理端出境键，含两份受控清单 */
    private static final Set<String> ADMIN_KEYS = Set.of("abnormalKey", "abnormalType", "abnormalTypeOptions",
            "abnormalDesc", "orderKey", "itemCount", "handleMethodOptions");

    /** 供应商端不带我方处置手段清单 */
    private static final Set<String> SUPPLIER_KEYS = Set.of("abnormalKey", "abnormalType", "abnormalDesc",
            "orderKey", "itemCount");

    private static final String DRAFT_TEXT = """
            【异常归类】数量短缺
            【处理建议】部分退款：实收比订单少约两成，按缺失量退款即可，不必整单终止
            【回复草稿】贵方 12 月 3 日报送的土豆存在短缺，我方已核对签收单，
            请在三个工作日内确认补差方案。
            """;

    @Mock
    private PurchaseOrderAbnormalMapper abnormalMapper;
    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;
    @Mock
    private PurchaseOrderItemMapper purchaseOrderItemMapper;
    @Mock
    private AiGateway aiGateway;
    @Mock
    private AiTaskLogQueryService aiTaskLogQueryService;

    private AiAbnormalDraftSupport support;

    /** 脱离 MyBatis-Plus 容器时 lambda 列缓存不会装填，渲染条件片段会抛「can not find lambda cache」 */
    @BeforeAll
    static void installColumnCache() {
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), PurchaseOrderItem.class));
    }

    @BeforeEach
    void setUp() {
        support = new AiAbnormalDraftSupport(abnormalMapper, purchaseOrderMapper, purchaseOrderItemMapper,
                aiGateway, aiTaskLogQueryService);
    }

    @Test
    void adminRequestCarriesOnlyRegisteredKeysAndBothControlledLists() {
        givenAbnormal(StatusEnum.AbnormalType.QUANTITY_SHORTAGE.getCode(),
                StatusEnum.AbnormalStatus.PENDING.getCode(), "实收比订单少 20%，联系过司机");
        givenOrder();
        givenItemCount(3);
        givenCall(AiCallResult.builder().success(true).text(DRAFT_TEXT).aiTaskId(DRAFT_ID).model("本地模型").build());

        AiAbnormalDraftDTO dto = support.generate(ABNORMAL_ID);

        AiCallRequest request = capturedRequest();
        assertEquals(AiTaskType.ABNORMAL_REPLY, request.getTask());
        assertEquals(AiEnd.ADMIN, request.getEnd());
        // 回查按工单不按采购单：一张单可能有多条异常
        assertEquals(AiBizType.PURCHASE_ABNORMAL, request.getBizType());
        assertEquals(ABNORMAL_ID, request.getBizId().longValue());
        assertEquals(STORE_ID, request.getStoreId().longValue());
        assertEquals(SUPPLIER_ID, request.getSupplierId().longValue());
        assertEquals(ADMIN_KEYS, request.getPayload().keySet());
        assertEquals(List.of("质量问题", "数量短缺", "错发商品", "延迟配送", "逾期未配货", "逾期未发货",
                "价格争议", "其他异常"), request.getPayload().get("abnormalTypeOptions"));
        assertEquals(List.of("线上沟通解决", "终止并重新采购", "部分退款", "全额退款", "赔偿处理"),
                request.getPayload().get("handleMethodOptions"));
        assertEquals("ABN50", request.getPayload().get("abnormalKey"));
        // 单号只用于让模型分清是哪张单，带业务日期的真实编号没有增量信息却会带出内部编号规则
        assertEquals("PO900", request.getPayload().get("orderKey"));

        assertEquals("READY", dto.getAiReason());
        assertEquals(DRAFT_ID, dto.getAiTaskId().longValue());
        assertEquals(StatusEnum.AbnormalType.QUANTITY_SHORTAGE.getCode(), dto.getSuggestedCategory());
        assertEquals(Integer.parseInt(StatusEnum.AbnormalHandleMethod.PARTIAL_REFUND.getCode()),
                dto.getSuggestedHandleMethod().intValue());
        assertTrue(dto.getReplyDraft().startsWith("贵方"));
        assertTrue(dto.getReplyDraft().contains("\n请在三个工作日"));
        // 起草只读不写：业务表一个 UPDATE 都不许碰，发送留给既有处理接口
        verify(abnormalMapper, never()).updateById(any(PurchaseOrderAbnormal.class));
    }

    @Test
    void supplierRequestDropsOurRemedyLists() {
        givenAbnormal(StatusEnum.AbnormalType.DELAY_DELIVERY.getCode(),
                StatusEnum.AbnormalStatus.ESCALATED.getCode(), "延迟两天，门店催了");
        givenOrder();
        givenItemCount(2);
        givenCall(AiCallResult.builder().success(true).text(DRAFT_TEXT).aiTaskId(DRAFT_ID).build());

        SupplierAbnormalDraftDTO dto = draftAsSupplier(SUPPLIER_ID);

        AiCallRequest request = capturedRequest();
        assertEquals(AiEnd.SUPPLIER, request.getEnd());
        assertEquals(SUPPLIER_KEYS, request.getPayload().keySet());
        assertTrue(request.getPayload().values().stream().noneMatch(List.class::isInstance),
                "我方处置方式与归类清单不该出现在发给对方的 prompt 里");

        assertEquals("READY", dto.getAiReason());
        assertEquals(DRAFT_ID, dto.getAiTaskId().longValue());
        assertTrue(dto.getReplyDraft().contains("补差"));
        assertNotNull(dto.getGeneratedTime());
    }

    /** 供应商只在待处理与已升级两种状态下能提交响应，处理中起草的回复提交不进去 */
    @Test
    void supplierSkipsTheCallWhenOurSideIsAlreadyHandlingIt() {
        givenAbnormal(StatusEnum.AbnormalType.DELAY_DELIVERY.getCode(),
                StatusEnum.AbnormalStatus.PROCESSING.getCode(), "延迟两天，门店催了");
        givenOrder();
        givenItemCount(2);

        SupplierAbnormalDraftDTO dto = draftAsSupplier(SUPPLIER_ID);

        assertEquals("NONE", dto.getAiReason());
        assertTrue(dto.getAiMessage().contains("不需要再回复"));
        verify(aiGateway, never()).call(any());
    }

    /** 门店上报的异常只涉及本店明细，按整单计数会把别的门店的行数报进 prompt */
    @Test
    @SuppressWarnings("unchecked")
    void itemCountIsScopedToTheAbnormalStore() {
        givenAbnormal(StatusEnum.AbnormalType.QUALITY_ISSUE.getCode(),
                StatusEnum.AbnormalStatus.PENDING.getCode(), "两袋受潮");
        givenOrder();
        givenItemCount(3);
        givenCall(AiCallResult.builder().success(true).text(DRAFT_TEXT).build());
        support.generate(ABNORMAL_ID);

        givenOrderWideAbnormal(StatusEnum.AbnormalStatus.PENDING.getCode(), "整单质量问题");
        support.generate(ABNORMAL_ID);

        ArgumentCaptor<Wrapper<PurchaseOrderItem>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(purchaseOrderItemMapper, times(2)).selectCount(wrapperCaptor.capture());
        List<Wrapper<PurchaseOrderItem>> wrappers = wrapperCaptor.getAllValues();
        // 条件片段是懒解析的，不渲染一次 SQL 就看不到 store_id 这一列进没进
        assertTrue(((LambdaQueryWrapper<PurchaseOrderItem>) wrappers.get(0)).getSqlSegment().contains("store_id"));
        assertFalse(((LambdaQueryWrapper<PurchaseOrderItem>) wrappers.get(1)).getSqlSegment().contains("store_id"));

        ArgumentCaptor<AiCallRequest> requestCaptor = ArgumentCaptor.forClass(AiCallRequest.class);
        verify(aiGateway, times(2)).call(requestCaptor.capture());
        assertEquals(3, requestCaptor.getAllValues().get(0).getPayload().get("itemCount"));
    }

    @Test
    void blankDescriptionAndClosedTicketSkipTheCall() {
        givenAbnormal(StatusEnum.AbnormalType.OTHER.getCode(),
                StatusEnum.AbnormalStatus.PENDING.getCode(), "  ");
        givenOrder();
        givenItemCount(1);

        AiAbnormalDraftDTO noDesc = support.generate(ABNORMAL_ID);

        assertEquals("NONE", noDesc.getAiReason());
        assertTrue(noDesc.getAiMessage().contains("异常描述为空"));

        givenAbnormal(StatusEnum.AbnormalType.OTHER.getCode(),
                StatusEnum.AbnormalStatus.RESOLVED.getCode(), "已处理");
        AiAbnormalDraftDTO closed = support.generate(ABNORMAL_ID);

        assertEquals("NONE", closed.getAiReason());
        assertTrue(closed.getAiMessage().contains("已结案"));
        // 不调用模型也要把工单本身带回去，弹窗不能变成空白
        assertEquals(ABNORMAL_ID, closed.getAbnormalId().longValue());
        assertEquals(ORDER_ID, closed.getOrderId().longValue());
        assertEquals("PO-900", closed.getOrderNo());
        verify(aiGateway, never()).call(any());
    }

    /** 上游失败只落到 aiReason/aiMessage，接口照常返回，处理弹窗要继续手工填写 */
    @Test
    void gatewayFailureDegradesToErrorCodeAndKeepsTaskIdForTrace() {
        givenAbnormal(StatusEnum.AbnormalType.QUALITY_ISSUE.getCode(),
                StatusEnum.AbnormalStatus.PENDING.getCode(), "有烂果");
        givenOrder();
        givenItemCount(4);
        givenCall(AiCallResult.fail(AiErrorCode.NO_MODEL, null, DRAFT_ID));

        AiAbnormalDraftDTO dto = support.generate(ABNORMAL_ID);

        assertEquals(AiErrorCode.NO_MODEL.name(), dto.getAiReason());
        assertEquals(AiErrorCode.NO_MODEL.getMessage(), dto.getAiMessage());
        assertEquals(DRAFT_ID, dto.getAiTaskId().longValue());
        assertNull(dto.getReplyDraft());
        verify(abnormalMapper, never()).updateById(any(PurchaseOrderAbnormal.class));
    }

    /** 模型发明一个系统里没有的类型时宁可不预选：错归类比没有建议更糟 */
    @Test
    void inventedCategoryIsDroppedButRestStillDelivered() {
        givenAbnormal(StatusEnum.AbnormalType.QUALITY_ISSUE.getCode(),
                StatusEnum.AbnormalStatus.PENDING.getCode(), "外包装破了");
        givenOrder();
        givenItemCount(4);
        givenCall(AiCallResult.builder().success(true)
                .text("""
                        【异常归类】商品破损
                        【处理建议】线上沟通解决：请供应商下次加固包装
                        【回复草稿】请贵方加强出厂包装检查。
                        """).build());

        AiAbnormalDraftDTO dto = support.generate(ABNORMAL_ID);

        assertNull(dto.getSuggestedCategory());
        assertNull(dto.getSuggestedCategoryLabel());
        // 面板要说明「当前是什么」，这一行取工单原值而不是建议值
        assertEquals("质量问题", dto.getCurrentCategoryLabel());
        assertEquals(Integer.parseInt(StatusEnum.AbnormalHandleMethod.ONLINE_COMMUNICATION.getCode()),
                dto.getSuggestedHandleMethod().intValue());
        assertTrue(dto.getReplyDraft().contains("包装"));
    }

    /** 建议里点了两种处置方式时不猜，让采购员按说明自己选 */
    @Test
    void adviceNamingTwoRemediesLeavesPreselectEmpty() {
        givenAbnormal(StatusEnum.AbnormalType.DELAY_DELIVERY.getCode(),
                StatusEnum.AbnormalStatus.ESCALATED.getCode(), "迟到三天");
        givenOrder();
        givenItemCount(4);
        givenCall(AiCallResult.builder().success(true)
                .text("""
                        【异常归类】延迟配送
                        【处理建议】可先线上沟通解决，若当日仍不发货再全额退款
                        【回复草稿】请贵方今日内答复。
                        """).build());

        AiAbnormalDraftDTO dto = support.generate(ABNORMAL_ID);

        assertEquals(StatusEnum.AbnormalType.DELAY_DELIVERY.getCode(), dto.getSuggestedCategory());
        assertNull(dto.getSuggestedHandleMethod());
        assertTrue(dto.getAdvice().contains("全额退款"));
    }

    /** 第一个标记前的任务复述不进正文；带列表符号的标记行仍要认出来 */
    @Test
    void preambleBeforeFirstMarkIsIgnoredAndBulletedMarkStillStartsASection() {
        givenAbnormal(StatusEnum.AbnormalType.PRICE_DISPUTE.getCode(),
                StatusEnum.AbnormalStatus.PENDING.getCode(), "结算价比报价高");
        givenOrder();
        givenItemCount(2);
        givenCall(AiCallResult.builder().success(true)
                .text("好的，我按格式回答。\n\n【异常归类】价格争议\n【处理建议】线上沟通解决\n- 【回复草稿】请贵方核对报价单。")
                .build());

        AiAbnormalDraftDTO dto = support.generate(ABNORMAL_ID);

        assertEquals(StatusEnum.AbnormalType.PRICE_DISPUTE.getCode(), dto.getSuggestedCategory());
        assertEquals("线上沟通解决", dto.getAdvice());
        assertEquals("请贵方核对报价单。", dto.getReplyDraft());
    }

    @Test
    void supplierCannotDraftForAnotherSuppliersTicket() {
        givenAbnormal(StatusEnum.AbnormalType.QUALITY_ISSUE.getCode(),
                StatusEnum.AbnormalStatus.PENDING.getCode(), "有烂果");
        givenOrder();
        givenItemCount(1);

        BusinessException error = assertThrows(BusinessException.class, () -> draftAsSupplier(99L));

        // 与响应接口同一口径报「不存在」，不暴露这张工单归谁
        assertEquals("ABNORMAL_NOT_FOUND", error.getErrorCode());
        verify(aiGateway, never()).call(any());
    }

    @Test
    void nonSupplierSessionCannotDraft() {
        BusinessException error = assertThrows(BusinessException.class, () -> draftAsSupplier(null));

        assertEquals("PERMISSION_DENIED", error.getErrorCode());
    }

    @Test
    void missingAbnormalStillReportsNotFound() {
        BusinessException error = assertThrows(BusinessException.class, () -> support.generate(ABNORMAL_ID));

        assertEquals("ABNORMAL_NOT_FOUND", error.getErrorCode());
    }

    /** 重开弹窗走回查：正文落在 rationale 列，按同样的段标记重解析，且不再产生新调用 */
    @Test
    void readBackReparsesStoredRationaleWithoutNewCall() {
        givenAbnormal(StatusEnum.AbnormalType.QUANTITY_SHORTAGE.getCode(),
                StatusEnum.AbnormalStatus.PENDING.getCode(), "实收少两成");
        givenOrder();
        givenItemCount(3);
        when(aiTaskLogQueryService.latestDraft(
                AiTaskType.ABNORMAL_REPLY, AiBizType.PURCHASE_ABNORMAL, ABNORMAL_ID, AiEnd.ADMIN))
                .thenReturn(AiDraftDTO.builder().logId(DRAFT_ID).rationale(DRAFT_TEXT)
                        .model("本地模型").confidence(new BigDecimal("0.60")).generatedTime(LocalDateTime.now())
                        .build());

        AiAbnormalDraftDTO dto = support.latest(ABNORMAL_ID);

        assertEquals("READY", dto.getAiReason());
        assertEquals(DRAFT_ID, dto.getAiTaskId().longValue());
        assertEquals(StatusEnum.AbnormalType.QUANTITY_SHORTAGE.getCode(), dto.getSuggestedCategory());
        assertEquals(Integer.parseInt(StatusEnum.AbnormalHandleMethod.PARTIAL_REFUND.getCode()),
                dto.getSuggestedHandleMethod().intValue());
        assertTrue(dto.getReplyDraft().startsWith("贵方"));
        verify(aiGateway, never()).call(any());
    }

    /** 关闸或没有历史草稿时回查给 NONE，工单照常返回，弹窗不能变空白 */
    @Test
    void readBackWithoutDraftIsNoneNotFailure() {
        givenAbnormal(StatusEnum.AbnormalType.QUANTITY_SHORTAGE.getCode(),
                StatusEnum.AbnormalStatus.PENDING.getCode(), "实收少两成");
        givenOrder();
        givenItemCount(3);
        when(aiTaskLogQueryService.latestDraft(
                AiTaskType.ABNORMAL_REPLY, AiBizType.PURCHASE_ABNORMAL, ABNORMAL_ID, AiEnd.ADMIN))
                .thenReturn(null);

        AiAbnormalDraftDTO dto = support.latest(ABNORMAL_ID);

        assertEquals("NONE", dto.getAiReason());
        assertNull(dto.getAiTaskId());
        assertEquals(ABNORMAL_ID, dto.getAbnormalId().longValue());
        assertEquals(AiTaskType.ABNORMAL_REPLY.getRisk().name(), dto.getRiskLevel());
    }

    private void givenAbnormal(String type, String status, String description) {
        when(abnormalMapper.selectById(ABNORMAL_ID))
                .thenReturn(abnormal(type, STORE_ID, status, description));
    }

    private void givenOrderWideAbnormal(String status, String description) {
        when(abnormalMapper.selectById(ABNORMAL_ID))
                .thenReturn(abnormal(StatusEnum.AbnormalType.OTHER.getCode(), null, status, description));
    }

    private PurchaseOrderAbnormal abnormal(String type, Long storeId, String status, String description) {
        PurchaseOrderAbnormal abnormal = new PurchaseOrderAbnormal();
        abnormal.setId(ABNORMAL_ID);
        abnormal.setOrderId(ORDER_ID);
        abnormal.setStoreId(storeId);
        abnormal.setAbnormalType(type);
        abnormal.setAbnormalStatus(status);
        abnormal.setDescription(description);
        return abnormal;
    }

    private void givenOrder() {
        PurchaseOrder order = new PurchaseOrder();
        order.setId(ORDER_ID);
        order.setOrderNo("PO-900");
        order.setSupplierId(SUPPLIER_ID);
        when(purchaseOrderMapper.selectById(ORDER_ID)).thenReturn(order);
    }

    private void givenItemCount(int count) {
        when(purchaseOrderItemMapper.selectCount(any())).thenReturn((long) count);
    }

    private void givenCall(AiCallResult result) {
        when(aiGateway.call(any())).thenReturn(result);
    }

    /** 供应商 ID 取自会话，与异常查询同一口径 */
    private SupplierAbnormalDraftDTO draftAsSupplier(Long supplierId) {
        SupplierAccount account = supplierId == null ? null : supplierAccount(supplierId);
        SaSession session = mock(SaSession.class);
        when(session.get("account")).thenReturn(account);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::getTokenSession).thenReturn(session);
            return support.supplierDraft(ABNORMAL_ID);
        }
    }

    private SupplierAccount supplierAccount(Long supplierId) {
        SupplierAccount account = new SupplierAccount();
        account.setSupplierId(supplierId);
        return account;
    }

    private AiCallRequest capturedRequest() {
        ArgumentCaptor<AiCallRequest> captor = ArgumentCaptor.forClass(AiCallRequest.class);
        verify(aiGateway).call(captor.capture());
        return captor.getValue();
    }
}
