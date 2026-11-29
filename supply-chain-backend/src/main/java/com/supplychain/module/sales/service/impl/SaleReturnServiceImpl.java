package com.supplychain.module.sales.service.impl;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.LoginUserUtil;
import com.supplychain.module.sales.dto.SaleItemReturnedDTO;
import com.supplychain.module.sales.dto.SaleReturnDTO;
import com.supplychain.module.sales.dto.SaleReturnItemDTO;
import com.supplychain.module.sales.entity.SaleOrder;
import com.supplychain.module.sales.entity.SaleOrderItem;
import com.supplychain.module.sales.entity.SaleReturnItem;
import com.supplychain.module.sales.entity.SaleReturnOrder;
import com.supplychain.module.sales.mapper.SaleOrderItemMapper;
import com.supplychain.module.sales.mapper.SaleOrderMapper;
import com.supplychain.module.sales.mapper.SaleReturnItemMapper;
import com.supplychain.module.sales.mapper.SaleReturnOrderMapper;
import com.supplychain.module.sales.service.SaleReturnService;
import com.supplychain.module.sales.support.SaleConstants;
import com.supplychain.module.sales.support.SalesSupport;
import com.supplychain.module.sales.vo.SaleReturnQueryVO;
import com.supplychain.module.sales.vo.SaleReturnSaveVO;
import com.supplychain.module.wms.support.StoreWarehouseSupport;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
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
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 销售退货 Service 实现
 * 退货必须挂在原销售单上：退款按原行净额单价，成本按原行成本单价冲减，库存按原成本回补
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SaleReturnServiceImpl implements SaleReturnService {

    /** 金额精度，与 sale_return_order.refund_amount decimal(14,2) 一致 */
    private static final int MONEY_SCALE = 2;

    /** 单价精度，与 sale_return_item.refund_price decimal(12,4) 一致 */
    private static final int PRICE_SCALE = 4;

    private final SaleReturnOrderMapper saleReturnOrderMapper;
    private final SaleReturnItemMapper saleReturnItemMapper;
    private final SaleOrderMapper saleOrderMapper;
    private final SaleOrderItemMapper saleOrderItemMapper;
    private final StoreWarehouseSupport storeWarehouseSupport;
    private final WmsStoreNameSupport storeNameSupport;
    private final SalesSupport salesSupport;

    @Override
    public PageResult<SaleReturnDTO> pageReturns(PageParam param, SaleReturnQueryVO query) {
        Page<SaleReturnOrder> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<SaleReturnOrder> wrapper = new LambdaQueryWrapper<SaleReturnOrder>()
                .eq(query.getStoreId() != null, SaleReturnOrder::getStoreId, query.getStoreId())
                .eq(hasText(query.getStatus()), SaleReturnOrder::getStatus, query.getStatus())
                .ge(query.getStartTime() != null, SaleReturnOrder::getReturnTime, query.getStartTime())
                .le(query.getEndTime() != null, SaleReturnOrder::getReturnTime, query.getEndTime())
                .orderByDesc(SaleReturnOrder::getReturnTime)
                .orderByDesc(SaleReturnOrder::getId);
        if (hasText(query.getKeyword())) {
            String keyword = query.getKeyword().trim();
            List<Long> saleOrderIds = saleOrderMapper.selectList(new LambdaQueryWrapper<SaleOrder>()
                            .select(SaleOrder::getId)
                            .like(SaleOrder::getSaleNo, keyword)).stream()
                    .map(SaleOrder::getId).collect(Collectors.toList());
            wrapper.and(q -> {
                q.like(SaleReturnOrder::getReturnNo, keyword);
                if (!saleOrderIds.isEmpty()) {
                    q.or().in(SaleReturnOrder::getSaleOrderId, saleOrderIds);
                }
            });
        }

        Page<SaleReturnOrder> result = saleReturnOrderMapper.selectPage(page, wrapper);
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(result.getRecords().stream()
                .map(SaleReturnOrder::getStoreId).distinct().collect(Collectors.toList()));
        Map<Long, String> saleNos = loadSaleNos(result.getRecords().stream()
                .map(SaleReturnOrder::getSaleOrderId).distinct().collect(Collectors.toList()));
        List<SaleReturnDTO> records = result.getRecords().stream()
                .map(order -> toDTO(order, storeNames, saleNos, Collections.emptyList()))
                .collect(Collectors.toList());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public SaleReturnDTO detail(Long id, Long storeId) {
        SaleReturnOrder order = saleReturnOrderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("SALE_RETURN_NOT_FOUND", "销售退货单不存在");
        }
        if (storeId != null && !storeId.equals(order.getStoreId())) {
            throw new BusinessException("FORBIDDEN", "无权查看该退货单");
        }
        List<SaleReturnItem> items = saleReturnItemMapper.selectList(new LambdaQueryWrapper<SaleReturnItem>()
                .eq(SaleReturnItem::getReturnOrderId, id)
                .orderByAsc(SaleReturnItem::getId));
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(Collections.singletonList(order.getStoreId()));
        Map<Long, String> saleNos = loadSaleNos(Collections.singletonList(order.getSaleOrderId()));
        return toDTO(order, storeNames, saleNos, items);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(SaleReturnSaveVO saveVO, Long storeId) {
        if (saveVO == null || saveVO.getSaleOrderId() == null) {
            throw new BusinessException("PARAM_INVALID", "请选择原销售单");
        }
        if (saveVO.getItems() == null || saveVO.getItems().isEmpty()) {
            throw new BusinessException("PARAM_INVALID", "退货明细不能为空");
        }
        // 锁住原销售单，串行化同一张单的并发退货与作废，避免累计退量被同时放行
        SaleOrder saleOrder = saleOrderMapper.selectByIdForUpdate(saveVO.getSaleOrderId());
        if (saleOrder == null) {
            throw new BusinessException("SALE_NOT_FOUND", "原销售单不存在");
        }
        if (storeId != null && !storeId.equals(saleOrder.getStoreId())) {
            throw new BusinessException("FORBIDDEN", "无权操作该销售单");
        }
        if (saveVO.getStoreId() != null && !saveVO.getStoreId().equals(saleOrder.getStoreId())) {
            throw new BusinessException("PARAM_INVALID", "退货门店与原销售单不一致");
        }
        if (!SaleConstants.STATUS_EFFECTIVE.equals(saleOrder.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "已作废的销售单不能退货");
        }

        LocalDateTime returnTime = saveVO.getReturnTime() != null ? saveVO.getReturnTime() : LocalDateTime.now();
        if (saleOrder.getSaleTime() != null && returnTime.isBefore(saleOrder.getSaleTime())) {
            throw new BusinessException("PARAM_INVALID", "退货时间不能早于原销售时间");
        }
        if (returnTime.isAfter(LocalDateTime.now())) {
            throw new BusinessException("PARAM_INVALID", "退货时间不能晚于当前时间");
        }

        List<Long> saleItemIds = new ArrayList<>(saveVO.getItems().size());
        for (SaleReturnSaveVO.Item source : saveVO.getItems()) {
            if (source.getSaleItemId() == null) {
                throw new BusinessException("PARAM_INVALID", "退货明细缺少原销售明细");
            }
            if (nvl(source.getQty()).signum() <= 0) {
                throw new BusinessException("PARAM_INVALID", "退货数量必须大于 0");
            }
            saleItemIds.add(source.getSaleItemId());
        }
        if (saleItemIds.stream().distinct().count() < saleItemIds.size()) {
            throw new BusinessException("PARAM_INVALID", "同一销售明细不能重复退货，请合并数量");
        }
        Map<Long, SaleOrderItem> saleItemMap = saleOrderItemMapper.selectBatchIds(saleItemIds).stream()
                .collect(Collectors.toMap(SaleOrderItem::getId, item -> item, (first, second) -> first));
        Map<Long, SaleItemReturnedDTO> returnedMap = new HashMap<>();
        for (SaleItemReturnedDTO row : saleReturnItemMapper.selectReturnedQty(saleItemIds)) {
            returnedMap.put(row.getSaleItemId(), row);
        }

        List<SaleReturnItem> items = new ArrayList<>(saveVO.getItems().size());
        for (SaleReturnSaveVO.Item source : saveVO.getItems()) {
            SaleOrderItem origin = saleItemMap.get(source.getSaleItemId());
            if (origin == null || !origin.getOrderId().equals(saleOrder.getId())) {
                throw new BusinessException("PARAM_INVALID", "退货明细与原销售单不匹配");
            }
            BigDecimal returnedQty = returnedMap.containsKey(origin.getId())
                    ? nvl(returnedMap.get(origin.getId()).getQty()) : BigDecimal.ZERO;
            BigDecimal remaining = nvl(origin.getQty()).subtract(returnedQty);
            BigDecimal qty = source.getQty().setScale(MONEY_SCALE, RoundingMode.HALF_UP);
            if (qty.signum() <= 0) {
                throw new BusinessException("PARAM_INVALID",
                        String.format("商品[%s]退货数量必须大于 0", origin.getProductName()));
            }
            if (qty.compareTo(remaining) > 0) {
                throw new BusinessException("RETURN_QUOTA_EXCEEDED",
                        String.format("商品[%s]退货数量超过可退数量，原销售 %s，已退 %s，本次 %s",
                                origin.getProductName(), plain(origin.getQty()), plain(returnedQty), plain(qty)));
            }
            items.add(buildReturnItem(origin, returnedMap.get(origin.getId()), qty, source.getRemark()));
        }

        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal refundAmount = BigDecimal.ZERO;
        BigDecimal totalCostAmount = BigDecimal.ZERO;
        for (SaleReturnItem item : items) {
            totalQty = totalQty.add(item.getQty());
            refundAmount = refundAmount.add(item.getRefundAmount());
            totalCostAmount = totalCostAmount.add(item.getCostAmount());
        }

        SaleReturnOrder order = new SaleReturnOrder();
        order.setReturnNo(SaleConstants.RETURN_NO_PREFIX + IdUtil.getSnowflakeNextIdStr());
        order.setStoreId(saleOrder.getStoreId());
        order.setSaleOrderId(saleOrder.getId());
        order.setReturnTime(returnTime);
        order.setStatus(SaleConstants.STATUS_EFFECTIVE);
        order.setTotalQty(totalQty);
        order.setRefundAmount(refundAmount);
        order.setTotalCostAmount(totalCostAmount);
        order.setReason(nullToEmpty(saveVO.getReason()));
        order.setOperatorId(LoginUserUtil.getOperatorId());
        order.setOperatorName(LoginUserUtil.getOperatorName());
        order.setRemark(nullToEmpty(saveVO.getRemark()));
        saleReturnOrderMapper.insert(order);

        for (SaleReturnItem item : items) {
            item.setReturnOrderId(order.getId());
            saleReturnItemMapper.insert(item);
        }
        Long warehouseId = saleOrder.getWarehouseId() != null
                ? saleOrder.getWarehouseId() : storeWarehouseSupport.ensureWarehouse(saleOrder.getStoreId()).getId();
        Long operatorId = LoginUserUtil.getOperatorId();
        String operatorName = LoginUserUtil.getOperatorName();
        // 与出库、作废保持同一加锁顺序
        items.stream().sorted(Comparator.comparing(SaleReturnItem::getProductId))
                .forEach(item -> salesSupport.moveSaleReturn(warehouseId, order, item, operatorId, operatorName));

        log.info("[销售退货] returnNo: {}, saleNo: {}, refund: {}, cost: {}, items: {}",
                order.getReturnNo(), saleOrder.getSaleNo(), refundAmount, totalCostAmount, items.size());
        return order.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id, Long storeId) {
        SaleReturnOrder order = saleReturnOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("SALE_RETURN_NOT_FOUND", "销售退货单不存在");
        }
        if (storeId != null && !storeId.equals(order.getStoreId())) {
            throw new BusinessException("FORBIDDEN", "无权操作该退货单");
        }
        if (!SaleConstants.STATUS_EFFECTIVE.equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "只有生效的退货单可以作废，请刷新后查看");
        }
        requireWithinVoidWindow(order.getReturnTime());
        List<SaleReturnItem> items = saleReturnItemMapper.selectList(new LambdaQueryWrapper<SaleReturnItem>()
                .eq(SaleReturnItem::getReturnOrderId, id));
        if (items.isEmpty()) {
            throw new BusinessException("SALE_RETURN_ITEM_MISSING", "退货单没有明细，不能作废");
        }
        SaleOrder saleOrder = saleOrderMapper.selectById(order.getSaleOrderId());
        if (saleOrder == null) {
            throw new BusinessException("SALE_NOT_FOUND", "原销售单不存在");
        }
        Long warehouseId = saleOrder.getWarehouseId() != null
                ? saleOrder.getWarehouseId() : storeWarehouseSupport.ensureWarehouse(saleOrder.getStoreId()).getId();
        LocalDateTime now = LocalDateTime.now();
        Long operatorId = LoginUserUtil.getOperatorId();
        String operatorName = LoginUserUtil.getOperatorName();
        items.stream().sorted(Comparator.comparing(SaleReturnItem::getProductId))
                .forEach(item -> salesSupport.reverseReturn(warehouseId, order, item, operatorId, operatorName));

        int rows = saleReturnOrderMapper.update(null, new LambdaUpdateWrapper<SaleReturnOrder>()
                .eq(SaleReturnOrder::getId, id)
                .eq(SaleReturnOrder::getStatus, SaleConstants.STATUS_EFFECTIVE)
                .set(SaleReturnOrder::getStatus, SaleConstants.STATUS_VOID)
                .set(SaleReturnOrder::getVoidTime, now)
                .set(SaleReturnOrder::getVoidId, operatorId)
                .set(SaleReturnOrder::getVoidName, operatorName)
                .set(SaleReturnOrder::getVoidReason, "销售退货单作废")
                .set(SaleReturnOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "退货单状态已变更，请刷新后重试");
        }
        log.info("[销售退货作废] returnNo: {}, operator: {}", order.getReturnNo(), operatorName);
    }

    /**
     * 退款与成本按原行金额倒推；整行退完用「原行金额 − 已退金额」收口，避免分位尾差
     */
    private SaleReturnItem buildReturnItem(SaleOrderItem origin, SaleItemReturnedDTO returned,
                                           BigDecimal qty, String remark) {
        BigDecimal originQty = nvl(origin.getQty());
        BigDecimal returnedQty = returned == null ? BigDecimal.ZERO : nvl(returned.getQty());
        boolean fullReturn = returnedQty.add(qty).compareTo(originQty) == 0;

        BigDecimal refundPrice = originQty.signum() == 0 ? BigDecimal.ZERO
                : nvl(origin.getNetAmount()).divide(originQty, PRICE_SCALE, RoundingMode.HALF_UP);
        BigDecimal refundAmount;
        if (fullReturn) {
            BigDecimal returnedRefund = returned == null ? BigDecimal.ZERO : nvl(returned.getRefundAmount());
            refundAmount = nvl(origin.getNetAmount()).subtract(returnedRefund).max(BigDecimal.ZERO);
        } else {
            refundAmount = qty.multiply(refundPrice).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        }

        BigDecimal costUnit = nvl(origin.getCostUnit());
        BigDecimal costAmount;
        if (fullReturn) {
            BigDecimal returnedCost = returned == null ? BigDecimal.ZERO : nvl(returned.getCostAmount());
            costAmount = nvl(origin.getCostAmount()).subtract(returnedCost).max(BigDecimal.ZERO);
        } else {
            costAmount = qty.multiply(costUnit).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        }

        SaleReturnItem item = new SaleReturnItem();
        item.setSaleItemId(origin.getId());
        item.setProductId(origin.getProductId());
        item.setProductCode(nullToEmpty(origin.getProductCode()));
        item.setProductName(nullToEmpty(origin.getProductName()));
        item.setSpecification(nullToEmpty(origin.getSpecification()));
        item.setUnit(nullToEmpty(origin.getUnit()));
        item.setQty(qty);
        item.setRefundPrice(refundPrice);
        item.setRefundAmount(refundAmount.setScale(MONEY_SCALE, RoundingMode.HALF_UP));
        item.setCostUnit(costUnit);
        item.setCostAmount(costAmount.setScale(MONEY_SCALE, RoundingMode.HALF_UP));
        item.setRemark(nullToEmpty(remark));
        return item;
    }

    private void requireWithinVoidWindow(LocalDateTime businessTime) {
        LocalDate today = LocalDate.now();
        if (businessTime != null && businessTime.toLocalDate().isBefore(today.minusDays(1))) {
            throw new BusinessException("SALE_VOID_EXPIRED", "仅支持作废当日或次日的单据，跨期请走盘点或重新登记销售");
        }
    }

    private Map<Long, String> loadSaleNos(List<Long> saleOrderIds) {
        List<Long> ids = saleOrderIds.stream().filter(id -> id != null).distinct().collect(Collectors.toList());
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> saleNos = new HashMap<>();
        for (SaleOrder order : saleOrderMapper.selectBatchIds(ids)) {
            saleNos.put(order.getId(), order.getSaleNo());
        }
        return saleNos;
    }

    private SaleReturnDTO toDTO(SaleReturnOrder order, Map<Long, String> storeNames,
                                Map<Long, String> saleNos, List<SaleReturnItem> items) {
        SaleReturnDTO dto = new SaleReturnDTO();
        dto.setId(order.getId());
        dto.setReturnNo(order.getReturnNo());
        dto.setStoreId(order.getStoreId());
        dto.setStoreName(storeNames.get(order.getStoreId()));
        dto.setSaleOrderId(order.getSaleOrderId());
        dto.setSaleNo(saleNos.get(order.getSaleOrderId()));
        dto.setReturnTime(order.getReturnTime());
        dto.setStatus(order.getStatus());
        dto.setTotalQty(order.getTotalQty());
        dto.setRefundAmount(order.getRefundAmount());
        dto.setTotalCostAmount(order.getTotalCostAmount());
        dto.setReason(order.getReason());
        dto.setOperatorName(order.getOperatorName());
        dto.setCreateTime(order.getCreateTime());
        dto.setVoidTime(order.getVoidTime());
        dto.setVoidName(order.getVoidName());
        dto.setVoidReason(order.getVoidReason());
        dto.setRemark(order.getRemark());
        dto.setItems(items.stream().map(this::toItemDTO).collect(Collectors.toList()));
        return dto;
    }

    private SaleReturnItemDTO toItemDTO(SaleReturnItem source) {
        SaleReturnItemDTO dto = new SaleReturnItemDTO();
        dto.setId(source.getId());
        dto.setSaleItemId(source.getSaleItemId());
        dto.setProductId(source.getProductId());
        dto.setProductCode(source.getProductCode());
        dto.setProductName(source.getProductName());
        dto.setSpecification(source.getSpecification());
        dto.setUnit(source.getUnit());
        dto.setQty(source.getQty());
        dto.setRefundPrice(source.getRefundPrice());
        dto.setRefundAmount(source.getRefundAmount());
        dto.setCostUnit(source.getCostUnit());
        dto.setCostAmount(source.getCostAmount());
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

    private String plain(BigDecimal value) {
        return nvl(value).stripTrailingZeros().toPlainString();
    }
}
