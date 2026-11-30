package com.supplychain.module.inquiry.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.enums.InquiryModeEnum;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.entity.QuoteItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.purchase.entity.DemandAggregateItem;
import com.supplychain.module.purchase.mapper.DemandAggregateItemMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.system.service.SysNotificationService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 手动创建询价单的单元测试，回归「只纳入待询价明细」的过滤条件
 */
@ExtendWith(MockitoExtension.class)
class InquiryQuoteInitializerTest {

    @Mock
    private InquiryOrderMapper inquiryOrderMapper;
    @Mock
    private InquiryOrderItemMapper inquiryOrderItemMapper;
    @Mock
    private DemandAggregateItemMapper demandAggregateItemMapper;
    @Mock
    private ProductSupplierBindingMapper productSupplierBindingMapper;
    @Mock
    private QuoteMapper quoteMapper;
    @Mock
    private SupplierMapper supplierMapper;
    @Mock
    private ProductMapper productMapper;
    @Mock
    private QuoteItemMapper quoteItemMapper;
    @Mock
    private SysNotificationService sysNotificationService;
    @Mock
    private DistributedLock distributedLock;
    @Mock
    private TransactionTemplate transactionTemplate;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, InquiryOrder.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, InquiryOrderItem.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, Quote.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, QuoteItem.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, Product.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, ProductSupplierBinding.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, DemandAggregateItem.class));
    }

    @Test
    void manualCreateShouldOnlyCollectPendingItems() {
        stubLockAndTransaction();
        DemandAggregateItem pendingItem = pendingItem(214L, 100L, 2L, "4");
        when(productSupplierBindingMapper.selectList(any()))
                .thenReturn(List.of(binding(2L, 1L)));
        when(demandAggregateItemMapper.selectList(any())).thenReturn(List.of(pendingItem));
        when(supplierMapper.selectBatchIds(anyCollection()))
                .thenReturn(List.of(supplier(1L, "供应商A")));
        when(productMapper.selectById(2L)).thenReturn(product(2L, "可乐"));
        when(inquiryOrderMapper.insert(any(InquiryOrder.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, InquiryOrder.class).setId(900L);
            return 1;
        });
        when(inquiryOrderItemMapper.insert(any(InquiryOrderItem.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, InquiryOrderItem.class).setId(901L);
            return 1;
        });
        when(quoteMapper.insert(any(Quote.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, Quote.class).setId(902L);
            return 1;
        });
        when(quoteItemMapper.insert(any(QuoteItem.class))).thenReturn(1);
        when(demandAggregateItemMapper.update(any(), any())).thenReturn(1);

        newInitializer().createByProductsWithSuppliers(List.of(2L), List.of(1L),
                LocalDateTime.now().plusDays(3), 7, null);

        ArgumentCaptor<LambdaQueryWrapper<DemandAggregateItem>> queryCaptor =
                ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(demandAggregateItemMapper).selectList(queryCaptor.capture());
        // 参数表在渲染 SQL 片段时才填充
        queryCaptor.getValue().getSqlSegment();
        Collection<Object> queryParams = queryCaptor.getValue().getParamNameValuePairs().values();
        assertTrue(queryParams.contains(StatusEnum.DemandAggregateStatus.PENDING.getValue()));
        assertTrue(queryParams.contains(2L));

        ArgumentCaptor<InquiryOrder> orderCaptor = ArgumentCaptor.forClass(InquiryOrder.class);
        verify(inquiryOrderMapper).insert(orderCaptor.capture());
        assertEquals(100L, orderCaptor.getValue().getAggregateId());
        assertEquals(InquiryModeEnum.MANUAL.getCode(), orderCaptor.getValue().getInquiryMode());
        assertEquals(StatusEnum.InquiryStatus.PENDING_QUOTE.getValue(), orderCaptor.getValue().getStatus());

        ArgumentCaptor<InquiryOrderItem> itemCaptor = ArgumentCaptor.forClass(InquiryOrderItem.class);
        verify(inquiryOrderItemMapper).insert(itemCaptor.capture());
        InquiryOrderItem inquiryItem = itemCaptor.getValue();
        assertEquals(900L, inquiryItem.getInquiryId());
        assertEquals(2L, inquiryItem.getProductId());
        assertEquals(0, new BigDecimal("4").compareTo(inquiryItem.getQuantity()));
        assertEquals("[214]", inquiryItem.getAggregateItemIds());

        ArgumentCaptor<Quote> quoteCaptor = ArgumentCaptor.forClass(Quote.class);
        verify(quoteMapper).insert(quoteCaptor.capture());
        assertEquals(1L, quoteCaptor.getValue().getSupplierId());
        assertEquals("供应商A", quoteCaptor.getValue().getSupplierName());
        assertEquals(StatusEnum.QuoteStatus.PENDING_QUOTE.getValue(), quoteCaptor.getValue().getStatus());

        ArgumentCaptor<QuoteItem> quoteItemCaptor = ArgumentCaptor.forClass(QuoteItem.class);
        verify(quoteItemMapper).insert(quoteItemCaptor.capture());
        assertEquals(902L, quoteItemCaptor.getValue().getQuoteId());
        assertEquals(0, new BigDecimal("4").compareTo(quoteItemCaptor.getValue().getQuantity()));
        verify(demandAggregateItemMapper).update(any(), any());
    }

    @Test
    void manualCreateShouldRejectProductWithoutPendingItems() {
        stubLockAndTransaction();
        when(productSupplierBindingMapper.selectList(any()))
                .thenReturn(List.of(binding(2L, 1L), binding(3L, 1L)));
        when(demandAggregateItemMapper.selectList(any()))
                .thenReturn(List.of(pendingItem(214L, 100L, 2L, "4")));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> newInitializer().createByProductsWithSuppliers(List.of(2L, 3L), List.of(1L),
                        LocalDateTime.now().plusDays(3), 7, null));

        assertEquals("NO_PENDING_ITEMS", exception.getErrorCode());
        assertTrue(exception.getMessage().contains("3"));
        verify(inquiryOrderMapper, never()).insert(any(InquiryOrder.class));
    }

    @Test
    void manualCreateShouldRejectSupplierWithoutBinding() {
        stubLockAndTransaction();
        when(productSupplierBindingMapper.selectList(any()))
                .thenReturn(List.of(binding(2L, 9L)));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> newInitializer().createByProductsWithSuppliers(List.of(2L), List.of(1L),
                        LocalDateTime.now().plusDays(3), 7, null));

        assertEquals("SUPPLIER_BINDING_MISMATCH", exception.getErrorCode());
        verifyNoInteractions(demandAggregateItemMapper);
    }

    private InquiryQuoteInitializer newInitializer() {
        return new InquiryQuoteInitializer(inquiryOrderMapper, inquiryOrderItemMapper, demandAggregateItemMapper,
                productSupplierBindingMapper, quoteMapper, supplierMapper, productMapper, quoteItemMapper,
                sysNotificationService, distributedLock, transactionTemplate);
    }

    private void stubLockAndTransaction() {
        doAnswer(invocation -> {
            invocation.getArgument(2, Runnable.class).run();
            return null;
        }).when(distributedLock).executeWithLock(anyString(), anyString(), any(Runnable.class));
        doAnswer(invocation -> {
            Consumer<TransactionStatus> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
    }

    private DemandAggregateItem pendingItem(Long id, Long aggregateId, Long productId, String quantity) {
        DemandAggregateItem item = new DemandAggregateItem();
        item.setId(id);
        item.setAggregateId(aggregateId);
        item.setProductId(productId);
        item.setProductName("可乐");
        item.setProductCode("P002");
        item.setSpecification("500ml");
        item.setUnit("瓶");
        item.setTotalQuantity(new BigDecimal(quantity));
        item.setInquiryStatus(StatusEnum.DemandAggregateStatus.PENDING.getValue());
        return item;
    }

    private ProductSupplierBinding binding(Long productId, Long supplierId) {
        ProductSupplierBinding binding = new ProductSupplierBinding();
        binding.setProductId(productId);
        binding.setSupplierId(supplierId);
        binding.setStatus("0");
        return binding;
    }

    private Supplier supplier(Long id, String name) {
        Supplier supplier = new Supplier();
        supplier.setId(id);
        supplier.setSupplierName(name);
        return supplier;
    }

    private Product product(Long id, String name) {
        Product product = new Product();
        product.setId(id);
        product.setProductName(name);
        product.setProductCode("P00" + id);
        product.setSpecification("500ml");
        product.setUnit("瓶");
        return product;
    }
}