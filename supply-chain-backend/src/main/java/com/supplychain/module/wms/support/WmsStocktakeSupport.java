package com.supplychain.module.wms.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.entity.WmsStocktakeItem;
import com.supplychain.module.wms.entity.WmsStocktakeOrder;
import com.supplychain.module.wms.mapper.WmsInventoryMapper;
import com.supplychain.module.wms.mapper.WmsStocktakeItemMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 盘点规则收口：差异重算、盘盈盘亏流水生成
 * 库存数量只能通过 InventoryMovementSupport 变更，本类负责把盘点差异翻译成变动指令
 *
 * @author supply-chain
 * @since 2026-11-21
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WmsStocktakeSupport {

    /** 流水来源：本模块盘点单，source_id/source_no 都指向盘点单 */
    private static final String LOG_SOURCE_TYPE_STOCKTAKE = "wms_stocktake_order";

    /**
     * 可发起的盘点类型：全盘按门店仓在库商品快照生成明细，漏盘按账面保留，不再按盘亏冲减
     */
    private static final Set<String> INITIABLE_TYPES = Set.of(
            StatusEnum.WmsStocktakeType.FULL.getValue(),
            StatusEnum.WmsStocktakeType.SAMPLE.getValue());

    private final WmsInventoryMapper inventoryMapper;
    private final WmsStocktakeItemMapper stocktakeItemMapper;
    private final InventoryMovementSupport inventoryMovementSupport;

    /**
     * 校验盘点类型在本期可发起
     */
    public void requireInitiable(String stocktakeType) {
        if (stocktakeType == null || !INITIABLE_TYPES.contains(stocktakeType)) {
            throw new BusinessException("STOCKTAKE_TYPE_INVALID", "该盘点类型暂不支持发起，请选择全盘或抽盘");
        }
    }

    /**
     * 全盘范围：门店仓当前有在库数量的库存行（含调拨在途占用的行，账面按可用量计）
     */
    public List<WmsInventory> listInStock(Long warehouseId) {
        return inventoryMapper.selectList(new LambdaQueryWrapper<WmsInventory>()
                .eq(WmsInventory::getWarehouseId, warehouseId)
                .gt(WmsInventory::getQuantity, BigDecimal.ZERO)
                .orderByAsc(WmsInventory::getProductCode)
                .orderByAsc(WmsInventory::getProductId));
    }

    /**
     * 在途占用数，按商品汇总全部批次后只返回占用不为 0 的商品
     */
    public Map<Long, BigDecimal> lockedQtyMap(Long warehouseId, Collection<Long> productIds) {
        if (warehouseId == null || productIds == null || productIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, BigDecimal> result = new HashMap<>();
        for (WmsInventory inventory : inventoryMapper.selectList(new LambdaQueryWrapper<WmsInventory>()
                .eq(WmsInventory::getWarehouseId, warehouseId)
                .in(WmsInventory::getProductId, productIds))) {
            result.merge(inventory.getProductId(), nvl(inventory.getLockedQty()), BigDecimal::add);
        }
        result.values().removeIf(value -> value.signum() == 0);
        return result;
    }

    /**
     * 账面数量：取库存行可用量（在库减去在途占用）按批次汇总，尚无库存行按 0 计（盘盈新品即属此类）。
     * 在途商品尚未到店，不计入盘点基准，否则收货后会再涨一次
     */
    public BigDecimal currentQuantity(Long warehouseId, Long productId) {
        List<WmsInventory> inventories = inventoryMapper.selectList(new LambdaQueryWrapper<WmsInventory>()
                .eq(WmsInventory::getWarehouseId, warehouseId)
                .eq(WmsInventory::getProductId, productId));
        return inventories.stream().map(this::availableQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * 审核生效时按实时库存重算差异，逐行生成盘盈入库或盘亏出库流水，并把结果回写到明细
     * 不信任登记时点的账面快照：提交到审核之间发生的出入库会让账面再次偏离实盘，
     * 只有以审核时的库存行为基准，改账后才会严格等于实盘数量
     * 全盘漏盘行（实盘为空）按账面保留：不改账，只把账面快照刷新为实时可用量、差异归零
     * 商品按 ID 升序逐行锁定，避免多明细单据交叉审核时互相等待形成死锁
     *
     * @param order        待审核盘点单，汇总字段在本方法内更新
     * @param items        盘点明细
     * @param operatorId   审核人ID
     * @param operatorName 审核人名称
     */
    public void applyDifference(WmsStocktakeOrder order, List<WmsStocktakeItem> items,
                                Long operatorId, String operatorName) {
        items.sort(Comparator.comparing(WmsStocktakeItem::getProductId));
        Map<Long, BigDecimal> missedBookQty = missedBookQtyMap(order.getWarehouseId(), items);

        int diffItems = 0;
        BigDecimal profitAmount = BigDecimal.ZERO;
        BigDecimal lossAmount = BigDecimal.ZERO;
        for (WmsStocktakeItem item : items) {
            if (item.getActualQty() == null) {
                WmsStocktakeItem patch = new WmsStocktakeItem();
                patch.setId(item.getId());
                patch.setBookQty(missedBookQty.getOrDefault(item.getProductId(), BigDecimal.ZERO));
                patch.setDiffQty(BigDecimal.ZERO);
                patch.setDiffAmount(BigDecimal.ZERO);
                stocktakeItemMapper.updateById(patch);
                continue;
            }
            BigDecimal bookQty = lockedBookQty(order.getWarehouseId(), item.getProductId());
            BigDecimal diffQty = item.getActualQty().subtract(bookQty);
            BigDecimal diffAmount = diffQty.multiply(nvl(item.getUnitPrice())).setScale(2, RoundingMode.HALF_UP);

            boolean profit = diffQty.signum() > 0;
            if (diffQty.signum() != 0) {
                diffItems++;
                if (profit) {
                    profitAmount = profitAmount.add(diffAmount);
                } else {
                    lossAmount = lossAmount.add(diffAmount.abs());
                }
                String changeType = profit
                        ? StatusEnum.WmsChangeType.STOCKTAKE_PROFIT_IN.getValue()
                        : StatusEnum.WmsChangeType.STOCKTAKE_LOSS_OUT.getValue();
                inventoryMovementSupport.move(WmsInventoryMoveDTO.builder()
                        .warehouseId(order.getWarehouseId())
                        .storeId(order.getStoreId())
                        .productId(item.getProductId())
                        .productCode(item.getProductCode())
                        .productName(item.getProductName())
                        .specification(item.getSpecification())
                        .unit(item.getUnit())
                        .batchNo(item.getBatchNo())
                        .forceBatch(item.getBatchNo() != null)
                        .changeType(changeType)
                        .changeQty(diffQty)
                        .unitCost(item.getUnitPrice())
                        .sourceType(LOG_SOURCE_TYPE_STOCKTAKE)
                        .sourceId(order.getId())
                        .sourceNo(order.getStocktakeNo())
                        .operatorId(operatorId)
                        .operatorName(operatorName)
                        .operateTime(order.getEffectiveTime())
                        .remark(StatusEnum.WmsChangeType.getLabel(changeType))
                        .build());
            }

            WmsStocktakeItem patch = new WmsStocktakeItem();
            patch.setId(item.getId());
            patch.setBookQty(bookQty);
            patch.setDiffQty(diffQty);
            patch.setDiffAmount(diffAmount);
            stocktakeItemMapper.updateById(patch);
        }

        order.setDiffItems(diffItems);
        order.setProfitAmount(profitAmount);
        order.setLossAmount(lossAmount);
        order.setDiffAmount(profitAmount.subtract(lossAmount));
    }

    /**
     * 漏盘行的实时可用量（按商品汇总全部批次），只读不加锁：漏盘不改账，不存在与并发出入库争用行锁的问题
     */
    private Map<Long, BigDecimal> missedBookQtyMap(Long warehouseId, List<WmsStocktakeItem> items) {
        List<Long> missedProductIds = items.stream()
                .filter(item -> item.getActualQty() == null)
                .map(WmsStocktakeItem::getProductId)
                .distinct()
                .collect(Collectors.toList());
        if (missedProductIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, BigDecimal> result = new HashMap<>();
        for (WmsInventory inventory : inventoryMapper.selectList(new LambdaQueryWrapper<WmsInventory>()
                .eq(WmsInventory::getWarehouseId, warehouseId)
                .in(WmsInventory::getProductId, missedProductIds))) {
            result.merge(inventory.getProductId(), availableQty(inventory), BigDecimal::add);
        }
        return result;
    }

    /**
     * 改账基准：库存行存在时按商品加锁读取可用量合计，使改账后的账面严格等于实盘；
     * 行不存在时按 0 计且不取锁，与 InventoryMovementSupport 的无锁探测同一考量——
     * 对不存在的行执行 FOR UPDATE 会锁住索引间隙，与并发的首笔入库相互卡死
     */
    private BigDecimal lockedBookQty(Long warehouseId, Long productId) {
        if (inventoryMapper.selectCount(new LambdaQueryWrapper<WmsInventory>()
                .eq(WmsInventory::getWarehouseId, warehouseId)
                .eq(WmsInventory::getProductId, productId)) == 0) {
            return BigDecimal.ZERO;
        }
        List<WmsInventory> inventories = inventoryMapper.selectAllForUpdate(warehouseId, productId);
        return inventories.stream().map(this::availableQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal availableQty(WmsInventory inventory) {
        if (inventory.getAvailableQty() != null) {
            return inventory.getAvailableQty();
        }
        return nvl(inventory.getQuantity()).subtract(nvl(inventory.getLockedQty()));
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
