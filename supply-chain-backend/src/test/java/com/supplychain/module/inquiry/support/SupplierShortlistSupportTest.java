package com.supplychain.module.inquiry.support;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.enums.SupplierTypeEnum;
import com.supplychain.module.inquiry.dto.SupplierResponseSampleDTO;
import com.supplychain.module.inquiry.dto.SupplierShortlistDTO;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 截止日建议必须是确定性算法，逐个口径钉一条：样本不足退回默认有效期、4 条取第 4 位、脏值不参与、
 * 一张询价单的同类目明细只算一次、跨类目取最慢。名单侧钉住「推荐位是盖住全部商品的最小集合」。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class SupplierShortlistSupportTest {

    private static final long PRODUCT_A = 401L;
    private static final long PRODUCT_B = 402L;
    private static final long PRODUCT_C = 403L;
    private static final long CATEGORY = 70L;
    private static final long CATEGORY_LATE = 71L;
    private static final long SUPPLIER_MAIN = 11L;
    private static final long SUPPLIER_BACKUP = 12L;
    private static final long SUPPLIER_WIDE = 13L;

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 7, 9, 30, 0);

    @Mock
    private ProductSupplierBindingMapper productSupplierBindingMapper;
    @Mock
    private ProductMapper productMapper;
    @Mock
    private SupplierMapper supplierMapper;
    @Mock
    private QuoteMapper quoteMapper;

    private SupplierShortlistSupport support;

    @BeforeEach
    void setUp() {
        support = new SupplierShortlistSupport(productSupplierBindingMapper, productMapper, supplierMapper,
                quoteMapper);
    }

    @Test
    void oneSampleFallsBackToDefaultValidDays() {
        givenBindings(binding(PRODUCT_A, SUPPLIER_MAIN, SupplierTypeEnum.MAIN_SUPPLIER.getCode(), null));
        givenProducts(product(PRODUCT_A, CATEGORY));
        givenSuppliers(supplier(SUPPLIER_MAIN, "甲公司", "0"));
        givenSamples(response(500L, 60));

        SupplierShortlistDTO result = support.build(List.of(PRODUCT_A), NOW);

        assertEquals("DEFAULT", result.getDeadlineBasis());
        assertEquals(LocalDateTime.of(2026, 12, 14, 10, 0), result.getDeadline());
        assertEquals(1, result.getDeadlineSamples().intValue());
        assertTrue(result.getDeadlineNote().contains("不足"));
        assertNull(result.getDeadlineSupplierName());
        SupplierShortlistDTO.SupplierSuggestion main = suggestionOf(result, SUPPLIER_MAIN);
        assertTrue(main.getRecommended());
        assertNull(main.getResponseP90Minutes());
        assertEquals(1, main.getResponseSamples().intValue());
    }

    @Test
    void fourSamplesTakeTheFourthRank() {
        givenBindings(binding(PRODUCT_A, SUPPLIER_MAIN, SupplierTypeEnum.MAIN_SUPPLIER.getCode(), null));
        givenProducts(product(PRODUCT_A, CATEGORY));
        givenSuppliers(supplier(SUPPLIER_MAIN, "甲公司", "0"));
        givenSamples(response(500L, 30), response(501L, 60), response(502L, 90), response(503L, 240));

        SupplierShortlistDTO result = support.build(List.of(PRODUCT_A), NOW);

        assertEquals("P90", result.getDeadlineBasis());
        assertEquals(LocalDateTime.of(2026, 12, 7, 14, 0), result.getDeadline());
        assertEquals(4, result.getDeadlineSamples().intValue());
        assertEquals("甲公司", result.getDeadlineSupplierName());
        assertEquals(240L, suggestionOf(result, SUPPLIER_MAIN).getResponseP90Minutes().longValue());
    }

    @Test
    void negativeAndOverMonthResponsesAreNotEvenCounted() {
        givenBindings(binding(PRODUCT_A, SUPPLIER_MAIN, SupplierTypeEnum.MAIN_SUPPLIER.getCode(), null));
        givenProducts(product(PRODUCT_A, CATEGORY));
        givenSuppliers(supplier(SUPPLIER_MAIN, "甲公司", "0"));
        givenSamples(response(500L, -30), response(501L, 0), response(502L, 40L * 24 * 60),
                response(503L, 60), response(504L, 120));

        SupplierShortlistDTO result = support.build(List.of(PRODUCT_A), NOW);

        assertEquals("DEFAULT", result.getDeadlineBasis());
        assertEquals(2, result.getDeadlineSamples().intValue());
        SupplierShortlistDTO.SupplierSuggestion main = suggestionOf(result, SUPPLIER_MAIN);
        assertNull(main.getResponseP90Minutes());
        assertEquals(2, main.getResponseSamples().intValue());
        assertTrue(main.getReasons().stream().anyMatch(reason -> reason.contains("仅 2 次")));
    }

    /**
     * 退回默认有效期时，说明句说的是推荐位凑不够样本，样本数就得按推荐位报：
     * 备选那家有 4 条也不该摊进这句，否则「不足 3 次」配上一个 4。
     */
    @Test
    void defaultDeadlineReportsOnlyTheRecommendedSupplier() {
        givenBindings(binding(PRODUCT_A, SUPPLIER_MAIN, SupplierTypeEnum.MAIN_SUPPLIER.getCode(), null),
                binding(PRODUCT_A, SUPPLIER_WIDE, SupplierTypeEnum.BACKUP_SUPPLIER.getCode(), null));
        givenProducts(product(PRODUCT_A, CATEGORY));
        givenSuppliers(supplier(SUPPLIER_MAIN, "甲公司", "0"), supplier(SUPPLIER_WIDE, "丙公司", "0"));
        givenSamples(response(500L, SUPPLIER_MAIN, 30), response(501L, SUPPLIER_MAIN, 60),
                response(502L, SUPPLIER_WIDE, 30), response(503L, SUPPLIER_WIDE, 60),
                response(504L, SUPPLIER_WIDE, 90), response(505L, SUPPLIER_WIDE, 120));

        SupplierShortlistDTO result = support.build(List.of(PRODUCT_A), NOW);

        assertTrue(suggestionOf(result, SUPPLIER_MAIN).getRecommended());
        assertFalse(suggestionOf(result, SUPPLIER_WIDE).getRecommended());
        assertEquals("DEFAULT", result.getDeadlineBasis());
        assertEquals(2, result.getDeadlineSamples().intValue());
        assertTrue(result.getDeadlineNote().contains("只有 2 次"));
    }

    /**
     * SQL 侧靠 EXISTS 保证一张询价单只出一行，这里再按 (供应商, 询价单) 兜一道：
     * 5 行里 3 行属于同一张询价单，样本只能算 3 条，否则明细多的那几张单会把 P90 拉偏。
     */
    @Test
    void sameInquiryNeverCountsTwice() {
        givenBindings(binding(PRODUCT_A, SUPPLIER_MAIN, SupplierTypeEnum.MAIN_SUPPLIER.getCode(), null));
        givenProducts(product(PRODUCT_A, CATEGORY));
        givenSuppliers(supplier(SUPPLIER_MAIN, "甲公司", "0"));
        givenSamples(response(500L, 30), response(500L, 30), response(500L, 30),
                response(501L, 60), response(502L, 90));

        SupplierShortlistDTO result = support.build(List.of(PRODUCT_A), NOW);

        assertEquals("P90", result.getDeadlineBasis());
        assertEquals(3, result.getDeadlineSamples().intValue());
        // 3 条样本的 P90 是第 3 位（90 分钟），落在整点上就不要再抬一小时
        assertEquals(LocalDateTime.of(2026, 12, 7, 11, 0), result.getDeadline());
    }

    @Test
    void slowestCategoryDecidesTheDeadline() {
        givenBindings(binding(PRODUCT_A, SUPPLIER_MAIN, SupplierTypeEnum.MAIN_SUPPLIER.getCode(), null),
                binding(PRODUCT_B, SUPPLIER_MAIN, SupplierTypeEnum.MAIN_SUPPLIER.getCode(), null));
        givenProducts(product(PRODUCT_A, CATEGORY), product(PRODUCT_B, CATEGORY_LATE));
        givenSuppliers(supplier(SUPPLIER_MAIN, "甲公司", "0"));
        when(quoteMapper.selectResponseSamples(any(), any(), eq(CATEGORY)))
                .thenReturn(List.of(response(500L, 10), response(501L, 20), response(502L, 30)));
        when(quoteMapper.selectResponseSamples(any(), any(), eq(CATEGORY_LATE)))
                .thenReturn(List.of(response(510L, 100), response(511L, 200), response(512L, 300)));

        SupplierShortlistDTO result = support.build(List.of(PRODUCT_A, PRODUCT_B), NOW);

        assertEquals(300L, suggestionOf(result, SUPPLIER_MAIN).getResponseP90Minutes().longValue());
        assertEquals(LocalDateTime.of(2026, 12, 7, 15, 0), result.getDeadline());
    }

    @Test
    void smallestPrimarySetWinsOverListingEveryBoundSupplier() {
        givenBindings(binding(PRODUCT_A, SUPPLIER_MAIN, SupplierTypeEnum.MAIN_SUPPLIER.getCode(), null),
                binding(PRODUCT_A, SUPPLIER_WIDE, SupplierTypeEnum.MAIN_SUPPLIER.getCode(), null),
                binding(PRODUCT_B, SUPPLIER_WIDE, SupplierTypeEnum.MAIN_SUPPLIER.getCode(), null));
        givenProducts(product(PRODUCT_A, CATEGORY), product(PRODUCT_B, CATEGORY));
        givenSuppliers(supplier(SUPPLIER_MAIN, "甲公司", "0"), supplier(SUPPLIER_WIDE, "丙公司", "0"));

        SupplierShortlistDTO result = support.build(List.of(PRODUCT_A, PRODUCT_B), NOW);

        assertTrue(suggestionOf(result, SUPPLIER_WIDE).getRecommended());
        assertFalse(suggestionOf(result, SUPPLIER_MAIN).getRecommended());
        assertEquals(SUPPLIER_WIDE, result.getSuppliers().get(0).getSupplierId().longValue());
        assertEquals(2, result.getSuppliers().size());
    }

    @Test
    void backupBindingCoversWhatPrimaryMisses() {
        givenBindings(binding(PRODUCT_A, SUPPLIER_MAIN, SupplierTypeEnum.MAIN_SUPPLIER.getCode(), null),
                binding(PRODUCT_B, SUPPLIER_BACKUP, SupplierTypeEnum.BACKUP_SUPPLIER.getCode(), 3));
        givenProducts(product(PRODUCT_A, CATEGORY), product(PRODUCT_B, CATEGORY));
        givenSuppliers(supplier(SUPPLIER_MAIN, "甲公司", "0"), supplier(SUPPLIER_BACKUP, "乙公司", "0"));

        SupplierShortlistDTO result = support.build(List.of(PRODUCT_A, PRODUCT_B), NOW);

        assertTrue(suggestionOf(result, SUPPLIER_MAIN).getRecommended());
        assertTrue(suggestionOf(result, SUPPLIER_BACKUP).getRecommended());
        assertEquals(3, suggestionOf(result, SUPPLIER_BACKUP).getMaxSupplyCycleDays().intValue());
        assertTrue(suggestionOf(result, SUPPLIER_BACKUP).getReasons().stream()
                .anyMatch(reason -> reason.contains("最长供货周期 3 天")));
        assertEquals(0, suggestionOf(result, SUPPLIER_BACKUP).getPrimaryProducts().intValue());
    }

    @Test
    void disabledSupplierIsKeptOutOfTheRecommendedSetButStillShown() {
        givenBindings(binding(PRODUCT_A, SUPPLIER_MAIN, SupplierTypeEnum.MAIN_SUPPLIER.getCode(), null));
        givenProducts(product(PRODUCT_A, CATEGORY));
        givenSuppliers(supplier(SUPPLIER_MAIN, "甲公司", "1"));

        SupplierShortlistDTO result = support.build(List.of(PRODUCT_A), NOW);

        SupplierShortlistDTO.SupplierSuggestion main = suggestionOf(result, SUPPLIER_MAIN);
        assertFalse(main.getEnabled());
        assertFalse(main.getRecommended());
        assertTrue(main.getReasons().stream().anyMatch(reason -> reason.contains("已禁用")));
    }

    @Test
    void productsWithoutEnabledBindingAreReportedSeparately() {
        givenBindings(binding(PRODUCT_A, SUPPLIER_MAIN, SupplierTypeEnum.MAIN_SUPPLIER.getCode(), null),
                binding(PRODUCT_B, SUPPLIER_MAIN, SupplierTypeEnum.MAIN_SUPPLIER.getCode(), null));
        givenProducts(product(PRODUCT_A, CATEGORY), product(PRODUCT_B, CATEGORY), product(PRODUCT_C, null));
        givenSuppliers(supplier(SUPPLIER_MAIN, "甲公司", "0"));
        when(quoteMapper.selectResponseSamples(any(), any(), eq(CATEGORY))).thenReturn(List.of(
                response(500L, 30), response(501L, 60), response(502L, 90)));

        SupplierShortlistDTO result = support.build(List.of(PRODUCT_A, PRODUCT_B, PRODUCT_C), NOW);

        assertEquals(3, result.getProductCount().intValue());
        assertEquals(1, result.getProductsWithoutBinding().intValue());
        assertEquals(2, suggestionOf(result, SUPPLIER_MAIN).getCoveredProducts().intValue());
    }

    @Test
    void noProductSelectedLeavesThePanelNothingToShow() {
        SupplierShortlistDTO result = support.build(List.of(), NOW);

        assertEquals(0, result.getProductCount().intValue());
        assertNull(result.getDeadline());
        assertTrue(result.getSuppliers().isEmpty());
    }

    private void givenBindings(ProductSupplierBinding... bindings) {
        when(productSupplierBindingMapper.selectList(any())).thenReturn(List.of(bindings));
    }

    private void givenProducts(Product... products) {
        when(productMapper.selectBatchIds(any())).thenReturn(List.of(products));
    }

    private void givenSuppliers(Supplier... suppliers) {
        when(supplierMapper.selectBatchIds(any())).thenReturn(List.of(suppliers));
    }

    private void givenSamples(SupplierResponseSampleDTO... samples) {
        when(quoteMapper.selectResponseSamples(any(), any(), eq(CATEGORY))).thenReturn(List.of(samples));
    }

    private SupplierResponseSampleDTO response(long inquiryId, long minutes) {
        return response(inquiryId, SUPPLIER_MAIN, minutes);
    }

    private SupplierResponseSampleDTO response(long inquiryId, long supplierId, long minutes) {
        return new SupplierResponseSampleDTO(inquiryId, supplierId,
                NOW.minusDays(3), NOW.minusDays(3).plusMinutes(minutes));
    }

    private SupplierShortlistDTO.SupplierSuggestion suggestionOf(SupplierShortlistDTO dto, long supplierId) {
        return dto.getSuppliers().stream()
                .filter(item -> item.getSupplierId() == supplierId)
                .findFirst()
                .orElseThrow(() -> new AssertionError("名单里没有供应商 " + supplierId));
    }

    private ProductSupplierBinding binding(long productId, long supplierId, String type, Integer supplyCycle) {
        ProductSupplierBinding binding = new ProductSupplierBinding();
        binding.setProductId(productId);
        binding.setSupplierId(supplierId);
        binding.setSupplierType(type);
        binding.setSupplyCycle(supplyCycle);
        binding.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
        return binding;
    }

    private Product product(long id, Long categoryId) {
        Product product = new Product();
        product.setId(id);
        product.setCategoryId(categoryId);
        return product;
    }

    private Supplier supplier(long id, String name, String status) {
        Supplier supplier = new Supplier();
        supplier.setId(id);
        supplier.setSupplierName(name);
        supplier.setStatus(status);
        return supplier;
    }
}
