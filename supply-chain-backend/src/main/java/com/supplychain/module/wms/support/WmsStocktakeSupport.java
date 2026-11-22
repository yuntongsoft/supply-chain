package com.supplychain.module.wms.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.wms.dto.WmsInventoryMoveDTO;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.entity.WmsStocktakeItem;
import com.supplychain.module.wms.entity.WmsStocktakeOrder;
import com.supplychain.module.wms.mapper.WmsInboundItemMapper;
import com.supplychain.module.wms.mapper.WmsInventoryMapper;
import com.supplychain.module.wms.mapper.WmsStocktakeItemMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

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

    /** 盘点单来源：总部代登记 */
    public static final String SOURCE_TYPE_MANUAL = "manual";

    /** 盘点单来源：门店发起 */
    public static final String SOURCE_TYPE_STORE_SUBMIT = "store_submit";

    /** 流水来源：本模块盘点单，source_id/source_no 都指向盘点单 */
    private static final String LOG_SOURCE_TYPE_STOCKTAKE = "wms_stocktake_order";

    /**
     * 本期可发起的盘点类型；0-全盘不开放，漏盘的商品会被当成盘亏直接冲减库存
     */
    private static final Set<String> INITIABLE_TYPES = Set.of(StatusEnum.WmsStocktakeType.SAMPLE.getValue());

    private final WmsInventoryMapper inventoryMapper;
    private final WmsStocktakeItemMapper stocktakeItemMapper;
    private final WmsInboundItemMapper inboundItemMapper;
    private final InventoryMovementSupport inventoryMovementSupport;

    /**
     * 校验盘点类型在本期可发起
     */
    public void requireInitiable(String stocktakeType) {
        if (stocktakeType == null || !INITIABLE_TYPES.contains(stocktakeType)) {
            throw new BusinessException("STOCKTAKE_TYPE_INVALID", "该盘点类型暂不支持发起，请选择抽盘");
        }
    }

    /**
     * 账面数量：取库存行数量，尚无库存行按 0 计（盘盈新品即属此类）
     */
    public BigDecimal currentQuantity(Long warehouseId, Long productId) {
        WmsInventory inventory = inventoryMapper.selectOne(new LambdaQueryWrapper<WmsInventory>()
                .eq(WmsInventory::getWarehouseId, warehouseId)
                .eq(WmsInventory::getProductId, productId));
        return inventory == null ? BigDecimal.ZERO : nvl(inventory.getQuantity());
    }
    /**
     * 差异估值单价：优先取该仓库该商品最近一次合格入库单价
     *
     * @return 单价，无入库记录时返回 null，由调用方决定是否兜底
     */
    public BigDecimal latestUnitPrice(Long warehouseId, Long productId) {
        if (warehouseId == null || productId == null) {
            return null;
        }
        return inboundItemMapper.selectLatestUnitPrice(warehouseId, productId);
    }

    /**
     * 审核生效时按实时库存重算差异，逐行生成盘盈入库或盘亏出库流水，并把结果回写到明细
     * 不信任登记时点的账面快照：提交到审核之间发生的出入库会让账面再次偏离实盘，
     * 只有以审核时的库存行为基准，改账后才会严格等于实盘数量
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

        int diffItems = 0;
        BigDecimal profitAmount = BigDecimal.ZERO;
        BigDecimal lossAmount = BigDecimal.ZERO;
        for (WmsStocktakeItem item : items) {
            BigDecimal bookQty = lockedBookQty(order.getWarehouseId(), item.getProductId());
            BigDecimal diffQty = nvl(item.getActualQty()).subtract(bookQty);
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
                        .changeType(changeType)
                        .changeQty(diffQty)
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
     * 改账基准：库存行存在时加锁读取，使改账后的账面严格等于实盘；
     * 行不存在时按 0 计且不取锁，与 InventoryMovementSupport 的无锁探测同一考量——
     * 对不存在的行执行 FOR UPDATE 会锁住索引间隙，与并发的首笔入库相互卡死
     */
    private BigDecimal lockedBookQty(Long warehouseId, Long productId) {
        if (inventoryMapper.selectCount(new LambdaQueryWrapper<WmsInventory>()
                .eq(WmsInventory::getWarehouseId, warehouseId)
                .eq(WmsInventory::getProductId, productId)) == 0) {
            return BigDecimal.ZERO;
        }
        WmsInventory inventory = inventoryMapper.selectForUpdate(warehouseId, productId);
        return inventory == null ? BigDecimal.ZERO : nvl(inventory.getQuantity());
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
