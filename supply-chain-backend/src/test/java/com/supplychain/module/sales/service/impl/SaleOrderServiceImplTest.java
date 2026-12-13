package com.supplychain.module.sales.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.sales.entity.SaleOrder;
import com.supplychain.module.sales.entity.SaleOrderItem;
import com.supplychain.module.sales.entity.SaleReturnOrder;
import com.supplychain.module.sales.mapper.SaleOrderItemMapper;
import com.supplychain.module.sales.mapper.SaleOrderMapper;
import com.supplychain.module.sales.mapper.SaleReturnItemMapper;
import com.supplychain.module.sales.mapper.SaleReturnOrderMapper;
import com.supplychain.module.sales.support.SaleConstants;
import com.supplychain.module.sales.support.SalesImportSupport;
import com.supplychain.module.sales.support.SalesSupport;
import com.supplychain.module.sales.vo.SaleImportMappingVO;
import com.supplychain.module.sales.vo.SaleImportPreviewVO;
import com.supplychain.module.sales.vo.SaleImportResultVO;
import com.supplychain.module.sales.vo.SaleOrderSaveVO;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.wms.dto.InventoryMoveResult;
import com.supplychain.module.wms.entity.WmsWarehouse;
import com.supplychain.module.wms.support.StoreWarehouseSupport;
import com.supplychain.module.wms.support.WmsProductSupport;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 销售单单元测试：折扣按行净额比例分摊且余数落最后一行，出库成本快照到明细；
 * 作废受当日/次日窗口与在途退货限制，通过后写类型 14 回补库存。
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@ExtendWith(MockitoExtension.class)
class SaleOrderServiceImplTest {

    private static final Long STORE_ID = 5L;
    private static final Long WAREHOUSE_ID = 10L;
    private static final Long ORDER_ID = 900L;
    private static final Long OPERATOR_ID = 7L;

    @Mock
    private SaleOrderMapper saleOrderMapper;
    @Mock
    private SaleOrderItemMapper saleOrderItemMapper;
    @Mock
    private SaleReturnOrderMapper saleReturnOrderMapper;
    @Mock
    private SaleReturnItemMapper saleReturnItemMapper;
    @Mock
    private StoreMapper storeMapper;
    @Mock
    private StoreWarehouseSupport storeWarehouseSupport;
    @Mock
    private WmsProductSupport productSupport;
    @Mock
    private WmsStoreNameSupport storeNameSupport;
    @Mock
    private SalesSupport salesSupport;
    @Mock
    private SalesImportSupport salesImportSupport;

    /**
     * 脱离 MyBatis-Plus 容器时 lambda 列缓存不会装填，
     * LambdaUpdateWrapper 与 LambdaQueryWrapper 解析列名会抛「can not find lambda cache」
     */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, SaleOrder.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, SaleOrderItem.class));
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, SaleReturnOrder.class));
    }

    @Test
    void createShouldAllocateDocDiscountByLineNetAndSnapshotCost() {
        SaleOrderServiceImpl service = newService();
        when(storeMapper.selectById(STORE_ID)).thenReturn(new Store());
        when(storeWarehouseSupport.ensureWarehouse(STORE_ID)).thenReturn(warehouse());
        when(productSupport.requireProducts(anyList(), anyString()))
                .thenReturn(Map.of(22L, product(22L, "P22", "商品22"), 21L, product(21L, "P21", "商品21")));
        // 明细录入顺序 22 → 21，出库按商品 ID 升序，成本分别 2.5 与 5.0
        when(salesSupport.moveSaleOut(any(), any(), any(), any())).thenAnswer(invocation -> {
            SaleOrderItem item = invocation.getArgument(1);
            if (Long.valueOf(21L).equals(item.getProductId())) {
                return moveResult("5.0000", "-15.00");
            }
            return moveResult("2.5000", "-5.00");
        });
        when(saleOrderMapper.insert(any(SaleOrder.class))).thenAnswer(invocation -> {
            ((SaleOrder) invocation.getArgument(0)).setId(ORDER_ID);
            return 1;
        });
        when(saleOrderItemMapper.insert(any(SaleOrderItem.class))).thenReturn(1);
        when(saleOrderMapper.update(isNull(), any())).thenReturn(1);

        SaleOrderSaveVO vo = new SaleOrderSaveVO();
        vo.setDiscountAmount(new BigDecimal("3"));
        vo.setRemark("");
        vo.setItems(List.of(
                saveItem(22L, "2", "10", "2"),
                saveItem(21L, "3", "5", null)));

        Long id;
        try (MockedStatic<LoginUserUtil> login = operatorSession()) {
            id = service.create(vo, STORE_ID);
        }

        assertEquals(ORDER_ID, id);
        ArgumentCaptor<SaleOrder> orderCaptor = ArgumentCaptor.forClass(SaleOrder.class);
        verify(saleOrderMapper).insert(orderCaptor.capture());
        SaleOrder order = orderCaptor.getValue();
        assertEquals(SaleConstants.SOURCE_STORE, order.getSourceType());
        // 手工登记不写外部单号，落 NULL 才能被 uk_sale_external 放过多单
        assertNull(order.getExternalNo());
        assertEquals(new BigDecimal("5.00"), order.getTotalQty());
        assertEquals(new BigDecimal("35.00"), order.getGrossAmount());
        assertEquals(new BigDecimal("5.00"), order.getDiscountAmount());
        assertEquals(new BigDecimal("30.00"), order.getNetAmount());

        ArgumentCaptor<SaleOrderItem> itemCaptor = ArgumentCaptor.forClass(SaleOrderItem.class);
        verify(saleOrderItemMapper, times(2)).insert(itemCaptor.capture());
        List<SaleOrderItem> items = itemCaptor.getAllValues();
        assertEquals(22L, items.get(0).getProductId());
        assertEquals(new BigDecimal("20.00"), items.get(0).getGrossAmount());
        // 整单折扣 3 按行净额 18:15 分摊：1.64 与 1.36，余数落最后一行
        assertEquals(new BigDecimal("3.64"), items.get(0).getDiscountAmount());
        assertEquals(new BigDecimal("16.36"), items.get(0).getNetAmount());
        assertEquals(new BigDecimal("2.5000"), items.get(0).getCostUnit());
        assertEquals(new BigDecimal("5.00"), items.get(0).getCostAmount());
        assertEquals(21L, items.get(1).getProductId());
        assertEquals(new BigDecimal("1.36"), items.get(1).getDiscountAmount());
        assertEquals(new BigDecimal("13.64"), items.get(1).getNetAmount());
        assertEquals(new BigDecimal("5.0000"), items.get(1).getCostUnit());
        assertEquals(new BigDecimal("15.00"), items.get(1).getCostAmount());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<SaleOrder>> updateCaptor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(saleOrderMapper).update(isNull(), updateCaptor.capture());
        assertEquals(new BigDecimal("20.00"),
                updateCaptor.getValue().getParamNameValuePairs().values().stream()
                        .filter(value -> value instanceof BigDecimal)
                        .map(value -> (BigDecimal) value)
                        .findFirst().orElseThrow());
    }

    /**
     * 单价与数量先收敛到列口径再相乘，「单价 × 数量 = 金额」才在库里成立；
     * 若拿未舍入的乘积去舍分位，12.34567×0.333 会算成 4.11，而库里那两列乘出来是 4.07
     */
    @Test
    void createShouldNarrowPriceAndQtyToTheColumnScaleBeforeMultiplying() {
        SaleOrderServiceImpl service = newService();
        when(storeMapper.selectById(STORE_ID)).thenReturn(new Store());
        when(storeWarehouseSupport.ensureWarehouse(STORE_ID)).thenReturn(warehouse());
        when(productSupport.requireProducts(anyList(), anyString()))
                .thenReturn(Map.of(24L, product(24L, "P24", "商品24")));
        when(salesSupport.moveSaleOut(any(), any(), any(), any())).thenReturn(moveResult("2.34567", "-1.00"));
        when(saleOrderMapper.insert(any(SaleOrder.class))).thenAnswer(invocation -> {
            ((SaleOrder) invocation.getArgument(0)).setId(ORDER_ID);
            return 1;
        });
        when(saleOrderItemMapper.insert(any(SaleOrderItem.class))).thenReturn(1);

        SaleOrderSaveVO vo = new SaleOrderSaveVO();
        vo.setItems(List.of(saveItem(24L, "0.333", "12.34567", null)));

        try (MockedStatic<LoginUserUtil> login = operatorSession()) {
            service.create(vo, STORE_ID);
        }

        ArgumentCaptor<SaleOrder> orderCaptor = ArgumentCaptor.forClass(SaleOrder.class);
        verify(saleOrderMapper).insert(orderCaptor.capture());
        assertEquals(new BigDecimal("0.33"), orderCaptor.getValue().getTotalQty());
        assertEquals(new BigDecimal("4.07"), orderCaptor.getValue().getGrossAmount());

        ArgumentCaptor<SaleOrderItem> itemCaptor = ArgumentCaptor.forClass(SaleOrderItem.class);
        verify(saleOrderItemMapper).insert(itemCaptor.capture());
        SaleOrderItem item = itemCaptor.getValue();
        assertEquals(new BigDecimal("12.3457"), item.getSalePrice());
        assertEquals(new BigDecimal("0.33"), item.getQty());
        assertEquals(new BigDecimal("4.07"), item.getGrossAmount());
        assertEquals(new BigDecimal("4.07"), item.getNetAmount());
        assertEquals(new BigDecimal("2.3457"), item.getCostUnit());
    }

    @Test
    void previewImportListsUnmatchedProductRowsInsteadOfDroppingThem() throws IOException {
        SaleOrderServiceImpl service = newService();
        Map<String, Integer> layout = importLayout();
        when(salesImportSupport.resolve(anyList(), eq(true)))
                .thenReturn(new SalesImportSupport.Resolution(layout, List.of(), "LOCAL", null));
        when(storeMapper.selectList(any())).thenReturn(List.of(store(STORE_ID, "S001")));
        when(productSupport.loadProductsByCodes(anyCollection()))
                .thenReturn(Map.of("P1", product(21L, "P1", "牛奶")));
        when(productSupport.loadProductsByNames(anyCollection())).thenReturn(List.of());

        SaleImportPreviewVO preview = service.previewImport(saleFile(
                new String[]{"外部单号", "门店编码", "销售时间", "商品编码", "数量", "成交单价"},
                new String[]{"SO-1", "S001", "2026-12-07 10:00:00", "P1", "2", "10"},
                new String[]{"SO-1", "S001", "", "P404", "1", "10"}));

        assertEquals(2, preview.getTotalRows());
        assertEquals(1, preview.getOkRows());
        assertEquals(0, preview.getInvalidRows());
        assertEquals(1, preview.getUnmatchedRows());
        assertFalse(preview.isReadyToImport());
        assertEquals(1, preview.getProblemRows().size());
        assertEquals("PRODUCT_UNMATCHED", preview.getProblemRows().get(0).getStatus());
        // 数据行的第一条在 Excel 里是第 2 行，这条没匹配上的是第 3 行
        assertEquals(3, preview.getProblemRows().get(0).getRowNum());
    }

    /** 同一张单里重复的商品要在预览按行拦下：留到落库才抛异常，行号已经没了，人不知道该合并哪一行 */
    @Test
    void duplicateProductInsideOneExternalNoIsReportedAsARowProblem() throws IOException {
        SaleOrderServiceImpl service = newService();
        Map<String, Integer> layout = importLayout();
        when(salesImportSupport.resolve(anyList(), eq(true)))
                .thenReturn(new SalesImportSupport.Resolution(layout, List.of(), "LOCAL", null));
        when(storeMapper.selectList(any())).thenReturn(List.of(store(STORE_ID, "S001")));
        when(productSupport.loadProductsByCodes(anyCollection()))
                .thenReturn(Map.of("P1", product(21L, "P1", "牛奶")));
        when(productSupport.loadProductsByNames(anyCollection())).thenReturn(List.of());

        SaleImportPreviewVO preview = service.previewImport(saleFile(
                new String[]{"外部单号", "门店编码", "销售时间", "商品编码", "数量", "成交单价"},
                new String[]{"SO-1", "S001", "2026-12-07 10:00:00", "P1", "2", "10"},
                new String[]{"SO-1", "S001", "", "P1", "1", "10"}));

        assertEquals(1, preview.getInvalidRows());
        assertFalse(preview.isReadyToImport());
        assertEquals(1, preview.getProblemRows().size());
        assertEquals(3, preview.getProblemRows().get(0).getRowNum());
        assertTrue(preview.getProblemRows().get(0).getMessage().contains("合并销售数量"),
                preview.getProblemRows().get(0).getMessage());
    }

    /** 预览里没匹配上的商品，人工指定后提交要能整单落库，而不是把这一行悄悄丢掉 */
    @Test
    void importWithManualProductOverrideImportsEveryRow() throws IOException {
        SaleOrderServiceImpl service = newService();
        Map<String, Integer> layout = importLayout();
        when(salesImportSupport.resolve(anyList(), eq(false)))
                .thenReturn(new SalesImportSupport.Resolution(layout, List.of(), "LOCAL", null));
        when(storeMapper.selectList(any())).thenReturn(List.of(store(STORE_ID, "S001")));
        when(productSupport.loadProductsByCodes(anyCollection()))
                .thenReturn(Map.of("P1", product(21L, "P1", "牛奶")));
        when(productSupport.loadProductsByNames(anyCollection())).thenReturn(List.of());
        when(productSupport.loadProducts(anyList()))
                .thenReturn(Map.of(22L, product(22L, "P404", "可乐")));
        when(storeMapper.selectById(STORE_ID)).thenReturn(store(STORE_ID, "S001"));
        when(storeWarehouseSupport.ensureWarehouse(STORE_ID)).thenReturn(warehouse());
        when(productSupport.requireProducts(anyList(), anyString()))
                .thenReturn(Map.of(21L, product(21L, "P1", "牛奶"), 22L, product(22L, "P404", "可乐")));
        when(salesSupport.moveSaleOut(any(), any(), any(), any())).thenReturn(moveResult("3.0000", "-6.00"));
        when(saleOrderMapper.insert(any(SaleOrder.class))).thenAnswer(invocation -> {
            ((SaleOrder) invocation.getArgument(0)).setId(ORDER_ID);
            return 1;
        });
        when(saleOrderItemMapper.insert(any(SaleOrderItem.class))).thenReturn(1);
        when(saleOrderMapper.update(isNull(), any())).thenReturn(1);

        SaleImportMappingVO mapping = new SaleImportMappingVO();
        SaleImportMappingVO.RowOverride override = new SaleImportMappingVO.RowOverride();
        override.setRowNum(3);
        override.setProductId(22L);
        mapping.setOverrides(List.of(override));

        SaleImportResultVO result;
        try (MockedStatic<LoginUserUtil> login = operatorSession()) {
            result = service.importSales(saleFile(
                    new String[]{"外部单号", "门店编码", "销售时间", "商品编码", "数量", "成交单价"},
                    new String[]{"SO-1", "S001", "2026-12-07 10:00:00", "P1", "2", "10"},
                    new String[]{"SO-1", "S001", "", "P404", "1", "10"}), mapping);
        }

        assertTrue(result.isSuccess());
        assertEquals(0, result.getErrors().size());
        assertEquals(1, result.getImportedOrders());
        assertEquals(2, result.getImportedRows());
        verify(saleOrderItemMapper, times(2)).insert(any(SaleOrderItem.class));
    }

    /**
     * 出库流水要挂销售明细键，明细没落库前拿不到 ID；
     * 成本又是出库时才算出来的，只能出库后回填
     */
    @Test
    void createShouldPersistItemsBeforeMovingStockAndBackfillCostAfter() {
        SaleOrderServiceImpl service = newService();
        when(storeMapper.selectById(STORE_ID)).thenReturn(new Store());
        when(storeWarehouseSupport.ensureWarehouse(STORE_ID)).thenReturn(warehouse());
        when(productSupport.requireProducts(anyList(), anyString()))
                .thenReturn(Map.of(21L, product(21L, "P21", "商品21")));
        when(salesSupport.moveSaleOut(any(), any(), any(), any())).thenReturn(moveResult("2.5000", "-5.00"));
        when(saleOrderMapper.insert(any(SaleOrder.class))).thenAnswer(invocation -> {
            ((SaleOrder) invocation.getArgument(0)).setId(ORDER_ID);
            return 1;
        });
        when(saleOrderItemMapper.insert(any(SaleOrderItem.class))).thenReturn(1);

        SaleOrderSaveVO vo = new SaleOrderSaveVO();
        vo.setItems(List.of(saveItem(21L, "2", "10", null)));

        try (MockedStatic<LoginUserUtil> login = operatorSession()) {
            service.create(vo, STORE_ID);
        }

        InOrder inOrder = inOrder(saleOrderItemMapper, salesSupport);
        inOrder.verify(saleOrderItemMapper).insert(any(SaleOrderItem.class));
        inOrder.verify(salesSupport).moveSaleOut(any(), any(), any(), any());
        inOrder.verify(saleOrderItemMapper).updateById(any(SaleOrderItem.class));
    }

    @Test
    void cancelShouldReverseStockWithType14() {
        SaleOrderServiceImpl service = newService();
        SaleOrder order = saleOrder(LocalDateTime.now());
        SaleOrderItem item = saleItem(21L, "2");
        when(saleOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(order);
        when(saleReturnOrderMapper.selectCount(any())).thenReturn(0L);
        when(saleOrderItemMapper.selectList(any())).thenReturn(List.of(item));
        when(saleOrderMapper.update(isNull(), any())).thenReturn(1);

        try (MockedStatic<LoginUserUtil> login = operatorSession()) {
            service.cancel(ORDER_ID, STORE_ID);
        }

        verify(salesSupport).reverseSale(order, item, OPERATOR_ID, "店员");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<SaleOrder>> updateCaptor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(saleOrderMapper).update(isNull(), updateCaptor.capture());
        assertEquals(1, updateCaptor.getValue().getParamNameValuePairs().values().stream()
                .filter(SaleConstants.STATUS_VOID::equals)
                .count());
    }

    @Test
    void cancelShouldRejectExpiredBusinessDate() {
        SaleOrderServiceImpl service = newService();
        when(saleOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(saleOrder(LocalDateTime.now().minusDays(2)));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.cancel(ORDER_ID, STORE_ID));

        assertEquals("SALE_VOID_EXPIRED", exception.getErrorCode());
        verifyNoInteractions(salesSupport);
        verify(saleOrderMapper, never()).update(any(), any());
    }

    @Test
    void cancelShouldRejectWhenActiveReturnsExist() {
        SaleOrderServiceImpl service = newService();
        when(saleOrderMapper.selectByIdForUpdate(ORDER_ID)).thenReturn(saleOrder(LocalDateTime.now()));
        when(saleReturnOrderMapper.selectCount(any())).thenReturn(1L);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.cancel(ORDER_ID, STORE_ID));

        assertEquals("SALE_HAS_RETURN", exception.getErrorCode());
        verifyNoInteractions(salesSupport);
        verify(saleOrderMapper, never()).update(any(), any());
    }

    private SaleOrderServiceImpl newService() {
        return new SaleOrderServiceImpl(saleOrderMapper, saleOrderItemMapper, saleReturnOrderMapper,
                saleReturnItemMapper, storeMapper, storeWarehouseSupport, productSupport,
                storeNameSupport, salesSupport, salesImportSupport);
    }

    private MockedStatic<LoginUserUtil> operatorSession() {
        MockedStatic<LoginUserUtil> mock = mockStatic(LoginUserUtil.class);
        mock.when(LoginUserUtil::getOperatorId).thenReturn(OPERATOR_ID);
        mock.when(LoginUserUtil::getOperatorName).thenReturn("店员");
        return mock;
    }

    private SaleOrder saleOrder(LocalDateTime saleTime) {
        SaleOrder order = new SaleOrder();
        order.setId(ORDER_ID);
        order.setSaleNo("SO-1");
        order.setStoreId(STORE_ID);
        order.setWarehouseId(WAREHOUSE_ID);
        order.setSaleTime(saleTime);
        order.setStatus(SaleConstants.STATUS_EFFECTIVE);
        return order;
    }

    private SaleOrderItem saleItem(Long productId, String qty) {
        SaleOrderItem item = new SaleOrderItem();
        item.setId(productId + 1000);
        item.setOrderId(ORDER_ID);
        item.setProductId(productId);
        item.setProductName("商品" + productId);
        item.setQty(new BigDecimal(qty));
        return item;
    }

    private SaleOrderSaveVO.Item saveItem(Long productId, String qty, String price, String discount) {
        SaleOrderSaveVO.Item item = new SaleOrderSaveVO.Item();
        item.setProductId(productId);
        item.setQty(new BigDecimal(qty));
        item.setSalePrice(new BigDecimal(price));
        item.setDiscountAmount(discount == null ? null : new BigDecimal(discount));
        return item;
    }

    private Product product(Long id, String code, String name) {
        Product product = new Product();
        product.setId(id);
        product.setProductCode(code);
        product.setProductName(name);
        product.setUnit("1");
        return product;
    }

    private Store store(Long id, String code) {
        Store store = new Store();
        store.setId(id);
        store.setStoreCode(code);
        return store;
    }

    private static Map<String, Integer> importLayout() {
        Map<String, Integer> layout = new LinkedHashMap<>();
        layout.put(SalesImportSupport.EXTERNAL_NO, 0);
        layout.put(SalesImportSupport.STORE_CODE, 1);
        layout.put(SalesImportSupport.SALE_TIME, 2);
        layout.put(SalesImportSupport.PRODUCT_CODE, 3);
        layout.put(SalesImportSupport.QTY, 4);
        layout.put(SalesImportSupport.SALE_PRICE, 5);
        return layout;
    }

    private MockMultipartFile saleFile(String[] header, String[]... dataRows) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("销售");
            Row headerRow = sheet.createRow(0);
            for (int column = 0; column < header.length; column++) {
                headerRow.createCell(column).setCellValue(header[column]);
            }
            for (int rowIndex = 0; rowIndex < dataRows.length; rowIndex++) {
                Row row = sheet.createRow(rowIndex + 1);
                for (int column = 0; column < dataRows[rowIndex].length; column++) {
                    row.createCell(column).setCellValue(dataRows[rowIndex][column]);
                }
            }
            workbook.write(out);
            return new MockMultipartFile("file", "sales.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
        }
    }

    private WmsWarehouse warehouse() {
        WmsWarehouse warehouse = new WmsWarehouse();
        warehouse.setId(WAREHOUSE_ID);
        return warehouse;
    }

    private InventoryMoveResult moveResult(String unitCost, String costAmount) {
        return InventoryMoveResult.builder()
                .afterQty(BigDecimal.TEN)
                .unitCost(new BigDecimal(unitCost))
                .costAmount(new BigDecimal(costAmount))
                .build();
    }
}
