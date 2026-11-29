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
import com.supplychain.module.sales.support.SalesSupport;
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
    @Transactional(rollbackFor = Exception.class)
    public SaleImportResultVO importSales(MultipartFile file) {
        SaleImportResultVO result = new SaleImportResultVO();
        List<SaleImportResultVO.ImportError> errors = new ArrayList<>();
        result.setErrors(errors);
        String fileError = validateFile(file);
        if (fileError != null) {
            errors.add(new SaleImportResultVO.ImportError(0, "", "", "", fileError));
            result.setSuccess(false);
            return result;
        }

        Map<String, Store> storeMap = storeMapper.selectList(new LambdaQueryWrapper<Store>()).stream()
                .collect(Collectors.toMap(Store::getStoreCode, store -> store, (first, second) -> first));
        Map<String, ImportGroup> groups = new LinkedHashMap<>();
        int totalRows = 0;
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
            Set<String> productCodes = new HashSet<>();
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null || isBlankRow(row)) {
                    continue;
                }
                String code = cellText(row.getCell(3));
                if (!code.isEmpty()) {
                    productCodes.add(code);
                }
            }
            Map<String, Product> productMap = productSupport.loadProductsByCodes(productCodes);

            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null || isBlankRow(row)) {
                    continue;
                }
                totalRows++;
                int rowNum = i;
                String externalNo = cellText(row.getCell(0));
                String storeCode = cellText(row.getCell(1));
                String productCode = cellText(row.getCell(3));
                if (externalNo.isEmpty()) {
                    errors.add(new SaleImportResultVO.ImportError(rowNum, externalNo, storeCode, productCode, "外部单号不能为空"));
                    continue;
                }
                Store store = storeMap.get(storeCode);
                if (store == null) {
                    errors.add(new SaleImportResultVO.ImportError(rowNum, externalNo, storeCode, productCode,
                            String.format("门店编码 [%s] 在系统中不存在", storeCode)));
                    continue;
                }
                if (productCode.isEmpty()) {
                    errors.add(new SaleImportResultVO.ImportError(rowNum, externalNo, storeCode, productCode, "商品编码不能为空"));
                    continue;
                }
                Product product = productMap.get(productCode);
                if (product == null) {
                    errors.add(new SaleImportResultVO.ImportError(rowNum, externalNo, storeCode, productCode,
                            String.format("商品编码 [%s] 在系统中不存在", productCode)));
                    continue;
                }

                String key = store.getId() + "|" + externalNo;
                ImportGroup group = groups.get(key);
                LocalDateTime saleTime = parseSaleTime(row.getCell(2));
                if (saleTime == null && group != null) {
                    // 同一外部单号的时间只需首行填写，后续行沿用
                    saleTime = group.saleTime;
                }
                if (saleTime == null) {
                    errors.add(new SaleImportResultVO.ImportError(rowNum, externalNo, storeCode, productCode,
                            "销售时间不能为空，格式 yyyy-MM-dd HH:mm:ss"));
                    continue;
                }
                if (group != null && !saleTime.equals(group.saleTime)) {
                    errors.add(new SaleImportResultVO.ImportError(rowNum, externalNo, storeCode, productCode,
                            "同一外部单号的销售时间必须一致"));
                    continue;
                }
                BigDecimal qty = parseDecimal(cellText(row.getCell(4)));
                if (qty == null || qty.signum() <= 0) {
                    errors.add(new SaleImportResultVO.ImportError(rowNum, externalNo, storeCode, productCode,
                            "数量必须为大于 0 的数字"));
                    continue;
                }
                BigDecimal price = parseDecimal(cellText(row.getCell(5)));
                if (price == null) {
                    price = product.getReferencePrice();
                }
                if (price == null) {
                    errors.add(new SaleImportResultVO.ImportError(rowNum, externalNo, storeCode, productCode,
                            "成交单价为空且商品没有参考价"));
                    continue;
                }
                if (price.signum() < 0) {
                    errors.add(new SaleImportResultVO.ImportError(rowNum, externalNo, storeCode, productCode, "成交单价不能为负数"));
                    continue;
                }
                BigDecimal lineDiscount = parseDecimal(cellText(row.getCell(6)));
                if (lineDiscount != null && lineDiscount.signum() < 0) {
                    errors.add(new SaleImportResultVO.ImportError(rowNum, externalNo, storeCode, productCode, "行折扣不能为负数"));
                    continue;
                }
                BigDecimal docDiscount = parseDecimal(cellText(row.getCell(7)));
                if (docDiscount != null && docDiscount.signum() < 0) {
                    errors.add(new SaleImportResultVO.ImportError(rowNum, externalNo, storeCode, productCode, "整单折扣不能为负数"));
                    continue;
                }

                if (group == null) {
                    group = new ImportGroup();
                    group.externalNo = externalNo;
                    group.storeId = store.getId();
                    group.storeCode = storeCode;
                    group.saleTime = saleTime;
                    group.remark = cellText(row.getCell(8));
                    group.docDiscount = docDiscount;
                    groups.put(key, group);
                } else {
                    if (docDiscount != null && group.docDiscount != null
                            && docDiscount.compareTo(group.docDiscount) != 0) {
                        errors.add(new SaleImportResultVO.ImportError(rowNum, externalNo, storeCode, productCode,
                                "同一外部单号的整单折扣必须一致"));
                        continue;
                    }
                    if (group.docDiscount == null) {
                        group.docDiscount = docDiscount;
                    }
                }
                SaleOrderSaveVO.Item item = new SaleOrderSaveVO.Item();
                item.setProductId(product.getId());
                item.setQty(qty);
                item.setSalePrice(price);
                item.setDiscountAmount(lineDiscount);
                item.setRemark(cellText(row.getCell(8)));
                group.items.add(item);
            }
        } catch (Exception e) {
            log.error("[销售导入] Excel文件解析失败", e);
            errors.add(new SaleImportResultVO.ImportError(0, "", "", "", "Excel文件解析失败，请检查文件格式后重试"));
            result.setSuccess(false);
            return result;
        }

        result.setTotalRows(totalRows);
        if (totalRows == 0) {
            errors.add(new SaleImportResultVO.ImportError(0, "", "", "", "Excel中无有效数据行"));
            result.setSuccess(false);
            return result;
        }
        if (!errors.isEmpty()) {
            result.setSuccess(false);
            return result;
        }

        Map<String, Long> existingKeys = loadExistingExternalNos(groups.values());
        List<SaleOrder> created = new ArrayList<>();
        int importedRows = 0;
        for (ImportGroup group : groups.values()) {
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

    private boolean isBlankRow(Row row) {
        for (int i = 0; i <= 8; i++) {
            if (!cellText(row.getCell(i)).isEmpty()) {
                return false;
            }
        }
        return true;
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
        private String storeCode;
        private LocalDateTime saleTime;
        private BigDecimal docDiscount;
        private String remark;
        private final List<SaleOrderSaveVO.Item> items = new ArrayList<>();
    }
}
