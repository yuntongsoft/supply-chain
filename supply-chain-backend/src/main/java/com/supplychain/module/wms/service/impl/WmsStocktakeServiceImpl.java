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
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.system.entity.SysUser;
import com.supplychain.module.system.service.SysNotificationService;
import com.supplychain.module.wms.vo.WmsStocktakeAuditVO;
import com.supplychain.module.wms.dto.WmsStocktakeItemDTO;
import com.supplychain.module.wms.dto.WmsStocktakeOrderDTO;
import com.supplychain.module.wms.vo.WmsStocktakeSaveVO;
import com.supplychain.module.wms.entity.WmsStocktakeItem;
import com.supplychain.module.wms.entity.WmsStocktakeOrder;
import com.supplychain.module.wms.entity.WmsWarehouse;
import com.supplychain.module.wms.mapper.WmsStocktakeItemMapper;
import com.supplychain.module.wms.mapper.WmsStocktakeOrderMapper;
import com.supplychain.module.wms.service.WmsStocktakeService;
import com.supplychain.module.wms.support.StoreWarehouseSupport;
import com.supplychain.module.wms.support.WmsStocktakeSupport;
import com.supplychain.module.wms.vo.WmsStocktakeQueryVO;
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
    private final StoreMapper storeMapper;
    private final ProductMapper productMapper;
    private final StoreWarehouseSupport storeWarehouseSupport;
    private final WmsStocktakeSupport stocktakeSupport;
    private final SysNotificationService notificationService;

    @Override
    public PageResult<WmsStocktakeOrderDTO> pageStocktake(PageParam param, WmsStocktakeQueryVO query) {
        Page<WmsStocktakeOrder> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<WmsStocktakeOrder> wrapper = new LambdaQueryWrapper<WmsStocktakeOrder>()
                .eq(query.getStoreId() != null, WmsStocktakeOrder::getStoreId, query.getStoreId())
                .eq(hasText(query.getStocktakeType()), WmsStocktakeOrder::getStocktakeType, query.getStocktakeType())
                .eq(hasText(query.getStatus()), WmsStocktakeOrder::getStatus, query.getStatus())
                // 待审核与驳回的单据没有生效时间，时间筛选落到创建时间，否则这些单子在任何时间区间里都查不出来
                .apply(query.getStartTime() != null, "IFNULL(effective_time, create_time) >= {0}", query.getStartTime())
                .apply(query.getEndTime() != null, "IFNULL(effective_time, create_time) <= {0}", query.getEndTime())
                .orderByDesc(WmsStocktakeOrder::getCreateTime)
                .orderByDesc(WmsStocktakeOrder::getId);
        if (hasText(query.getKeyword())) {
            wrapper.like(WmsStocktakeOrder::getStocktakeNo, query.getKeyword().trim());
        }

        Page<WmsStocktakeOrder> result = stocktakeOrderMapper.selectPage(page, wrapper);
        Map<Long, String> storeNames = loadStoreNames(result.getRecords().stream()
                .map(WmsStocktakeOrder::getStoreId).distinct().collect(Collectors.toList()));
        List<WmsStocktakeOrderDTO> records = result.getRecords().stream()
                .map(order -> toDTO(order, storeNames, Collections.emptyList()))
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
        Map<Long, String> storeNames = loadStoreNames(Collections.singletonList(order.getStoreId()));
        return toDTO(order, storeNames, items);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(WmsStocktakeSaveVO saveVO, Long storeId) {
        if (saveVO == null || saveVO.getItems() == null || saveVO.getItems().isEmpty()) {
            throw new BusinessException("PARAM_INVALID", "盘点明细不能为空");
        }
        stocktakeSupport.requireInitiable(saveVO.getStocktakeType());

        Long targetStoreId = storeId != null ? storeId : saveVO.getStoreId();
        if (targetStoreId == null) {
            throw new BusinessException("PARAM_INVALID", "请选择盘点门店");
        }
        Store store = storeMapper.selectById(targetStoreId);
        if (store == null) {
            throw new BusinessException("STORE_NOT_FOUND", "门店不存在");
        }

        WmsWarehouse warehouse = storeWarehouseSupport.ensureWarehouse(targetStoreId);
        List<WmsStocktakeItem> items = buildItems(saveVO.getItems(), warehouse);

        WmsStocktakeOrder order = new WmsStocktakeOrder();
        order.setStocktakeNo(STOCKTAKE_NO_PREFIX + IdUtil.getSnowflakeNextIdStr());
        order.setWarehouseId(warehouse.getId());
        order.setStoreId(targetStoreId);
        order.setStocktakeType(saveVO.getStocktakeType());
        order.setSourceType(storeId != null ? WmsStocktakeSupport.SOURCE_TYPE_STORE_SUBMIT
                : WmsStocktakeSupport.SOURCE_TYPE_MANUAL);
        order.setTotalItems(items.size());
        order.setCheckDate(saveVO.getCheckDate() != null ? saveVO.getCheckDate() : LocalDate.now());
        order.setStatus(StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue());
        order.setOperatorId(currentOperatorId());
        order.setOperatorName(currentOperatorName());
        order.setRemark(nullToEmpty(saveVO.getRemark()));
        fillSummary(order, items);
        stocktakeOrderMapper.insert(order);

        for (WmsStocktakeItem item : items) {
            item.setStocktakeId(order.getId());
            stocktakeItemMapper.insert(item);
        }

        if (storeId != null) {
            notificationService.notifyStocktakeSubmitted(targetStoreId, store.getStoreName(),
                    order.getStocktakeNo(), items.size());
        }
        log.info("[盘点登记] stocktakeNo: {}, storeId: {}, itemCount: {}, diffItems: {}",
                order.getStocktakeNo(), targetStoreId, items.size(), order.getDiffItems());
        return order.getId();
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
        Long auditorId = currentOperatorId();
        String auditorName = currentOperatorName();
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

        if (order.getStoreId() != null && WmsStocktakeSupport.SOURCE_TYPE_STORE_SUBMIT.equals(order.getSourceType())) {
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
        if (!StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue().equals(order.getStatus())) {
            throw new BusinessException("INVALID_STATUS", "只有待审核的盘点单可以作废，已生效请重新盘点冲回");
        }

        LocalDateTime now = LocalDateTime.now();
        int rows = stocktakeOrderMapper.update(null, new LambdaUpdateWrapper<WmsStocktakeOrder>()
                .eq(WmsStocktakeOrder::getId, id)
                .eq(WmsStocktakeOrder::getStatus, StatusEnum.WmsStocktakeStatus.PENDING_AUDIT.getValue())
                .set(WmsStocktakeOrder::getStatus, StatusEnum.WmsStocktakeStatus.CANCELLED.getValue())
                .set(WmsStocktakeOrder::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException("INVALID_STATUS", "盘点单状态已变更，请刷新后重试");
        }

        // 门店自己撤回无需通知，总部代作废才告知门店结果
        if (storeId == null && WmsStocktakeSupport.SOURCE_TYPE_STORE_SUBMIT.equals(order.getSourceType())) {
            notificationService.notifyStocktakeCancelled(order.getStoreId(), order.getStocktakeNo());
        }
        log.info("[盘点作废] stocktakeNo: {}, storeId: {}", order.getStocktakeNo(), order.getStoreId());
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
        if (productIds.stream().distinct().count() < productIds.size()) {
            throw new BusinessException("PARAM_INVALID", "同一商品不能重复盘点，请合并实盘数量");
        }
        Map<Long, Product> productMap = productMapper.selectBatchIds(productIds.stream()
                        .distinct().collect(Collectors.toList())).stream()
                .collect(Collectors.toMap(Product::getId, product -> product, (first, second) -> first));
        List<Long> missingProductIds = productIds.stream()
                .filter(pid -> !productMap.containsKey(pid)).distinct().collect(Collectors.toList());
        if (!missingProductIds.isEmpty()) {
            throw new BusinessException("PARAM_INVALID", "商品不存在: " + missingProductIds);
        }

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
            BigDecimal unitPrice = stocktakeSupport.latestUnitPrice(warehouse.getId(), product.getId());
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
     * 按登记时点的账面快照汇总差异，审核生效时会以实时库存重算并覆盖
     */
    private void fillSummary(WmsStocktakeOrder order, List<WmsStocktakeItem> items) {
        int diffItems = 0;
        BigDecimal profitAmount = BigDecimal.ZERO;
        BigDecimal lossAmount = BigDecimal.ZERO;
        for (WmsStocktakeItem item : items) {
            BigDecimal diffQty = nvl(item.getDiffQty());
            if (diffQty.signum() > 0) {
                diffItems++;
                profitAmount = profitAmount.add(nvl(item.getDiffAmount()));
            } else if (diffQty.signum() < 0) {
                diffItems++;
                lossAmount = lossAmount.add(nvl(item.getDiffAmount()).abs());
            }
        }
        order.setDiffItems(diffItems);
        order.setProfitAmount(profitAmount);
        order.setLossAmount(lossAmount);
        order.setDiffAmount(profitAmount.subtract(lossAmount));
    }

    private Map<Long, String> loadStoreNames(List<Long> storeIds) {
        List<Long> ids = storeIds.stream().filter(sid -> sid != null).distinct().collect(Collectors.toList());
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> nameMap = new HashMap<>();
        for (Store store : storeMapper.selectBatchIds(ids)) {
            nameMap.put(store.getId(), store.getStoreName());
        }
        return nameMap;
    }

    private WmsStocktakeOrderDTO toDTO(WmsStocktakeOrder order, Map<Long, String> storeNames,
                                       List<WmsStocktakeItem> items) {
        WmsStocktakeOrderDTO dto = new WmsStocktakeOrderDTO();
        dto.setId(order.getId());
        dto.setStocktakeNo(order.getStocktakeNo());
        dto.setWarehouseId(order.getWarehouseId());
        dto.setStoreId(order.getStoreId());
        dto.setStoreName(storeNames.get(order.getStoreId()));
        dto.setStocktakeType(order.getStocktakeType());
        dto.setSourceType(order.getSourceType());
        dto.setTotalItems(order.getTotalItems());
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
        dto.setItems(items.stream().map(this::toItemDTO).collect(Collectors.toList()));
        return dto;
    }

    private WmsStocktakeItemDTO toItemDTO(WmsStocktakeItem source) {
        WmsStocktakeItemDTO dto = new WmsStocktakeItemDTO();
        dto.setId(source.getId());
        dto.setProductId(source.getProductId());
        dto.setProductCode(source.getProductCode());
        dto.setProductName(source.getProductName());
        dto.setSpecification(source.getSpecification());
        dto.setUnit(source.getUnit());
        dto.setBookQty(source.getBookQty());
        dto.setActualQty(source.getActualQty());
        dto.setDiffQty(source.getDiffQty());
        dto.setUnitPrice(source.getUnitPrice());
        dto.setDiffAmount(source.getDiffAmount());
        dto.setRemark(source.getRemark());
        return dto;
    }

    private Long currentOperatorId() {
        return LoginUserUtil.isLoggedIn() ? LoginUserUtil.getUserId() : null;
    }

    /**
     * 管理端取实名，门店端 Session 里没有 SysUser，退回账号名，与出库单的操作人口径一致
     */
    private String currentOperatorName() {
        SysUser user = LoginUserUtil.getUser();
        if (user != null && hasText(user.getRealName())) {
            return user.getRealName();
        }
        return nullToEmpty(LoginUserUtil.getUsername());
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
