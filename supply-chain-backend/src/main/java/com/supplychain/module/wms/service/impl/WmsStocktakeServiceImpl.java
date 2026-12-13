package com.supplychain.module.wms.service.impl;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.wms.dto.WmsProductLastOutboundDTO;
import com.supplychain.module.wms.dto.WmsStocktakeItemDTO;
import com.supplychain.module.wms.dto.WmsStocktakeOrderDTO;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.entity.WmsStocktakeItem;
import com.supplychain.module.wms.entity.WmsStocktakeOrder;
import com.supplychain.module.wms.entity.WmsWarehouse;
import com.supplychain.module.wms.mapper.WmsInventoryLogMapper;
import com.supplychain.module.wms.mapper.WmsStocktakeItemMapper;
import com.supplychain.module.wms.mapper.WmsStocktakeOrderMapper;
import com.supplychain.module.wms.service.WmsStocktakeService;
import com.supplychain.module.wms.support.StoreWarehouseSupport;
import com.supplychain.module.wms.support.WmsProductSupport;
import com.supplychain.module.wms.support.WmsSourceType;
import com.supplychain.module.wms.support.WmsStocktakeSupport;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import com.supplychain.module.wms.vo.WmsStocktakeAuditVO;
import com.supplychain.module.wms.vo.WmsStocktakeCountVO;
import com.supplychain.module.wms.vo.WmsStocktakeQueryVO;
import com.supplychain.module.wms.vo.WmsStocktakeSaveVO;
import com.supplychain.module.wms.vo.WmsStocktakeSubmitVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 盘点单 Service 实现
 * 盘点单只负责清点结果与审批，差异改账一律经 WmsStocktakeSupport 转成变动指令，保证流水与账存同源
 *
 * @author supply-chain
 * @since 2026-11-21
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WmsStocktakeServiceImpl implements WmsStocktakeService {

    /** 盘点单号前缀 */
    private static final String STOCKTAKE_NO_PREFIX = "PD";

    private final WmsStocktakeOrderMapper stocktakeOrderMapper;
    private final WmsStocktakeItemMapper stocktakeItemMapper;
    private final WmsInventoryLogMapper inventoryLogMapper;
    private final StoreMapper storeMapper;
    private final StoreWarehouseSupport storeWarehouseSupport;
    private final WmsStocktakeSupport stocktakeSupport;
    private final WmsStoreNameSupport storeNameSupport;
    private final WmsProductSupport productSupport;
    private final SysNotificationService notificationService;

    @Override
    public PageResult<WmsStocktakeOrderDTO> pageStocktake(PageParam param, WmsStocktakeQueryVO query) {
        Page<WmsStocktakeOrder> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<WmsStocktakeOrder> wrapper = new LambdaQueryWrapper<WmsStocktakeOrder>()
                .eq(query.getStoreId() != null, WmsStocktakeOrder::getStoreId, query.getStoreId())
                .eq(hasText(query.getStocktakeType()), WmsStocktakeOrder::getStocktakeType, query.getStocktakeType())
                .eq(hasText(query.getStatus()), WmsStocktakeOrder::getStatus, query.getStatus())
                // 与列表展示的「清点日期」同源；未生效的单子也有清点日期，不会漏在时间区间外
                .ge(query.getStartTime() != null, WmsStocktakeOrder::getCheckDate, query.getStartTime())
                .le(query.getEndTime() != null, WmsStocktakeOrder::getCheckDate, query.getEndTime())
                .orderByDesc(WmsStocktakeOrder::getCreateTime)
                .orderByDesc(WmsStocktakeOrder::getId);
        if (hasText(query.getKeyword())) {
            wrapper.like(WmsStocktakeOrder::getStocktakeNo, query.getKeyword().trim());
        }

        Page<WmsStocktakeOrder> result = stocktakeOrderMapper.selectPage(page, wrapper);
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(result.getRecords().stream()
                .map(WmsStocktakeOrder::getStoreId).distinct().collect(Collectors.toList()));
        List<WmsStocktakeOrderDTO> records = result.getRecords().stream()
                .map(order -> toDTO(order, storeNames, Collections.emptyList(), Collections.emptyMap(),
                        Collections.emptyMap()))
                .collect(Collectors.toList());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public WmsStocktakeOrderDTO detail(Long id, Long storeId) {
        WmsStocktakeOrder order = stocktakeOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("STOCKTAKE_NOT_FOUND", "盘点单不存在");
        }
        if (storeId != null && !storeId.equals(order.getStoreId())) {
            throw new BusinessException("FORBIDDEN", "无权查看该盘点单");
        }
        List<WmsStocktakeItem> items = stocktakeItemMapper.selectList(new LambdaQueryWrapper<WmsStocktakeItem>()
                .eq(WmsStocktakeItem::getStocktakeId, id)
                .orderByAsc(WmsStocktakeItem::getProductCode)
                .orderByAsc(WmsStocktakeItem::getId));
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(Collections.singletonList(order.getStoreId()));
        Map<Long, BigDecimal> lockedQtyMap = stocktakeSupport.lockedQtyMap(order.getWarehouseId(), items);
        Map<Long, LocalDateTime> lastOutboundMap = lastOutboundMap(order.getWarehouseId(), items);
        return toDTO(order, storeNames, items, lockedQtyMap, lastOutboundMap);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(WmsStocktakeSaveVO saveVO, Long storeId) {
        if (saveVO == null) {
            throw new BusinessException("PARAM_INVALID", "盘点单入参不能为空");
        }
        String stocktakeType = saveVO.getStocktakeType();
        stocktakeSupport.requireInitiable(stocktakeType);

        Long targetStoreId = storeId != null ? storeId : saveVO.getStoreId();
        if (targetStoreId == null) {
            throw new BusinessException("PARAM_INVALID", "请选择盘点门店");
        }
        // 锁住门店行，串行化同一门店的盘点发起，避免并发请求同时通过“单一全盘”校验
        Store store = storeMapper.selectOne(new LambdaQueryWrapper<Store>()
                .eq(Store::getId, targetStoreId)
                .last("FOR UPDATE"));
        if (store == null) {
            throw new BusinessException("STORE_NOT_FOUND", "门店不存在");
        }

        WmsWarehouse warehouse = storeWarehouseSupport.ensureWarehouse(targetStoreId);
        boolean full = StatusEnum.WmsStocktakeType.FULL.getValue().equals(stocktakeType);
        List<WmsStocktakeItem> items;
        String status;
        if (full) {
            ensureNoActiveFullStocktake(targetStoreId);
            items = buildFullItems(warehouse);
            status = StatusEnum.WmsStocktakeStatus.COUNTING.getValue();
        } else {
            if (saveVO.getItems() == null || saveVO.getItems().isEmpty()) {
                throw new BusinessException("PARAM_INVALID", "盘点明细不能为空");
            }
            items = buildItems(saveVO.getItems(), warehouse);
            status = StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue();
        }

        WmsStocktakeOrder order = new WmsStocktakeOrder();
        order.setStocktakeNo(STOCKTAKE_NO_PREFIX + IdUtil.getSnowflakeNextIdStr());
        order.setWarehouseId(warehouse.getId());
        order.setStoreId(targetStoreId);
        order.setStocktakeType(stocktakeType);
        order.setSourceType(storeId != null ? WmsSourceType.STORE_SUBMIT : WmsSourceType.MANUAL);
        order.setCheckDate(saveVO.getCheckDate() != null ? saveVO.getCheckDate() : LocalDate.now());
        order.setStatus(status);
        order.setOperatorId(LoginUserUtil.getOperatorId());
        order.setOperatorName(LoginUserUtil.getOperatorName());
        order.setRemark(nullToEmpty(saveVO.getRemark()));
        fillSummary(order, items);
        stocktakeOrderMapper.insert(order);

        for (WmsStocktakeItem item : items) {
            item.setStocktakeId(order.getId());
            stocktakeItemMapper.insert(item);
        }

        // 抽盘一次登记即待审核，当场通知总部；全盘要等门店提交后再通知
        if (!full && storeId != null) {
            notificationService.notifyStocktakeSubmitted(targetStoreId, store.getStoreName(),
                    order.getStocktakeNo(), items.size());
        }
        log.info("[盘点登记] stocktakeNo: {}, storeId: {}, type: {}, itemCount: {}, diffItems: {}",
                order.getStocktakeNo(), targetStoreId, stocktakeType, items.size(), order.getDiffItems());
        return order.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveCount(Long id, WmsStocktakeCountVO countVO, Long storeId) {
        if (countVO == null || countVO.getItems() == null || countVO.getItems().isEmpty()) {
            throw new BusinessException("PARAM_INVALID", "没有要保存的实盘数据");
        }
        WmsStocktakeOrder order = lockCountingOrder(id, storeId);

        List<WmsStocktakeItem> items = new ArrayList<>(stocktakeItemMapper.selectList(
                new LambdaQueryWrapper<WmsStocktakeItem>()
                        .eq(WmsStocktakeItem::getStocktakeId, id)
                        .orderByAsc(WmsStocktakeItem::getProductCode)
                        .orderByAsc(WmsStocktakeItem::getId)));
        Map<Long, WmsStocktakeItem> itemMap = items.stream()
                .collect(Collectors.toMap(WmsStocktakeItem::getId, item -> item));
        Map<Long, WmsStocktakeItem> productItemMap = items.stream()
                .collect(Collectors.toMap(WmsStocktakeItem::getProductId, item -> item, (first, second) -> first));

        List<Long> appendProductIds = countVO.getItems().stream()
                .filter(line -> line != null && line.getItemId() == null && line.getProductId() != null)
                .map(WmsStocktakeCountVO.Line::getProductId)
                .collect(Collectors.toList());
        Map<Long, Product> appendProducts = appendProductIds.isEmpty()
                ? Collections.emptyMap()
                : productSupport.requireProducts(appendProductIds, "同一商品不能重复追加，请合并实盘数量");

        LocalDateTime now = LocalDateTime.now();
        for (WmsStocktakeCountVO.Line line : countVO.getItems()) {
            if (line == null) {
                continue;
            }
            if (line.getItemId() != null) {
                validateActualQty(line.getActualQty(), false);
                WmsStocktakeItem item = itemMap.get(line.getItemId());
                if (item == null) {
                    throw new BusinessException("STOCKTAKE_ITEM_NOT_FOUND", "盘点明细不存在，请刷新后重试");
                }
                updateItemCount(item, line, now);
            } else {
                if (line.getProductId() == null) {
                    throw new BusinessException("PARAM_INVALID", "盘点明细缺少商品");
                }
                validateActualQty(line.getActualQty(), true);
                if (productItemMap.containsKey(line.getProductId())) {
                    throw new BusinessException("PARAM_INVALID", "该商品已在盘点明细中，请直接更新实盘数量");
                }
                WmsStocktakeItem item = buildAppendItem(order, appendProducts.get(line.getProductId()), line);
                stocktakeItemMapper.insert(item);
                productItemMap.put(item.getProductId(), item);
                items.add(item);
            }
        }

        fillSummary(order, items);
        int rows = stocktakeOrderMapper.update(null, new LambdaUpdateWrapper<WmsStocktakeOrder>()
                .eq(WmsStocktakeOrder::getId, id)
                .eq(WmsStocktakeOrder::getStatus, StatusEnum.WmsStocktakeStatus.COUNTING.getValue())
                .set(WmsStocktakeOrder::getTotalItems, order.getTotalItems())
                .set(WmsStocktakeOrder::getMissedItems, order.getMissedItems())
                .set(WmsStocktakeOrder::getDiffItems, order.getDiffItems())
                .set(WmsStocktakeOrder::getProfitAmount, order.getProfitAmount())
                .set(WmsStocktakeOrder::getLossAmount, order.getLossAmount())
                .set(WmsStocktakeOrder::getDiffAmount, order.getDiffAmount())
                .set(WmsStocktakeOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "盘点单状态已变更，请刷新后重试");
        }
        log.info("[盘点补录] stocktakeNo: {}, savedLines: {}, counted: {}, missed: {}",
                order.getStocktakeNo(), countVO.getItems().size(), order.getTotalItems() - order.getMissedItems(),
                order.getMissedItems());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void submit(Long id, WmsStocktakeSubmitVO submitVO, Long storeId) {
        WmsStocktakeOrder order = lockCountingOrder(id, storeId);
        List<WmsStocktakeItem> items = stocktakeItemMapper.selectList(new LambdaQueryWrapper<WmsStocktakeItem>()
                .eq(WmsStocktakeItem::getStocktakeId, id));
        long counted = items.stream().filter(item -> item.getActualQty() != null).count();
        if (counted == 0) {
            throw new BusinessException("PARAM_INVALID", "请至少录入一项实盘数量后再提交");
        }
        int missed = items.size() - (int) counted;
        if (missed > 0 && (submitVO == null || !Boolean.TRUE.equals(submitVO.getConfirmMissed()))) {
            throw new BusinessException("STOCKTAKE_MISSED", "还有 " + missed + " 项未盘，确认按账面保留后提交");
        }

        fillSummary(order, items);
        LocalDateTime now = LocalDateTime.now();
        // 建单时门店选的清点日期就是这笔账的归属日，提交只能补缺，不能把已填的改成提交当天
        LocalDate checkDate = order.getCheckDate() != null ? order.getCheckDate() : now.toLocalDate();
        int rows = stocktakeOrderMapper.update(null, new LambdaUpdateWrapper<WmsStocktakeOrder>()
                .eq(WmsStocktakeOrder::getId, id)
                .eq(WmsStocktakeOrder::getStatus, StatusEnum.WmsStocktakeStatus.COUNTING.getValue())
                .set(WmsStocktakeOrder::getStatus, StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue())
                .set(WmsStocktakeOrder::getTotalItems, order.getTotalItems())
                .set(WmsStocktakeOrder::getMissedItems, order.getMissedItems())
                .set(WmsStocktakeOrder::getDiffItems, order.getDiffItems())
                .set(WmsStocktakeOrder::getProfitAmount, order.getProfitAmount())
                .set(WmsStocktakeOrder::getLossAmount, order.getLossAmount())
                .set(WmsStocktakeOrder::getDiffAmount, order.getDiffAmount())
                .set(WmsStocktakeOrder::getCheckDate, checkDate)
                .set(WmsStocktakeOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "盘点单状态已变更，请刷新后重试");
        }

        Store store = storeMapper.selectById(order.getStoreId());
        notificationService.notifyStocktakeSubmitted(order.getStoreId(),
                store == null ? "" : store.getStoreName(), order.getStocktakeNo(), order.getTotalItems());
        log.info("[盘点提交] stocktakeNo: {}, storeId: {}, counted: {}, missed: {}",
                order.getStocktakeNo(), order.getStoreId(), counted, missed);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void audit(Long id, WmsStocktakeAuditVO auditVO) {
        if (auditVO == null || auditVO.getPass() == null) {
            throw new BusinessException("PARAM_INVALID", "请选择审核结果");
        }
        boolean pass = Boolean.TRUE.equals(auditVO.getPass());
        String auditRemark = nullToEmpty(auditVO.getAuditRemark());
        if (!pass && auditRemark.isBlank()) {
            throw new BusinessException("PARAM_INVALID", "驳回时必须填写审核意见");
        }

        WmsStocktakeOrder order = stocktakeOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("STOCKTAKE_NOT_FOUND", "盘点单不存在");
        }
        if (!StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "该盘点单已不在待审核状态，请刷新后查看");
        }

        LocalDateTime now = LocalDateTime.now();
        Long auditorId = LoginUserUtil.getOperatorId();
        String auditorName = LoginUserUtil.getOperatorName();
        if (pass) {
            List<WmsStocktakeItem> items = stocktakeItemMapper.selectList(new LambdaQueryWrapper<WmsStocktakeItem>()
                    .eq(WmsStocktakeItem::getStocktakeId, id));
            // 调账与状态推进同事务，任一行改账失败整笔回滚，单据留在待审核
            order.setEffectiveTime(now);
            stocktakeSupport.applyDifference(order, items, auditorId, auditorName);
        }

        int rows = stocktakeOrderMapper.update(null, new LambdaUpdateWrapper<WmsStocktakeOrder>()
                .eq(WmsStocktakeOrder::getId, id)
                .eq(WmsStocktakeOrder::getStatus, StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue())
                .set(WmsStocktakeOrder::getStatus, pass
                        ? StatusEnum.WmsStocktakeStatus.EFFECTIVE.getValue()
                        : StatusEnum.WmsStocktakeStatus.REJECTED.getValue())
                .set(pass, WmsStocktakeOrder::getEffectiveTime, now)
                .set(pass, WmsStocktakeOrder::getDiffItems, order.getDiffItems())
                .set(pass, WmsStocktakeOrder::getProfitAmount, order.getProfitAmount())
                .set(pass, WmsStocktakeOrder::getLossAmount, order.getLossAmount())
                .set(pass, WmsStocktakeOrder::getDiffAmount, order.getDiffAmount())
                .set(WmsStocktakeOrder::getAuditId, auditorId)
                .set(WmsStocktakeOrder::getAuditName, auditorName)
                .set(WmsStocktakeOrder::getAuditTime, now)
                .set(WmsStocktakeOrder::getAuditRemark, auditRemark)
                .set(WmsStocktakeOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "盘点单状态已变更，本次审核未生效");
        }

        if (order.getStoreId() != null && WmsSourceType.STORE_SUBMIT.equals(order.getSourceType())) {
            if (pass) {
                notificationService.notifyStocktakeApproved(order.getStoreId(), order.getStocktakeNo());
            } else {
                notificationService.notifyStocktakeRejected(order.getStoreId(), order.getStocktakeNo(), auditRemark);
            }
        }
        log.info("[盘点审核] stocktakeNo: {}, pass: {}, diffItems: {}, auditor: {}",
                order.getStocktakeNo(), pass, order.getDiffItems(), auditorName);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id, Long storeId) {
        WmsStocktakeOrder order = stocktakeOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("STOCKTAKE_NOT_FOUND", "盘点单不存在");
        }
        if (storeId != null && !storeId.equals(order.getStoreId())) {
            throw new BusinessException("FORBIDDEN", "无权操作该盘点单");
        }
        boolean cancellable = StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue().equals(order.getStatus())
                || StatusEnum.WmsStocktakeStatus.COUNTING.getValue().equals(order.getStatus());
        if (!cancellable) {
            throw new BusinessException("INVALID_STATUS", "只有盘点中或待审核的盘点单可以作废，已生效请重新盘点冲回");
        }

        LocalDateTime now = LocalDateTime.now();
        int rows = stocktakeOrderMapper.update(null, new LambdaUpdateWrapper<WmsStocktakeOrder>()
                .eq(WmsStocktakeOrder::getId, id)
                .in(WmsStocktakeOrder::getStatus,
                        StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue(),
                        StatusEnum.WmsStocktakeStatus.COUNTING.getValue())
                .set(WmsStocktakeOrder::getStatus, StatusEnum.WmsStocktakeStatus.CANCELLED.getValue())
                .set(WmsStocktakeOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "盘点单状态已变更，请刷新后重试");
        }

        // 门店自己撤回无需通知，总部代作废才告知门店结果
        if (storeId == null && WmsSourceType.STORE_SUBMIT.equals(order.getSourceType())) {
            notificationService.notifyStocktakeCancelled(order.getStoreId(), order.getStocktakeNo());
        }
        log.info("[盘点作废] stocktakeNo: {}, storeId: {}", order.getStocktakeNo(), order.getStoreId());
    }

    /**
     * 加锁读单并确认仍在盘点中，避免保存与提交交叉执行
     */
    private WmsStocktakeOrder lockCountingOrder(Long id, Long storeId) {
        WmsStocktakeOrder order = stocktakeOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("STOCKTAKE_NOT_FOUND", "盘点单不存在");
        }
        if (storeId != null && !storeId.equals(order.getStoreId())) {
            throw new BusinessException("FORBIDDEN", "无权操作该盘点单");
        }
        if (!StatusEnum.WmsStocktakeStatus.COUNTING.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "该盘点单不在盘点中，不能继续录入");
        }
        return order;
    }

    /**
     * 同一门店同时只允许一张进行中的全盘，避免两单交错审核互相覆盖账面
     */
    private void ensureNoActiveFullStocktake(Long storeId) {
        Long active = stocktakeOrderMapper.selectCount(new LambdaQueryWrapper<WmsStocktakeOrder>()
                .eq(WmsStocktakeOrder::getStoreId, storeId)
                .eq(WmsStocktakeOrder::getStocktakeType, StatusEnum.WmsStocktakeType.FULL.getValue())
                .in(WmsStocktakeOrder::getStatus,
                        StatusEnum.WmsStocktakeStatus.COUNTING.getValue(),
                        StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue()));
        if (active != null && active > 0) {
            throw new BusinessException("STOCKTAKE_DUPLICATE", "该门店已有盘点中或待审核的全盘单，请先完成后再发起");
        }
    }

    /**
     * 全盘明细：逐个库存批次生成一行，账面快照取该批次可用量，实盘留空等门店清点。
     * 未分批库存行用空串标记，审核时按「未分批」这一桶精确改账，不会被先到期先出挪到别的批次
     */
    private List<WmsStocktakeItem> buildFullItems(WmsWarehouse warehouse) {
        List<WmsInventory> inventories = stocktakeSupport.listInStock(warehouse.getId());
        if (inventories.isEmpty()) {
            throw new BusinessException("STOCKTAKE_EMPTY", "该门店当前没有在库商品，无需全盘");
        }
        Map<Long, Product> productMap = productSupport.loadProducts(inventories.stream()
                .map(WmsInventory::getProductId).distinct().collect(Collectors.toList()));

        List<WmsStocktakeItem> items = new ArrayList<>(inventories.size());
        for (WmsInventory inventory : inventories) {
            WmsStocktakeItem item = new WmsStocktakeItem();
            item.setProductId(inventory.getProductId());
            item.setProductCode(nullToEmpty(inventory.getProductCode()));
            item.setProductName(nullToEmpty(inventory.getProductName()));
            item.setSpecification(nullToEmpty(inventory.getSpecification()));
            item.setUnit(nullToEmpty(inventory.getUnit()));
            item.setBatchNo(batchKey(inventory.getBatchNo()));
            item.setExpiryDate(inventory.getExpiryDate());
            // 盘点基准取可用量，调拨在途占用不算门店货架上的实物
            item.setBookQty(availableQty(inventory));
            item.setUnitPrice(fullItemUnitPrice(warehouse.getId(), inventory, productMap));
            item.setRemark("");
            items.add(item);
        }
        return items;
    }

    /**
     * 批次行估价优先用该批次的在库成本，未分批的历史行没有成本时再退回商品最近价与参考成本
     */
    private BigDecimal fullItemUnitPrice(Long warehouseId, WmsInventory inventory, Map<Long, Product> productMap) {
        BigDecimal unitCost = inventory.getUnitCost();
        if (unitCost != null && unitCost.signum() > 0) {
            return unitCost;
        }
        BigDecimal unitPrice = productSupport.latestUnitPrice(warehouseId, inventory.getProductId());
        if (unitPrice != null) {
            return unitPrice;
        }
        Product product = productMap.get(inventory.getProductId());
        return product == null ? null : product.getReferencePrice();
    }

    private String batchKey(String batchNo) {
        return batchNo == null || batchNo.isBlank() ? "" : batchNo.trim();
    }

    private BigDecimal availableQty(WmsInventory inventory) {
        return inventory.getAvailableQty() != null ? inventory.getAvailableQty()
                : nvl(inventory.getQuantity()).subtract(nvl(inventory.getLockedQty()));
    }

    private void validateActualQty(BigDecimal actualQty, boolean required) {
        if (actualQty == null) {
            if (required) {
                throw new BusinessException("PARAM_INVALID", "追加商品的实盘数量不能为空");
            }
            return;
        }
        if (actualQty.signum() < 0) {
            throw new BusinessException("PARAM_INVALID", "实盘数量不能为负数");
        }
    }

    /**
     * 更新已有明细的实盘数量；实盘置空表示回到未盘，差异列按 0 写回（库表差异列非空）
     */
    private void updateItemCount(WmsStocktakeItem item, WmsStocktakeCountVO.Line line, LocalDateTime now) {
        BigDecimal actualQty = line.getActualQty();
        BigDecimal diffQty = actualQty == null ? BigDecimal.ZERO
                : actualQty.subtract(nvl(item.getBookQty()));
        BigDecimal diffAmount = diffQty.multiply(nvl(item.getUnitPrice())).setScale(2, RoundingMode.HALF_UP);
        item.setActualQty(actualQty);
        item.setDiffQty(diffQty);
        item.setDiffAmount(diffAmount);
        if (line.getRemark() != null) {
            item.setRemark(line.getRemark());
        }
        // 实盘置空时 updateById 会忽略 null 字段，用 wrapper 显式写回 NULL
        stocktakeItemMapper.update(null, new LambdaUpdateWrapper<WmsStocktakeItem>()
                .eq(WmsStocktakeItem::getId, item.getId())
                .set(WmsStocktakeItem::getActualQty, actualQty)
                .set(WmsStocktakeItem::getDiffQty, diffQty)
                .set(WmsStocktakeItem::getDiffAmount, diffAmount)
                .set(line.getRemark() != null, WmsStocktakeItem::getRemark, line.getRemark())
                .set(WmsStocktakeItem::getUpdateTime, now));
    }

    /**
     * 追加商品：账面取当前可用量，用于把货架上存在但未纳入范围的商品盘进来（盘盈）
     */
    private WmsStocktakeItem buildAppendItem(WmsStocktakeOrder order, Product product,
                                             WmsStocktakeCountVO.Line line) {
        WmsStocktakeItem item = new WmsStocktakeItem();
        item.setStocktakeId(order.getId());
        item.setProductId(product.getId());
        item.setProductCode(nullToEmpty(product.getProductCode()));
        item.setProductName(nullToEmpty(product.getProductName()));
        item.setSpecification(nullToEmpty(product.getSpecification()));
        item.setUnit(nullToEmpty(product.getUnit()));
        item.setBookQty(stocktakeSupport.currentQuantity(order.getWarehouseId(), product.getId()));
        item.setActualQty(line.getActualQty());
        item.setDiffQty(line.getActualQty().subtract(item.getBookQty()));
        BigDecimal unitPrice = productSupport.latestUnitPrice(order.getWarehouseId(), product.getId());
        if (unitPrice == null) {
            unitPrice = product.getReferencePrice();
        }
        item.setUnitPrice(unitPrice);
        item.setDiffAmount(unitPrice == null ? BigDecimal.ZERO
                : item.getDiffQty().multiply(unitPrice).setScale(2, RoundingMode.HALF_UP));
        item.setRemark(nullToEmpty(line.getRemark()));
        return item;
    }

    /**
     * 按商品资料与库存行生成盘点明细，账面数量与单价由后端取值，不接受前端传入
     */
    private List<WmsStocktakeItem> buildItems(List<WmsStocktakeSaveVO.Item> sourceItems, WmsWarehouse warehouse) {
        List<Long> productIds = new ArrayList<>(sourceItems.size());
        for (WmsStocktakeSaveVO.Item source : sourceItems) {
            if (source.getProductId() == null) {
                throw new BusinessException("STOCKTAKE_ITEM_MISSING", "盘点明细缺少商品");
            }
            if (source.getActualQty() == null) {
                throw new BusinessException("PARAM_INVALID", "实盘数量不能为空，清点为无货请填 0");
            }
            if (source.getActualQty().signum() < 0) {
                throw new BusinessException("PARAM_INVALID", "实盘数量不能为负数");
            }
            productIds.add(source.getProductId());
        }
        // 差异按行改账，同商品重复登记会各自与账面比对，合计就能把差异算歪
        Map<Long, Product> productMap = productSupport.requireProducts(productIds, "同一商品不能重复盘点，请合并实盘数量");

        List<WmsStocktakeItem> items = new ArrayList<>(sourceItems.size());
        for (WmsStocktakeSaveVO.Item source : sourceItems) {
            Product product = productMap.get(source.getProductId());
            WmsStocktakeItem item = new WmsStocktakeItem();
            item.setProductId(product.getId());
            item.setProductCode(nullToEmpty(product.getProductCode()));
            item.setProductName(nullToEmpty(product.getProductName()));
            item.setSpecification(nullToEmpty(product.getSpecification()));
            item.setUnit(nullToEmpty(product.getUnit()));
            item.setActualQty(source.getActualQty());
            item.setRemark(nullToEmpty(source.getRemark()));

            item.setBookQty(stocktakeSupport.currentQuantity(warehouse.getId(), product.getId()));
            item.setDiffQty(item.getActualQty().subtract(item.getBookQty()));
            BigDecimal unitPrice = productSupport.latestUnitPrice(warehouse.getId(), product.getId());
            if (unitPrice == null) {
                unitPrice = product.getReferencePrice();
            }
            item.setUnitPrice(unitPrice);
            item.setDiffAmount(unitPrice == null ? BigDecimal.ZERO
                    : item.getDiffQty().multiply(unitPrice).setScale(2, RoundingMode.HALF_UP));
            items.add(item);
        }
        return items;
    }

    /**
     * 按当前明细汇总项数与差异，审核生效时会以实时库存重算并覆盖；
     * 实盘为空的漏盘行只计数，不计入差异金额
     */
    private void fillSummary(WmsStocktakeOrder order, List<WmsStocktakeItem> items) {
        int diffItems = 0;
        int missedItems = 0;
        BigDecimal profitAmount = BigDecimal.ZERO;
        BigDecimal lossAmount = BigDecimal.ZERO;
        for (WmsStocktakeItem item : items) {
            if (item.getActualQty() == null) {
                missedItems++;
                continue;
            }
            BigDecimal diffQty = nvl(item.getDiffQty());
            if (diffQty.signum() > 0) {
                diffItems++;
                profitAmount = profitAmount.add(nvl(item.getDiffAmount()));
            } else if (diffQty.signum() < 0) {
                diffItems++;
                lossAmount = lossAmount.add(nvl(item.getDiffAmount()).abs());
            }
        }
        order.setTotalItems(items.size());
        order.setMissedItems(missedItems);
        order.setDiffItems(diffItems);
        order.setProfitAmount(profitAmount);
        order.setLossAmount(lossAmount);
        order.setDiffAmount(profitAmount.subtract(lossAmount));
    }

    private WmsStocktakeOrderDTO toDTO(WmsStocktakeOrder order, Map<Long, String> storeNames,
                                       List<WmsStocktakeItem> items, Map<Long, BigDecimal> lockedQtyMap,
                                       Map<Long, LocalDateTime> lastOutboundMap) {
        WmsStocktakeOrderDTO dto = new WmsStocktakeOrderDTO();
        dto.setId(order.getId());
        dto.setStocktakeNo(order.getStocktakeNo());
        dto.setWarehouseId(order.getWarehouseId());
        dto.setStoreId(order.getStoreId());
        dto.setStoreName(storeNames.get(order.getStoreId()));
        dto.setStocktakeType(order.getStocktakeType());
        dto.setSourceType(order.getSourceType());
        dto.setTotalItems(order.getTotalItems());
        dto.setMissedItems(order.getMissedItems());
        dto.setDiffItems(order.getDiffItems());
        dto.setProfitAmount(order.getProfitAmount());
        dto.setLossAmount(order.getLossAmount());
        dto.setDiffAmount(order.getDiffAmount());
        dto.setCheckDate(order.getCheckDate());
        dto.setEffectiveTime(order.getEffectiveTime());
        dto.setStatus(order.getStatus());
        dto.setCreateTime(order.getCreateTime());
        dto.setOperatorName(order.getOperatorName());
        dto.setAuditName(order.getAuditName());
        dto.setAuditTime(order.getAuditTime());
        dto.setAuditRemark(order.getAuditRemark());
        dto.setRemark(order.getRemark());
        dto.setItems(items.stream().map(item -> toItemDTO(item, lockedQtyMap, lastOutboundMap))
                .collect(Collectors.toList()));
        return dto;
    }

    private WmsStocktakeItemDTO toItemDTO(WmsStocktakeItem source, Map<Long, BigDecimal> lockedQtyMap,
                                          Map<Long, LocalDateTime> lastOutboundMap) {
        WmsStocktakeItemDTO dto = new WmsStocktakeItemDTO();
        dto.setId(source.getId());
        dto.setProductId(source.getProductId());
        dto.setProductCode(source.getProductCode());
        dto.setProductName(source.getProductName());
        dto.setSpecification(source.getSpecification());
        dto.setUnit(source.getUnit());
        dto.setBatchNo(source.getBatchNo());
        dto.setExpiryDate(source.getExpiryDate());
        dto.setBookQty(source.getBookQty());
        dto.setActualQty(source.getActualQty());
        dto.setLockedQty(lockedQtyMap.get(source.getId()));
        dto.setLastOutboundTime(lastOutboundMap.get(source.getProductId()));
        dto.setDiffQty(source.getDiffQty());
        dto.setUnitPrice(source.getUnitPrice());
        dto.setDiffAmount(source.getDiffAmount());
        dto.setRemark(source.getRemark());
        return dto;
    }

    /** 一次分组查询取回各商品最近出库时间，详情页据此提示长期无出库的滞销行 */
    private Map<Long, LocalDateTime> lastOutboundMap(Long warehouseId, List<WmsStocktakeItem> items) {
        if (warehouseId == null || items == null || items.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> productIds = items.stream()
                .map(WmsStocktakeItem::getProductId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (productIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, LocalDateTime> result = new HashMap<>();
        for (WmsProductLastOutboundDTO row : inventoryLogMapper.selectLastOutboundByProducts(warehouseId, productIds)) {
            result.put(row.getProductId(), row.getLastOutboundTime());
        }
        return result;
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
}
