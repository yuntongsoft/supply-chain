package com.supplychain.module.sales.service.impl;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.sales.dto.SaleOrderDTO;
import com.supplychain.module.sales.dto.SaleOrderItemDTO;
import com.supplychain.module.sales.dto.SaleItemReturnedDTO;
import com.supplychain.module.sales.entity.SaleOrder;
import com.supplychain.module.sales.entity.SaleOrderItem;
import com.supplychain.module.sales.entity.SaleReturnOrder;
import com.supplychain.module.sales.mapper.SaleOrderItemMapper;
import com.supplychain.module.sales.mapper.SaleOrderMapper;
import com.supplychain.module.sales.mapper.SaleReturnItemMapper;
import com.supplychain.module.sales.mapper.SaleReturnOrderMapper;
import com.supplychain.module.sales.service.SaleOrderService;
import com.supplychain.module.sales.support.SaleConstants;
import com.supplychain.module.sales.support.SalesImportSupport;
import com.supplychain.module.sales.support.SalesSupport;
import com.supplychain.module.sales.vo.SaleImportMappingVO;
import com.supplychain.module.sales.vo.SaleImportPreviewVO;
import com.supplychain.module.sales.vo.SaleImportResultVO;
import com.supplychain.module.sales.vo.SaleOrderQueryVO;
import com.supplychain.module.sales.vo.SaleOrderSaveVO;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.wms.dto.InventoryMoveResult;
import com.supplychain.module.wms.entity.WmsWarehouse;
import com.supplychain.module.wms.support.StoreWarehouseSupport;
import com.supplychain.module.wms.support.WmsProductSupport;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 销售单 Service 实现
 * 销售是已发生的交易：登记即出库，不再走总部审核；成本在出库时点快照到明细，供毛利报表直接汇总
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SaleOrderServiceImpl implements SaleOrderService {

    /** 金额精度，与 sale_order.gross_amount decimal(14,2) 一致 */
    private static final int MONEY_SCALE = 2;

    /** 单价精度，与 sale_order_item.sale_price decimal(12,4) 一致 */
    private static final int PRICE_SCALE = 4;

    private static final int MAX_IMPORT_ROWS = 5000;

    /** 预检最多回传这么多条问题行，避免超宽文件把响应撑大；行数与完整错误仍按全量统计 */
    private static final int MAX_PREVIEW_ROWS = 500;

    /** 预检问题行分类：字段错误需改文件，商品未匹配可在预览里手工指定 */
    private static final String ROW_INVALID = "INVALID";
    private static final String ROW_UNMATCHED = "PRODUCT_UNMATCHED";

    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;

    private static final List<DateTimeFormatter> SALE_TIME_FORMATTERS = List.of(
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm"));

    private final SaleOrderMapper saleOrderMapper;
    private final SaleOrderItemMapper saleOrderItemMapper;
    private final SaleReturnOrderMapper saleReturnOrderMapper;
    private final SaleReturnItemMapper saleReturnItemMapper;
    private final StoreMapper storeMapper;
    private final StoreWarehouseSupport storeWarehouseSupport;
    private final WmsProductSupport productSupport;
    private final WmsStoreNameSupport storeNameSupport;
    private final SalesSupport salesSupport;
    private final SalesImportSupport salesImportSupport;

    @Override
    public PageResult<SaleOrderDTO> pageSales(PageParam param, SaleOrderQueryVO query) {
        Page<SaleOrder> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<SaleOrder> wrapper = new LambdaQueryWrapper<SaleOrder>()
                .eq(query.getStoreId() != null, SaleOrder::getStoreId, query.getStoreId())
                .eq(hasText(query.getStatus()), SaleOrder::getStatus, query.getStatus())
                .eq(hasText(query.getSourceType()), SaleOrder::getSourceType, query.getSourceType())
                .ge(query.getStartTime() != null, SaleOrder::getSaleTime, query.getStartTime())
                .le(query.getEndTime() != null, SaleOrder::getSaleTime, query.getEndTime())
                .orderByDesc(SaleOrder::getSaleTime)
                .orderByDesc(SaleOrder::getId);
        if (hasText(query.getKeyword())) {
            String keyword = query.getKeyword().trim();
            wrapper.and(q -> q.like(SaleOrder::getSaleNo, keyword)
                    .or().like(SaleOrder::getExternalNo, keyword));
        }

        Page<SaleOrder> result = saleOrderMapper.selectPage(page, wrapper);
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(result.getRecords().stream()
                .map(SaleOrder::getStoreId).distinct().collect(Collectors.toList()));
        List<SaleOrderDTO> records = result.getRecords().stream()
                .map(order -> toDTO(order, storeNames, Collections.emptyList(), Collections.emptyMap()))
                .collect(Collectors.toList());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public SaleOrderDTO detail(Long id, Long storeId) {
        SaleOrder order = saleOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("SALE_NOT_FOUND", "销售单不存在");
        }
        if (storeId != null && !storeId.equals(order.getStoreId())) {
            throw new BusinessException("FORBIDDEN", "无权查看该销售单");
        }
        List<SaleOrderItem> items = saleOrderItemMapper.selectList(new LambdaQueryWrapper<SaleOrderItem>()
                .eq(SaleOrderItem::getOrderId, id)
                .orderByAsc(SaleOrderItem::getId));
        Map<Long, BigDecimal> returnedMap = loadReturnedQty(items.stream()
                .map(SaleOrderItem::getId).collect(Collectors.toList()));
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(Collections.singletonList(order.getStoreId()));
        return toDTO(order, storeNames, items, returnedMap);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(SaleOrderSaveVO saveVO, Long storeId) {
        String sourceType = storeId != null ? SaleConstants.SOURCE_STORE : SaleConstants.SOURCE_MANUAL;
        return persist(saveVO, storeId, sourceType, "").getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id, Long storeId) {
        SaleOrder order = saleOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("SALE_NOT_FOUND", "销售单不存在");
        }
        if (storeId != null && !storeId.equals(order.getStoreId())) {
            throw new BusinessException("FORBIDDEN", "无权操作该销售单");
        }
        if (!SaleConstants.STATUS_EFFECTIVE.equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "只有生效的销售单可以作废，请刷新后查看");
        }
        requireWithinVoidWindow(order.getSaleTime());
        Long activeReturns = saleReturnOrderMapper.selectCount(new LambdaQueryWrapper<SaleReturnOrder>()
                .eq(SaleReturnOrder::getSaleOrderId, id)
                .eq(SaleReturnOrder::getStatus, SaleConstants.STATUS_EFFECTIVE));
        if (activeReturns != null && activeReturns > 0) {
            throw new BusinessException("SALE_HAS_RETURN", "该销售单已有退货记录，请先作废退货单");
        }

        List<SaleOrderItem> items = saleOrderItemMapper.selectList(new LambdaQueryWrapper<SaleOrderItem>()
                .eq(SaleOrderItem::getOrderId, id));
        if (items.isEmpty()) {
            throw new BusinessException("SALE_ITEM_MISSING", "销售单没有明细，不能作废");
        }
        LocalDateTime now = LocalDateTime.now();
        Long operatorId = LoginUserUtil.getOperatorId();
        String operatorName = LoginUserUtil.getOperatorName();
        // 与出库扣减保持同一加锁顺序
        items.stream().sorted(Comparator.comparing(SaleOrderItem::getProductId))
                .forEach(item -> salesSupport.reverseSale(order, item, operatorId, operatorName));

        int rows = saleOrderMapper.update(null, new LambdaUpdateWrapper<SaleOrder>()
                .eq(SaleOrder::getId, id)
                .eq(SaleOrder::getStatus, SaleConstants.STATUS_EFFECTIVE)
                .set(SaleOrder::getStatus, SaleConstants.STATUS_VOID)
                .set(SaleOrder::getVoidTime, now)
                .set(SaleOrder::getVoidId, operatorId)
                .set(SaleOrder::getVoidName, operatorName)
                .set(SaleOrder::getVoidReason, "销售单作废")
                .set(SaleOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "销售单状态已变更，请刷新后重试");
        }
        log.info("[销售作废] saleNo: {}, operator: {}", order.getSaleNo(), operatorName);
    }

    @Override
    public SaleImportPreviewVO previewImport(MultipartFile file) {
        SaleImportPreviewVO preview = new SaleImportPreviewVO();
        String fileError = validateFile(file);
        if (fileError != null) {
            preview.setMessage(fileError);
            return preview;
        }
        try (Workbook workbook = createWorkbook(file)) {
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                preview.setMessage("Excel文件无有效工作表");
                return preview;
            }
            List<String> header = readHeader(sheet.getRow(0));
            // 预检是唯一会调用模型的地方：认列结论随预览回显给人工确认，提交时只重放不再调用模型
            SalesImportSupport.Resolution resolution = salesImportSupport.resolve(header, true);
            preview.setMappings(resolution.mappings());
            preview.setAiStatus(resolution.aiStatus());
            preview.setAiMessage(resolution.aiMessage());
            preview.setUnmappedHeaders(salesImportSupport.unmappedHeaders(header, resolution.layout()));
            List<String> missing = salesImportSupport.missingRequiredLabels(resolution.layout());
            if (!missing.isEmpty()) {
                preview.setMissingColumns(missing);
                preview.setMessage("缺少必需列：" + String.join("、", missing) + "，请调整表头后重新预检");
                return preview;
            }
            if (sheet.getLastRowNum() > MAX_IMPORT_ROWS) {
                preview.setMessage("导入行数不能超过" + MAX_IMPORT_ROWS + "行");
                return preview;
            }
            ScanOutcome outcome = scan(sheet, resolution.layout(),
                    buildProductIndex(sheet, resolution.layout(), Collections.emptyMap()), Collections.emptyMap());
            fillPreview(preview, outcome);
            return preview;
        } catch (Exception e) {
            log.error("[销售导入预检] Excel文件解析失败", e);
            preview.setMessage("Excel文件解析失败，请检查文件格式后重试");
            return preview;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SaleImportResultVO importSales(MultipartFile file, SaleImportMappingVO mapping) {
        SaleImportResultVO result = new SaleImportResultVO();
        List<SaleImportResultVO.ImportError> errors = new ArrayList<>();
        result.setErrors(errors);
        String fileError = validateFile(file);
        if (fileError != null) {
            errors.add(new SaleImportResultVO.ImportError(0, "", "", "", fileError));
            result.setSuccess(false);
            return result;
        }

        ScanOutcome outcome;
        try (Workbook workbook = createWorkbook(file)) {
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                errors.add(new SaleImportResultVO.ImportError(0, "", "", "", "Excel文件无有效工作表"));
                result.setSuccess(false);
                return result;
            }
            if (sheet.getLastRowNum() > MAX_IMPORT_ROWS) {
                errors.add(new SaleImportResultVO.ImportError(0, "", "", "",
                        "导入行数不能超过" + MAX_IMPORT_ROWS + "行"));
                result.setSuccess(false);
                return result;
            }
            List<String> header = readHeader(sheet.getRow(0));
            // 提交不再调用模型：前端确认过的映射原样重放，没带映射时退回本地别名认列
            Map<String, Integer> layout = mapping != null && mapping.getMappings() != null
                    && !mapping.getMappings().isEmpty()
                    ? salesImportSupport.applyProvided(header, mapping.getMappings())
                    : salesImportSupport.resolve(header, false).layout();
            List<String> missing = salesImportSupport.missingRequiredLabels(layout);
            if (!missing.isEmpty()) {
                errors.add(new SaleImportResultVO.ImportError(0, "", "", "",
                        "缺少必需列：" + String.join("、", missing)));
                result.setSuccess(false);
                return result;
            }
            Map<Integer, Long> overrides = overridesOf(mapping);
            outcome = scan(sheet, layout, buildProductIndex(sheet, layout, overrides), overrides);
        } catch (Exception e) {
            log.error("[销售导入] Excel文件解析失败", e);
            errors.add(new SaleImportResultVO.ImportError(0, "", "", "", "Excel文件解析失败，请检查文件格式后重试"));
            result.setSuccess(false);
            return result;
        }

        result.setTotalRows(outcome.totalRows);
        if (outcome.totalRows == 0) {
            errors.add(new SaleImportResultVO.ImportError(0, "", "", "", "Excel中无有效数据行"));
            result.setSuccess(false);
            return result;
        }
        if (!outcome.problems.isEmpty()) {
            for (SaleImportPreviewVO.PreviewRow problem : outcome.problems) {
                errors.add(new SaleImportResultVO.ImportError(problem.getRowNum(), problem.getExternalNo(),
                        problem.getStoreCode(), problem.getProductCode(), problem.getMessage()));
            }
            result.setSuccess(false);
            return result;
        }
        return persistGroups(outcome.groups, result);
    }

    /**
     * 预检与提交共用逐行判定：硬错误（单号、门店、时间、数量、金额）先行，商品未匹配单列成可修正项。
     * 两阶段走同一套逻辑，预览看到的问题行就是提交会拦下的行，不会出现「预览通过、提交丢行」
     */
    private ScanOutcome scan(Sheet sheet, Map<String, Integer> layout, ProductIndex index,
                             Map<Integer, Long> overrides) {
        ScanOutcome outcome = new ScanOutcome();
        Map<String, Store> storeMap = storeMapper.selectList(new LambdaQueryWrapper<Store>()).stream()
                .collect(Collectors.toMap(Store::getStoreCode, store -> store, (first, second) -> first));
        for (int i = 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null || blankMappedRow(row, layout)) {
                continue;
            }
            outcome.totalRows++;
            // 行号按 Excel 显示的行次给：POI 下标从 0 起且首行是表头，直接用下标会让人对不上是哪一行
            int rowNum = i + 1;
            String externalNo = at(row, layout, SalesImportSupport.EXTERNAL_NO);
            String storeCode = at(row, layout, SalesImportSupport.STORE_CODE);
            String codeCell = at(row, layout, SalesImportSupport.PRODUCT_CODE);
            String nameCell = at(row, layout, SalesImportSupport.PRODUCT_NAME);
            String specCell = at(row, layout, SalesImportSupport.SPECIFICATION);
            String qtyText = at(row, layout, SalesImportSupport.QTY);

            if (externalNo.isEmpty()) {
                outcome.problem(rowNum, ROW_INVALID, "外部单号不能为空", externalNo, storeCode,
                        codeCell, nameCell, specCell, qtyText);
                continue;
            }
            Store store = storeMap.get(storeCode);
            if (store == null) {
                outcome.problem(rowNum, ROW_INVALID, String.format("门店编码 [%s] 在系统中不存在", storeCode),
                        externalNo, storeCode, codeCell, nameCell, specCell, qtyText);
                continue;
            }

            String key = store.getId() + "|" + externalNo;
            ImportGroup group = outcome.groupByKey.get(key);
            LocalDateTime saleTime = parseSaleTime(cellAt(row, layout, SalesImportSupport.SALE_TIME));
            if (saleTime == null && group != null) {
                // 同一外部单号的时间只需首行填写，后续行沿用
                saleTime = group.saleTime;
            }
            if (saleTime == null) {
                outcome.problem(rowNum, ROW_INVALID, "销售时间不能为空，格式 yyyy-MM-dd HH:mm:ss",
                        externalNo, storeCode, codeCell, nameCell, specCell, qtyText);
                continue;
            }
            if (group != null && !saleTime.equals(group.saleTime)) {
                outcome.problem(rowNum, ROW_INVALID, "同一外部单号的销售时间必须一致",
                        externalNo, storeCode, codeCell, nameCell, specCell, qtyText);
                continue;
            }
            BigDecimal qty = parseDecimal(qtyText);
            if (qty == null || qty.signum() <= 0) {
                outcome.problem(rowNum, ROW_INVALID, "数量必须为大于 0 的数字",
                        externalNo, storeCode, codeCell, nameCell, specCell, qtyText);
                continue;
            }
            BigDecimal price = parseDecimal(at(row, layout, SalesImportSupport.SALE_PRICE));
            if (price != null && price.signum() < 0) {
                outcome.problem(rowNum, ROW_INVALID, "成交单价不能为负数",
                        externalNo, storeCode, codeCell, nameCell, specCell, qtyText);
                continue;
            }
            BigDecimal lineDiscount = parseDecimal(at(row, layout, SalesImportSupport.LINE_DISCOUNT));
            if (lineDiscount != null && lineDiscount.signum() < 0) {
                outcome.problem(rowNum, ROW_INVALID, "行折扣不能为负数",
                        externalNo, storeCode, codeCell, nameCell, specCell, qtyText);
                continue;
            }
            BigDecimal docDiscount = parseDecimal(at(row, layout, SalesImportSupport.DOC_DISCOUNT));
            if (docDiscount != null && docDiscount.signum() < 0) {
                outcome.problem(rowNum, ROW_INVALID, "整单折扣不能为负数",
                        externalNo, storeCode, codeCell, nameCell, specCell, qtyText);
                continue;
            }

            Product product = null;
            String unmatched = null;
            Long overrideId = overrides.get(rowNum);
            if (overrideId != null) {
                product = index.byId(overrideId);
                if (product == null) {
                    outcome.problem(rowNum, ROW_INVALID, "指定的商品不存在或已删除",
                            externalNo, storeCode, codeCell, nameCell, specCell, qtyText);
                    continue;
                }
            } else if (codeCell.isEmpty() && nameCell.isEmpty()) {
                outcome.problem(rowNum, ROW_INVALID, "商品编码或商品名称不能为空",
                        externalNo, storeCode, codeCell, nameCell, specCell, qtyText);
                continue;
            } else {
                ProductIndex.Match match = index.match(codeCell, nameCell, specCell);
                product = match.product();
                unmatched = match.message();
            }
            if (product == null) {
                outcome.problem(rowNum, ROW_UNMATCHED, unmatched,
                        externalNo, storeCode, codeCell, nameCell, specCell, qtyText);
                continue;
            }
            if (price == null) {
                price = product.getReferencePrice();
            }
            if (price == null) {
                outcome.problem(rowNum, ROW_INVALID, "成交单价为空且商品没有参考价",
                        externalNo, storeCode, codeCell, nameCell, specCell, qtyText);
                continue;
            }

            if (group == null) {
                group = new ImportGroup();
                group.externalNo = externalNo;
                group.storeId = store.getId();
                group.saleTime = saleTime;
                group.remark = at(row, layout, SalesImportSupport.REMARK);
                group.docDiscount = docDiscount;
                outcome.groupByKey.put(key, group);
                outcome.groups.add(group);
            } else if (docDiscount != null && group.docDiscount != null
                    && docDiscount.compareTo(group.docDiscount) != 0) {
                outcome.problem(rowNum, ROW_INVALID, "同一外部单号的整单折扣必须一致",
                        externalNo, storeCode, codeCell, nameCell, specCell, qtyText);
                continue;
            } else if (group.docDiscount == null) {
                group.docDiscount = docDiscount;
            }
            // 落库时同一单重复商品会被 buildItems 拦下，那时已经没有行号了，所以在这里按行报出来
            if (!group.productIds.add(product.getId())) {
                outcome.problem(rowNum, ROW_INVALID, "同一外部单号内该商品重复，请合并销售数量",
                        externalNo, storeCode, codeCell, nameCell, specCell, qtyText);
                continue;
            }
            SaleOrderSaveVO.Item item = new SaleOrderSaveVO.Item();
            item.setProductId(product.getId());
            item.setQty(qty);
            item.setSalePrice(price);
            item.setDiscountAmount(lineDiscount);
            item.setRemark(at(row, layout, SalesImportSupport.REMARK));
            group.items.add(item);
            outcome.okRows++;
        }
        return outcome;
    }

    /**
     * 一次扫描就能确定要哪些商品：编码列、名称列与手工指定的商品ID一起批量取回。
     * 编码写错时不回退按名称猜，避免把 A 商品的销售记到同名的 B 商品上
     */
    private ProductIndex buildProductIndex(Sheet sheet, Map<String, Integer> layout, Map<Integer, Long> overrides) {
        Set<String> codes = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (int i = 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null || blankMappedRow(row, layout)) {
                continue;
            }
            String code = at(row, layout, SalesImportSupport.PRODUCT_CODE);
            String name = at(row, layout, SalesImportSupport.PRODUCT_NAME);
            if (!code.isEmpty()) {
                codes.add(code);
            }
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        ProductIndex index = new ProductIndex();
        productSupport.loadProductsByCodes(codes).values().forEach(index::add);
        productSupport.loadProductsByNames(names).forEach(index::add);
        if (!overrides.isEmpty()) {
            productSupport.loadProducts(new ArrayList<>(new LinkedHashSet<>(overrides.values())))
                    .values().forEach(index::add);
        }
        return index;
    }

    private SaleImportResultVO persistGroups(List<ImportGroup> groups, SaleImportResultVO result) {
        Map<String, Long> existingKeys = loadExistingExternalNos(groups);
        List<SaleOrder> created = new ArrayList<>();
        int importedRows = 0;
        for (ImportGroup group : groups) {
            String key = group.storeId + "|" + group.externalNo;
            if (existingKeys.containsKey(key)) {
                result.setSkippedOrders(result.getSkippedOrders() + 1);
                continue;
            }
            SaleOrderSaveVO saveVO = new SaleOrderSaveVO();
            saveVO.setStoreId(group.storeId);
            saveVO.setSaleTime(group.saleTime);
            saveVO.setDiscountAmount(group.docDiscount);
            saveVO.setRemark(group.remark);
            saveVO.setItems(group.items);
            created.add(persist(saveVO, null, SaleConstants.SOURCE_IMPORT, group.externalNo));
            importedRows += group.items.size();
        }
        result.setSuccess(true);
        result.setImportedOrders(created.size());
        result.setImportedRows(importedRows);
        result.setSaleNos(created.stream().map(SaleOrder::getSaleNo).collect(Collectors.toList()));
        log.info("[销售导入] groups: {}, created: {}, skipped: {}, rows: {}",
                groups.size(), created.size(), result.getSkippedOrders(), importedRows);
        return result;
    }

    private void fillPreview(SaleImportPreviewVO preview, ScanOutcome outcome) {
        preview.setTotalRows(outcome.totalRows);
        preview.setOkRows(outcome.okRows);
        preview.setInvalidRows(outcome.invalidRows);
        preview.setUnmatchedRows(outcome.unmatchedRows);
        preview.setProblemRows(outcome.problems.size() <= MAX_PREVIEW_ROWS
                ? outcome.problems
                : new ArrayList<>(outcome.problems.subList(0, MAX_PREVIEW_ROWS)));
        if (outcome.totalRows == 0) {
            preview.setReadyToImport(false);
            preview.setMessage("Excel中无有效数据行");
            return;
        }
        if (!outcome.problems.isEmpty()) {
            preview.setReadyToImport(false);
            preview.setMessage(String.format("共 %d 行，其中 %d 行字段有误、%d 行商品未匹配，处理后才能导入",
                    outcome.totalRows, outcome.invalidRows, outcome.unmatchedRows));
            return;
        }
        preview.setReadyToImport(true);
        preview.setMessage(String.format("共 %d 行，表头与商品均已匹配，可导入", outcome.totalRows));
    }

    private Map<Integer, Long> overridesOf(SaleImportMappingVO mapping) {
        Map<Integer, Long> overrides = new HashMap<>();
        if (mapping == null || mapping.getOverrides() == null) {
            return overrides;
        }
        for (SaleImportMappingVO.RowOverride override : mapping.getOverrides()) {
            if (override != null && override.getRowNum() != null && override.getProductId() != null) {
                overrides.put(override.getRowNum(), override.getProductId());
            }
        }
        return overrides;
    }

    private List<String> readHeader(Row headerRow) {
        List<String> header = new ArrayList<>();
        if (headerRow == null) {
            return header;
        }
        int lastCell = Math.max(headerRow.getLastCellNum(), 0);
        for (int i = 0; i < lastCell; i++) {
            header.add(cellText(headerRow.getCell(i)));
        }
        return header;
    }

    private String at(Row row, Map<String, Integer> layout, String target) {
        Integer index = layout.get(target);
        return index == null ? "" : cellText(row.getCell(index));
    }

    private Cell cellAt(Row row, Map<String, Integer> layout, String target) {
        Integer index = layout.get(target);
        return index == null ? null : row.getCell(index);
    }

    /** 只看映射到的列：这一整行为空才算空行，未映射列里的残留不影响数据行判定 */
    private boolean blankMappedRow(Row row, Map<String, Integer> layout) {
        for (Integer index : new LinkedHashSet<>(layout.values())) {
            if (!cellText(row.getCell(index)).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * 落库一张销售单：校验门店与商品、分摊折扣、先出库后写明细，成本取本次出库成本
     */
    private SaleOrder persist(SaleOrderSaveVO saveVO, Long storeId, String sourceType, String externalNo) {
        if (saveVO == null || saveVO.getItems() == null || saveVO.getItems().isEmpty()) {
            throw new BusinessException("PARAM_INVALID", "销售明细不能为空");
        }
        Long targetStoreId = storeId != null ? storeId : saveVO.getStoreId();
        if (targetStoreId == null) {
            throw new BusinessException("PARAM_INVALID", "请选择销售门店");
        }
        if (storeMapper.selectById(targetStoreId) == null) {
            throw new BusinessException("STORE_NOT_FOUND", "门店不存在");
        }
        WmsWarehouse warehouse = storeWarehouseSupport.ensureWarehouse(targetStoreId);
        List<SaleOrderItem> items = buildItems(saveVO.getItems());
        applyDiscounts(items, saveVO.getDiscountAmount());

        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal grossAmount = BigDecimal.ZERO;
        BigDecimal discountAmount = BigDecimal.ZERO;
        BigDecimal netAmount = BigDecimal.ZERO;
        for (SaleOrderItem item : items) {
            totalQty = totalQty.add(item.getQty());
            grossAmount = grossAmount.add(item.getGrossAmount());
            discountAmount = discountAmount.add(item.getDiscountAmount());
            netAmount = netAmount.add(item.getNetAmount());
        }

        BigDecimal totalCostAmount = BigDecimal.ZERO;
        SaleOrder order = new SaleOrder();
        order.setSaleNo(SaleConstants.SALE_NO_PREFIX + IdUtil.getSnowflakeNextIdStr());
        order.setStoreId(targetStoreId);
        order.setWarehouseId(warehouse.getId());
        order.setSaleTime(saveVO.getSaleTime() != null ? saveVO.getSaleTime() : LocalDateTime.now());
        order.setSourceType(sourceType);
        // 手工登记落 NULL 而不是空串：uk_sale_external 对非空值去重，空串会让同店第二单撞唯一键
        order.setExternalNo(hasText(externalNo) ? externalNo.trim() : null);
        order.setStatus(SaleConstants.STATUS_EFFECTIVE);
        order.setTotalQty(totalQty);
        order.setGrossAmount(grossAmount);
        order.setDiscountAmount(discountAmount);
        order.setNetAmount(netAmount);
        order.setTotalCostAmount(totalCostAmount);
        order.setOperatorId(LoginUserUtil.getOperatorId());
        order.setOperatorName(LoginUserUtil.getOperatorName());
        order.setRemark(nullToEmpty(saveVO.getRemark()));
        saleOrderMapper.insert(order);

        Long operatorId = LoginUserUtil.getOperatorId();
        String operatorName = LoginUserUtil.getOperatorName();
        // 按商品ID升序出库，与其它单据保持同一加锁顺序；明细仍按录入顺序落库
        List<SaleOrderItem> moveOrder = new ArrayList<>(items);
        moveOrder.sort(Comparator.comparing(SaleOrderItem::getProductId));
        for (SaleOrderItem item : moveOrder) {
            InventoryMoveResult move = salesSupport.moveSaleOut(order, item, operatorId, operatorName);
            item.setCostUnit(move.getUnitCost().setScale(PRICE_SCALE, RoundingMode.HALF_UP));
            item.setCostAmount(move.getCostAmount().abs().setScale(MONEY_SCALE, RoundingMode.HALF_UP));
            totalCostAmount = totalCostAmount.add(item.getCostAmount());
        }
        for (SaleOrderItem item : items) {
            item.setOrderId(order.getId());
            saleOrderItemMapper.insert(item);
        }
        saleOrderMapper.update(null, new LambdaUpdateWrapper<SaleOrder>()
                .eq(SaleOrder::getId, order.getId())
                .set(SaleOrder::getTotalCostAmount, totalCostAmount));
        order.setTotalCostAmount(totalCostAmount);

        log.info("[销售登记] saleNo: {}, storeId: {}, sourceType: {}, netAmount: {}, costAmount: {}, items: {}",
                order.getSaleNo(), targetStoreId, sourceType, netAmount, totalCostAmount, items.size());
        return order;
    }

    /**
     * 按商品资料生成明细快照，单价留空取商品参考价
     */
    private List<SaleOrderItem> buildItems(List<SaleOrderSaveVO.Item> sourceItems) {
        List<Long> productIds = new ArrayList<>(sourceItems.size());
        for (SaleOrderSaveVO.Item source : sourceItems) {
            if (source.getProductId() == null) {
                throw new BusinessException("SALE_ITEM_MISSING", "销售明细缺少商品");
            }
            if (nvl(source.getQty()).signum() <= 0) {
                throw new BusinessException("PARAM_INVALID", "销售数量必须大于 0");
            }
            if (source.getSalePrice() != null && source.getSalePrice().signum() < 0) {
                throw new BusinessException("PARAM_INVALID", "成交单价不能为负数");
            }
            productIds.add(source.getProductId());
        }
        Map<Long, Product> productMap = productSupport.requireProducts(productIds, "同一商品不能重复登记，请合并销售数量");

        List<SaleOrderItem> items = new ArrayList<>(sourceItems.size());
        for (SaleOrderSaveVO.Item source : sourceItems) {
            Product product = productMap.get(source.getProductId());
            BigDecimal qty = nvl(source.getQty()).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
            if (qty.signum() <= 0) {
                throw new BusinessException("PARAM_INVALID",
                        String.format("商品[%s]销售数量必须大于 0", nullToEmpty(product.getProductName())));
            }
            SaleOrderItem item = new SaleOrderItem();
            item.setProductId(product.getId());
            item.setProductCode(nullToEmpty(product.getProductCode()));
            item.setProductName(nullToEmpty(product.getProductName()));
            item.setSpecification(nullToEmpty(product.getSpecification()));
            item.setUnit(nullToEmpty(product.getUnit()));
            item.setQty(qty);
            BigDecimal price = source.getSalePrice() != null ? source.getSalePrice() : product.getReferencePrice();
            if (price == null) {
                throw new BusinessException("PARAM_INVALID",
                        String.format("商品[%s]未填写成交价，且商品资料没有参考价", nullToEmpty(product.getProductName())));
            }
            item.setSalePrice(price.setScale(PRICE_SCALE, RoundingMode.HALF_UP));
            item.setDiscountAmount(nvl(source.getDiscountAmount()));
            item.setRemark(nullToEmpty(source.getRemark()));
            items.add(item);
        }
        return items;
    }

    /**
     * 行折扣先行扣减，整单折扣按行净额比例摊销；小数部分按从大到小逐分补齐，
     * 保证每行分摊非负且合计恰好等于整单折扣
     */
    private void applyDiscounts(List<SaleOrderItem> items, BigDecimal docDiscount) {
        BigDecimal totalLineNet = BigDecimal.ZERO;
        for (SaleOrderItem item : items) {
            BigDecimal gross = item.getQty().multiply(item.getSalePrice()).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
            item.setGrossAmount(gross);
            BigDecimal lineDiscount = nvl(item.getDiscountAmount()).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
            if (lineDiscount.signum() < 0) {
                throw new BusinessException("DISCOUNT_INVALID", "行折扣不能为负数");
            }
            if (lineDiscount.compareTo(gross) > 0) {
                throw new BusinessException("DISCOUNT_INVALID",
                        String.format("商品[%s]行折扣不能超过折前金额", item.getProductName()));
            }
            item.setDiscountAmount(lineDiscount);
            item.setNetAmount(gross.subtract(lineDiscount));
            totalLineNet = totalLineNet.add(item.getNetAmount());
        }

        BigDecimal doc = nvl(docDiscount).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        if (doc.signum() < 0) {
            throw new BusinessException("DISCOUNT_INVALID", "整单折扣不能为负数");
        }
        if (doc.compareTo(totalLineNet) > 0) {
            throw new BusinessException("DISCOUNT_INVALID", "整单折扣不能超过折后销售额");
        }
        if (doc.signum() == 0 || totalLineNet.signum() == 0) {
            return;
        }

        List<BigDecimal> fractions = new ArrayList<>(items.size());
        List<BigDecimal> shares = new ArrayList<>(items.size());
        BigDecimal allocated = BigDecimal.ZERO;
        for (SaleOrderItem item : items) {
            BigDecimal exact = doc.multiply(item.getNetAmount())
                    .divide(totalLineNet, MONEY_SCALE + 4, RoundingMode.HALF_UP);
            BigDecimal share = exact.setScale(MONEY_SCALE, RoundingMode.DOWN);
            fractions.add(exact.subtract(share));
            shares.add(share);
            allocated = allocated.add(share);
        }
        List<Integer> remainderOrder = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            remainderOrder.add(i);
        }
        remainderOrder.sort((left, right) -> {
            int compared = fractions.get(right).compareTo(fractions.get(left));
            return compared != 0 ? compared : Integer.compare(left, right);
        });
        int remainderCents = doc.subtract(allocated).movePointRight(2).intValueExact();
        BigDecimal cent = new BigDecimal("0.01");
        for (int i = 0; i < remainderCents; i++) {
            int index = remainderOrder.get(i % remainderOrder.size());
            shares.set(index, shares.get(index).add(cent));
        }

        for (int i = 0; i < items.size(); i++) {
            SaleOrderItem item = items.get(i);
            BigDecimal share = shares.get(i);
            item.setDiscountAmount(item.getDiscountAmount().add(share));
            item.setNetAmount(item.getNetAmount().subtract(share));
            if (item.getNetAmount().signum() < 0) {
                throw new BusinessException("DISCOUNT_INVALID",
                        String.format("商品[%s]折扣分摊后净额不能为负数", item.getProductName()));
            }
        }
    }

    /**
     * 作废窗口：销售业务时间在当日或次日，跨期只能走销售退货
     */
    private void requireWithinVoidWindow(LocalDateTime businessTime) {
        LocalDate today = LocalDate.now();
        if (businessTime != null && businessTime.toLocalDate().isBefore(today.minusDays(1))) {
            throw new BusinessException("SALE_VOID_EXPIRED", "仅支持作废当日或次日的单据，跨期请登记销售退货");
        }
    }

    /**
     * 已存在的门店+外部单号组合，导入时幂等跳过
     */
    private Map<String, Long> loadExistingExternalNos(java.util.Collection<ImportGroup> groups) {
        if (groups.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> storeIds = groups.stream().map(group -> group.storeId).distinct().collect(Collectors.toList());
        List<String> externalNos = groups.stream().map(group -> group.externalNo).distinct().collect(Collectors.toList());
        Map<String, Long> keys = new HashMap<>();
        for (SaleOrder order : saleOrderMapper.selectList(new LambdaQueryWrapper<SaleOrder>()
                .select(SaleOrder::getId, SaleOrder::getStoreId, SaleOrder::getExternalNo)
                .in(SaleOrder::getStoreId, storeIds)
                .in(SaleOrder::getExternalNo, externalNos))) {
            keys.put(order.getStoreId() + "|" + order.getExternalNo(), order.getId());
        }
        return keys;
    }

    private Map<Long, BigDecimal> loadReturnedQty(List<Long> saleItemIds) {
        if (saleItemIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, BigDecimal> returnedMap = new HashMap<>();
        for (SaleItemReturnedDTO row : saleReturnItemMapper.selectReturnedQty(saleItemIds)) {
            returnedMap.put(row.getSaleItemId(), nvl(row.getQty()));
        }
        return returnedMap;
    }

    private String validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return "文件不能为空";
        }
        String filename = file.getOriginalFilename();
        if (filename == null || (!filename.toLowerCase().endsWith(".xls")
                && !filename.toLowerCase().endsWith(".xlsx"))) {
            return "文件格式不正确，仅支持 .xls 或 .xlsx 格式";
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            return "文件大小不能超过10MB";
        }
        return null;
    }

    private Workbook createWorkbook(MultipartFile file) throws Exception {
        String filename = file.getOriginalFilename();
        if (filename != null && filename.toLowerCase().endsWith(".xlsx")) {
            return new XSSFWorkbook(file.getInputStream());
        }
        return new HSSFWorkbook(file.getInputStream());
    }

    private String cellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                double value = cell.getNumericCellValue();
                if (value == Math.floor(value) && !Double.isInfinite(value)) {
                    yield String.valueOf((long) value);
                }
                yield String.valueOf(value);
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> {
                try {
                    yield String.valueOf(cell.getNumericCellValue());
                } catch (Exception e) {
                    yield cell.getStringCellValue().trim();
                }
            }
            default -> "";
        };
    }

    private LocalDateTime parseSaleTime(Cell cell) {
        if (cell == null) {
            return null;
        }
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue();
        }
        String text = cellText(cell);
        if (text.isEmpty()) {
            return null;
        }
        for (DateTimeFormatter formatter : SALE_TIME_FORMATTERS) {
            try {
                return LocalDateTime.parse(text, formatter);
            } catch (Exception ignored) {
                // 换下一个格式继续尝试
            }
        }
        try {
            return LocalDate.parse(text).atStartOfDay();
        } catch (Exception e) {
            return null;
        }
    }

    private BigDecimal parseDecimal(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private SaleOrderDTO toDTO(SaleOrder order, Map<Long, String> storeNames,
                               List<SaleOrderItem> items, Map<Long, BigDecimal> returnedMap) {
        SaleOrderDTO dto = new SaleOrderDTO();
        dto.setId(order.getId());
        dto.setSaleNo(order.getSaleNo());
        dto.setStoreId(order.getStoreId());
        dto.setStoreName(storeNames.get(order.getStoreId()));
        dto.setWarehouseId(order.getWarehouseId());
        dto.setSaleTime(order.getSaleTime());
        dto.setSourceType(order.getSourceType());
        dto.setExternalNo(order.getExternalNo());
        dto.setStatus(order.getStatus());
        dto.setTotalQty(order.getTotalQty());
        dto.setGrossAmount(order.getGrossAmount());
        dto.setDiscountAmount(order.getDiscountAmount());
        dto.setNetAmount(order.getNetAmount());
        dto.setTotalCostAmount(order.getTotalCostAmount());
        dto.setOperatorName(order.getOperatorName());
        dto.setCreateTime(order.getCreateTime());
        dto.setVoidTime(order.getVoidTime());
        dto.setVoidName(order.getVoidName());
        dto.setVoidReason(order.getVoidReason());
        dto.setRemark(order.getRemark());
        dto.setItems(items.stream().map(item -> toItemDTO(item, returnedMap)).collect(Collectors.toList()));
        return dto;
    }

    private SaleOrderItemDTO toItemDTO(SaleOrderItem source, Map<Long, BigDecimal> returnedMap) {
        SaleOrderItemDTO dto = new SaleOrderItemDTO();
        dto.setId(source.getId());
        dto.setProductId(source.getProductId());
        dto.setProductCode(source.getProductCode());
        dto.setProductName(source.getProductName());
        dto.setSpecification(source.getSpecification());
        dto.setUnit(source.getUnit());
        dto.setQty(source.getQty());
        dto.setSalePrice(source.getSalePrice());
        dto.setGrossAmount(source.getGrossAmount());
        dto.setDiscountAmount(source.getDiscountAmount());
        dto.setNetAmount(source.getNetAmount());
        dto.setCostUnit(source.getCostUnit());
        dto.setCostAmount(source.getCostAmount());
        dto.setReturnedQty(returnedMap.getOrDefault(source.getId(), BigDecimal.ZERO));
        dto.setRemark(source.getRemark());
        return dto;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /**
     * 导入时同一门店同一外部单号的多行合并成一张销售单
     */
    private static class ImportGroup {
        private String externalNo;
        private Long storeId;
        private LocalDateTime saleTime;
        private BigDecimal docDiscount;
        private String remark;
        private final List<SaleOrderSaveVO.Item> items = new ArrayList<>();
        private final Set<Long> productIds = new LinkedHashSet<>();
    }

    /** 一次扫描的结果：可落库的单据分组与问题行，预览与提交共用 */
    private static class ScanOutcome {
        private final List<ImportGroup> groups = new ArrayList<>();
        private final Map<String, ImportGroup> groupByKey = new LinkedHashMap<>();
        private final List<SaleImportPreviewVO.PreviewRow> problems = new ArrayList<>();
        private int totalRows;
        private int okRows;
        private int invalidRows;
        private int unmatchedRows;

        private void problem(int rowNum, String status, String message, String externalNo, String storeCode,
                             String productCode, String productName, String specification, String qtyText) {
            SaleImportPreviewVO.PreviewRow row = new SaleImportPreviewVO.PreviewRow();
            row.setRowNum(rowNum);
            row.setStatus(status);
            row.setMessage(message);
            row.setExternalNo(externalNo);
            row.setStoreCode(storeCode);
            row.setProductCode(productCode);
            row.setProductName(productName);
            row.setSpecification(specification);
            row.setQtyText(qtyText);
            problems.add(row);
            if (ROW_UNMATCHED.equals(status)) {
                unmatchedRows++;
            } else {
                invalidRows++;
            }
        }
    }

    /** 商品匹配索引：编码只按编码认，名称按归一后的全名，同名多个时用规格消歧 */
    private static class ProductIndex {

        private final Map<String, Product> byCode = new LinkedHashMap<>();
        private final Map<Long, Product> byId = new LinkedHashMap<>();
        private final Map<String, List<Product>> byName = new LinkedHashMap<>();
        private final Map<String, List<Product>> byNameSpec = new LinkedHashMap<>();

        private void add(Product product) {
            if (product == null) {
                return;
            }
            byId.putIfAbsent(product.getId(), product);
            String code = product.getProductCode();
            if (code != null && !code.isEmpty()) {
                byCode.putIfAbsent(code, product);
            }
            String name = SalesImportSupport.normalize(product.getProductName());
            if (!name.isEmpty()) {
                byName.computeIfAbsent(name, key -> new ArrayList<>()).add(product);
                byNameSpec.computeIfAbsent(name + "|" + SalesImportSupport.normalize(product.getSpecification()),
                        key -> new ArrayList<>()).add(product);
            }
        }

        private Product byId(Long productId) {
            return byId.get(productId);
        }

        private Match match(String code, String name, String spec) {
            if (!code.isEmpty()) {
                Product product = byCode.get(code);
                if (product != null) {
                    return new Match(product, null);
                }
                return new Match(null, String.format("商品编码 [%s] 未匹配到商品，请在预览中指定", code));
            }
            String nameKey = SalesImportSupport.normalize(name);
            List<Product> candidates = byName.get(nameKey);
            if (candidates == null || candidates.isEmpty()) {
                return new Match(null, String.format("商品名称 [%s] 未匹配到商品，请在预览中指定", name));
            }
            if (candidates.size() == 1) {
                return new Match(candidates.get(0), null);
            }
            List<Product> bySpec = byNameSpec.get(nameKey + "|" + SalesImportSupport.normalize(spec));
            if (bySpec != null && bySpec.size() == 1) {
                return new Match(bySpec.get(0), null);
            }
            return new Match(null, String.format("商品名称 [%s] 匹配到多个商品，请在预览中指定", name));
        }

        private record Match(Product product, String message) {
        }
    }
}
