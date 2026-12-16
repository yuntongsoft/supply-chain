package com.supplychain.module.report.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductCategory;
import com.supplychain.module.product.mapper.ProductCategoryMapper;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.purchase.mapper.PurchaseRequestMapper;
import com.supplychain.module.purchase.support.PurchaseOrderCompletionSupport;
import com.supplychain.module.report.dto.PurchaseStatsDTO;
import com.supplychain.module.report.dto.StoreStatsDTO;
import com.supplychain.module.report.dto.SupplierStatsDTO;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 报表归期的底线：已完结金额与单量由完结事件决定，不受录入日与改单刷新影响；
 * 比例的分母与分子取同一批订单，跨月完成不会超过 100%；
 * 要货单量按门店提交时刻归期，新增入驻只认审核通过的时刻。
 */
@ExtendWith(MockitoExtension.class)
class ReportServiceImplTest {

    @Mock
    private StoreMapper storeMapper;
    @Mock
    private PurchaseRequestMapper purchaseRequestMapper;
    @Mock
    private PurchaseOrderMapper purchaseOrderMapper;
    @Mock
    private PurchaseOrderItemMapper purchaseOrderItemMapper;
    @Mock
    private SupplierMapper supplierMapper;
    @Mock
    private QuoteMapper quoteMapper;
    @Mock
    private ProductCategoryMapper productCategoryMapper;
    @Mock
    private ProductMapper productMapper;
    @Mock
    private PurchaseOrderCompletionSupport purchaseOrderCompletionSupport;

    @InjectMocks
    private ReportServiceImpl service;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        for (Class<?> entity : List.of(PurchaseOrder.class, PurchaseOrderItem.class, PurchaseRequest.class,
                Store.class, Supplier.class, ProductCategory.class, Product.class)) {
            LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, entity));
        }
    }

    @Test
    void completedAmountShouldFollowCompletionEvent() {
        PurchaseOrder completed = new PurchaseOrder();
        completed.setId(11L);
        completed.setStatus("5");
        completed.setTotalAmount(new BigDecimal("120.00"));
        when(purchaseOrderCompletionSupport.completionTimesBetween(any(), any()))
                .thenReturn(Map.of(11L, LocalDateTime.of(2026, 12, 5, 10, 0)));
        when(purchaseOrderMapper.selectBatchIds(anyCollection())).thenReturn(List.of(completed));
        when(purchaseOrderMapper.selectCount(any())).thenReturn(0L);
        when(productCategoryMapper.selectCount(any())).thenReturn(0L);
        when(productCategoryMapper.selectList(any())).thenReturn(List.of());
        when(purchaseOrderItemMapper.selectList(any())).thenReturn(List.of());

        PurchaseStatsDTO dto = service.getPurchaseStats(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10));

        assertEquals(0, new BigDecimal("120.00").compareTo(dto.getStats().getTotalAmount()));
        assertEquals(1L, dto.getStats().getTotalOrderCount());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<PurchaseOrder>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(purchaseOrderMapper, times(2)).selectCount(captor.capture());
        // 比例分母与分子都按承诺归期进窗：审核通过优先，定标建单以建单时刻兜底
        assertTrue(captor.getAllValues().stream()
                .allMatch(wrapper -> wrapper.getSqlSegment().contains("COALESCE(audit_time, create_time)")));
    }

    @Test
    void noCompletionInWindowShouldProduceZeroWithoutLoadingOrders() {
        when(purchaseOrderCompletionSupport.completionTimesBetween(any(), any())).thenReturn(Map.of());
        when(purchaseOrderMapper.selectCount(any())).thenReturn(0L);
        when(productCategoryMapper.selectCount(any())).thenReturn(0L);

        PurchaseStatsDTO dto = service.getPurchaseStats(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10));

        assertEquals(0, BigDecimal.ZERO.compareTo(dto.getStats().getTotalAmount()));
        assertEquals(0L, dto.getStats().getTotalOrderCount());
        // 窗口内没有完结事件时不该再按 id 去捞订单
        verify(purchaseOrderMapper, never()).selectBatchIds(anyCollection());
    }

    /** 要货总量与各门店分店要货数都按门店提交时刻归期，与门店列表的「本月要货数」同一谓词 */
    @Test
    void requestCountShouldFollowSubmitTime() {
        Store store = new Store();
        store.setId(7L);
        PurchaseRequest request = new PurchaseRequest();
        request.setStoreId(7L);
        when(storeMapper.selectCount(any())).thenReturn(1L);
        when(storeMapper.selectList(any())).thenReturn(List.of(store));
        when(purchaseRequestMapper.selectCount(any())).thenReturn(3L);
        when(purchaseRequestMapper.selectList(any())).thenReturn(List.of(request));
        when(purchaseOrderCompletionSupport.completionTimesBetween(any(), any())).thenReturn(Map.of());
        when(purchaseOrderMapper.selectCount(any())).thenReturn(0L);
        when(purchaseOrderItemMapper.selectList(any())).thenReturn(List.of());

        StoreStatsDTO dto = service.getStoreStats(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10));

        assertEquals(3L, dto.getStats().getTotalRequestCount());
        assertEquals(1L, dto.getRecords().get(0).getRequestCount());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<PurchaseRequest>> countCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(purchaseRequestMapper).selectCount(countCaptor.capture());
        assertTrue(countCaptor.getValue().getSqlSegment().contains("COALESCE(submit_time, create_time)"),
                "要货总量按录入日归期了");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<PurchaseRequest>> listCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(purchaseRequestMapper).selectList(listCaptor.capture());
        assertTrue(listCaptor.getValue().getSqlSegment().contains("COALESCE(submit_time, create_time)"),
                "分店要货数与要货总量的归期不一致");
    }

    /** 新增入驻只算审核通过落在窗口内的供应商：待审核与驳回的申请还没入驻，不进本期 */
    @Test
    void newSupplierCountShouldFollowApprovalTime() {
        when(supplierMapper.selectCount(any())).thenReturn(0L);
        when(supplierMapper.selectList(any())).thenReturn(List.of());
        when(quoteMapper.selectCount(any())).thenReturn(0L);

        SupplierStatsDTO dto = service.getSupplierStats(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10));

        assertEquals(0L, dto.getStats().getNewSupplierCount());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<Supplier>> captor = ArgumentCaptor.forClass(Wrapper.class);
        // 第一条是合作供应商数（按启用状态），第二条才是新增入驻
        verify(supplierMapper, times(2)).selectCount(captor.capture());
        Wrapper<Supplier> newCount = captor.getAllValues().get(1);
        assertTrue(newCount.getSqlSegment().contains("COALESCE(audit_time, create_time)"),
                "新增入驻没有按审核通过时刻归期");
        assertTrue(newCount.getSqlSegment().contains("audit_status"),
                "新增入驻没有限定审核通过状态");
    }
}
