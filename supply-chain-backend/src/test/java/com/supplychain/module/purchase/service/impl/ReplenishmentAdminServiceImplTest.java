package com.supplychain.module.purchase.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.ai.AiDraftPipeline;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.mapper.ProductCategoryMapper;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.purchase.dto.ReplenishmentPolicyDTO;
import com.supplychain.module.purchase.dto.ReplenishmentSuggestionAdminDTO;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import com.supplychain.module.purchase.entity.ReplenishmentPolicy;
import com.supplychain.module.purchase.entity.ReplenishmentSuggestion;
import com.supplychain.module.purchase.mapper.PurchaseRequestMapper;
import com.supplychain.module.purchase.mapper.ReplenishmentPolicyMapper;
import com.supplychain.module.purchase.mapper.ReplenishmentSuggestionMapper;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport;
import com.supplychain.module.purchase.support.ReplenishmentPolicySupport;
import com.supplychain.module.purchase.vo.ReplenishmentPolicySaveVO;
import com.supplychain.module.purchase.vo.ReplenishmentQueryVO;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 管理端忽略与策略维护的边界：冷却天数取生效策略而非写死；已处置的行不能被再次忽略；
 * 同一范围只允许一条策略；全局策略不校验范围对象并把 scope_id 归一为 0；
 * 数据不足的行要说清缺的是供货周期还是销售天数。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class ReplenishmentAdminServiceImplTest {

    private static final long SUGGESTION_ID = 21L;
    private static final long STORE_ID = 1L;
    private static final long PRODUCT_ID = 100L;
    private static final long CATEGORY_ID = 5L;

    @Mock
    private ReplenishmentSuggestionMapper suggestionMapper;
    @Mock
    private ReplenishmentPolicyMapper policyMapper;
    @Mock
    private ProductMapper productMapper;
    @Mock
    private ProductCategoryMapper categoryMapper;
    @Mock
    private StoreMapper storeMapper;
    @Mock
    private PurchaseRequestMapper purchaseRequestMapper;
    @Mock
    private AiDraftPipeline draftPipeline;

    private ReplenishmentAdminServiceImpl service;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, ReplenishmentSuggestion.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, ReplenishmentPolicy.class));
    }

    @BeforeEach
    void setUp() {
        service = new ReplenishmentAdminServiceImpl(suggestionMapper, policyMapper, productMapper,
                categoryMapper, storeMapper, purchaseRequestMapper, new ReplenishmentPolicySupport(), draftPipeline);
    }

    @Test
    void ignoreUsesCooldownOfEffectiveProductPolicy() {
        when(suggestionMapper.selectById(SUGGESTION_ID))
                .thenReturn(suggestion(ReplenishmentSuggestion.STATUS_PENDING));
        when(policyMapper.selectList(any()))
                .thenReturn(List.of(policy(3, PRODUCT_ID, 3, 1)));
        Product product = new Product();
        product.setCategoryId(CATEGORY_ID);
        when(productMapper.selectById(PRODUCT_ID)).thenReturn(product);
        when(suggestionMapper.update(isNull(), any())).thenReturn(1);

        service.ignore(SUGGESTION_ID);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<ReplenishmentSuggestion>> captor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(suggestionMapper).update(isNull(), captor.capture());
        LambdaUpdateWrapper<ReplenishmentSuggestion> wrapper = captor.getValue();
        assertTrue(wrapper.getSqlSet().contains("ignored_until"));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(ReplenishmentSuggestion.STATUS_IGNORED));
        // 商品级策略冷却 3 天，不能被全局默认的 7 天覆盖
        assertTrue(wrapper.getParamNameValuePairs().containsValue(LocalDate.now().plusDays(3)));
    }

    @Test
    void settledSuggestionMustNotBeIgnoredAgain() {
        when(suggestionMapper.selectById(SUGGESTION_ID))
                .thenReturn(suggestion(ReplenishmentSuggestion.STATUS_ADOPTED));

        BusinessException error = assertThrows(BusinessException.class, () -> service.ignore(SUGGESTION_ID));
        assertEquals("SUGGESTION_NOT_PENDING", error.getErrorCode());
        verify(suggestionMapper, never()).update(any(), any());
    }

    @Test
    void duplicatePolicyScopeMustBeRejectedBeforeInsert() {
        when(storeMapper.selectById(STORE_ID)).thenReturn(new Store());
        when(policyMapper.selectCount(any())).thenReturn(1L);

        BusinessException error = assertThrows(BusinessException.class, () -> service.savePolicy(saveVO(1, STORE_ID)));
        assertEquals("POLICY_DUPLICATED", error.getErrorCode());
        verify(policyMapper, never()).insert(any(ReplenishmentPolicy.class));
    }

    @Test
    void globalPolicySkipsScopeCheckAndNormalizesScopeId() {
        when(policyMapper.selectCount(any())).thenReturn(0L);
        when(policyMapper.insert(any(ReplenishmentPolicy.class))).thenReturn(1);

        service.savePolicy(saveVO(0, 999L));

        ArgumentCaptor<ReplenishmentPolicy> captor = ArgumentCaptor.forClass(ReplenishmentPolicy.class);
        verify(policyMapper).insert(captor.capture());
        assertEquals(0, captor.getValue().getScopeType());
        assertEquals(0L, captor.getValue().getScopeId());
    }

    /** 引擎只按 90/95 两档取 Z 系数，存 92 只会让列表显示一个不改变算量的百分比 */
    @Test
    void serviceLevelOutsideTheTwoTiersIsRejected() {
        ReplenishmentPolicySaveVO vo = saveVO(0, 0L);
        vo.setServiceLevel(new BigDecimal("92"));

        BusinessException error = assertThrows(BusinessException.class, () -> service.savePolicy(vo));
        assertEquals("INVALID_POLICY", error.getErrorCode());
        verify(policyMapper, never()).insert(any(ReplenishmentPolicy.class));
    }

    @Test
    void listedPoliciesCarryResolvedScopeNames() {
        when(policyMapper.selectList(any())).thenReturn(List.of(policy(0, 0L, 7, 1),
                policy(1, STORE_ID, 7, 1)));
        Store store = new Store();
        store.setId(STORE_ID);
        store.setStoreName("城东门店");
        when(storeMapper.selectBatchIds(any())).thenReturn(List.of(store));

        List<ReplenishmentPolicyDTO> policies = service.listPolicies();

        assertEquals("全部商品", policies.get(0).getScopeName());
        assertEquals("城东门店", policies.get(1).getScopeName());
    }

    @Test
    void dataInsufficientRowsSayWhatIsMissing() {
        ReplenishmentSuggestion noLead = suggestion(ReplenishmentSuggestion.STATUS_INSUFFICIENT);
        ReplenishmentSuggestion shortHistory = suggestion(ReplenishmentSuggestion.STATUS_INSUFFICIENT);
        shortHistory.setLeadDays(3);
        ReplenishmentSuggestion pending = suggestion(ReplenishmentSuggestion.STATUS_PENDING);
        Page<ReplenishmentSuggestion> selected = new Page<>(1, 10);
        selected.setRecords(List.of(noLead, shortHistory, pending));
        selected.setTotal(3);
        when(suggestionMapper.selectPage(any(), any())).thenReturn(selected);

        List<ReplenishmentSuggestionAdminDTO> rows =
                service.page(new PageParam(), new ReplenishmentQueryVO()).getRecords();

        // 缺供货周期与缺销售天数要做的动作不同，不能都只写「数据不足」
        assertTrue(rows.get(0).getStatusHint().startsWith("缺供货周期"), rows.get(0).getStatusHint());
        assertEquals("首次销售不足 " + ReplenishmentDemandSupport.MIN_HISTORY_DAYS + " 天，算不出日均需求",
                rows.get(1).getStatusHint());
        assertNull(rows.get(2).getStatusHint());
    }

    @Test
    void reasonStaysOutOfTheListWhenTheTaskIsSwitchedOff() {
        ReplenishmentSuggestion row = suggestion(ReplenishmentSuggestion.STATUS_PENDING);
        row.setReason("按近 28 天日均用量，现有可用量不足");
        Page<ReplenishmentSuggestion> selected = new Page<>(1, 10);
        selected.setRecords(List.of(row));
        selected.setTotal(1);
        when(suggestionMapper.selectPage(any(), any())).thenReturn(selected);
        when(draftPipeline.enabled(AiTaskType.REPLENISHMENT)).thenReturn(false);

        List<ReplenishmentSuggestionAdminDTO> rows =
                service.page(new PageParam(), new ReplenishmentQueryVO()).getRecords();

        assertNull(rows.get(0).getReason());
    }

    /** 导出不分页，取数没有上限就是一次全表载入内存；多取一行只为判断要不要在文件里写明被截断 */
    @Test
    void exportFetchCarriesARowCap() throws Exception {
        when(suggestionMapper.selectList(any())).thenReturn(List.of());

        service.export(new ReplenishmentQueryVO(), new ByteArrayOutputStream());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<ReplenishmentSuggestion>> captor =
                ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(suggestionMapper).selectList(captor.capture());
        assertTrue(captor.getValue().getSqlSegment().contains("LIMIT 5001"), captor.getValue().getSqlSegment());
    }

    /**
     * 大多数建议行还没有对应的要货单，requestStatus 就是空，而标签表与失效判定用的都是不可变集合：
     * 少一次判空就是一次 500，且只有导出会走到（列表页不拼这两列）。
     */
    @Test
    void exportToleratesRowsWithoutAPurchaseRequest() throws Exception {
        ReplenishmentSuggestion pending = suggestion(ReplenishmentSuggestion.STATUS_PENDING);
        ReplenishmentSuggestion orphan = suggestion(ReplenishmentSuggestion.STATUS_ADOPTED);
        orphan.setId(22L);
        orphan.setRequestId(77L);
        ReplenishmentSuggestion withdrawn = suggestion(ReplenishmentSuggestion.STATUS_ADOPTED);
        withdrawn.setId(23L);
        withdrawn.setRequestId(78L);
        when(suggestionMapper.selectList(any())).thenReturn(List.of(pending, orphan, withdrawn));
        when(storeMapper.selectBatchIds(any())).thenReturn(List.of());
        when(productMapper.selectBatchIds(any())).thenReturn(List.of());
        when(purchaseRequestMapper.selectBatchIds(any())).thenReturn(List.of(request(78L, "3")));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.export(new ReplenishmentQueryVO(), out);

        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = workbook.getSheetAt(0);
            assertEquals("待处理", cell(sheet, 1, 15));
            assertEquals("", cell(sheet, 1, 18));
            // 要货单查不到不等于被驳回：既不能报「已失效」，更不能因为 null 键崩在这一行
            assertEquals("已采纳", cell(sheet, 2, 15));
            assertEquals("", cell(sheet, 2, 18));
            assertEquals("已采纳（PR20261207001） 已失效", cell(sheet, 3, 15));
            assertEquals("已撤回", cell(sheet, 3, 18));
        }
    }

    private ReplenishmentSuggestion suggestion(int status) {
        ReplenishmentSuggestion row = new ReplenishmentSuggestion();
        row.setId(SUGGESTION_ID);
        row.setStoreId(STORE_ID);
        row.setProductId(PRODUCT_ID);
        row.setStatus(status);
        return row;
    }

    private PurchaseRequest request(long id, String status) {
        PurchaseRequest request = new PurchaseRequest();
        request.setId(id);
        request.setRequestNo("PR20261207001");
        request.setStatus(status);
        return request;
    }

    private static String cell(Sheet sheet, int row, int col) {
        return sheet.getRow(row).getCell(col).getStringCellValue();
    }

    private ReplenishmentPolicy policy(int scopeType, long scopeId, int cooldownDays, int enabled) {
        ReplenishmentPolicy policy = new ReplenishmentPolicy();
        policy.setScopeType(scopeType);
        policy.setScopeId(scopeId);
        policy.setLookbackDays(28);
        policy.setReviewDays(7);
        policy.setServiceLevel(new BigDecimal("90"));
        policy.setIgnoreCooldownDays(cooldownDays);
        policy.setEnabled(enabled);
        return policy;
    }

    private ReplenishmentPolicySaveVO saveVO(int scopeType, Long scopeId) {
        ReplenishmentPolicySaveVO vo = new ReplenishmentPolicySaveVO();
        vo.setScopeType(scopeType);
        vo.setScopeId(scopeId);
        vo.setLookbackDays(28);
        vo.setReviewDays(7);
        vo.setServiceLevel(new BigDecimal("90"));
        vo.setIgnoreCooldownDays(7);
        vo.setEnabled(1);
        return vo;
    }
}
