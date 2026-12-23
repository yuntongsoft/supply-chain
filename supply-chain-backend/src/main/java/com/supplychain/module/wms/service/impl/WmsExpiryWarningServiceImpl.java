package com.supplychain.module.wms.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.wms.dto.WmsExpirySummaryDTO;
import com.supplychain.module.wms.dto.WmsExpiryWarningDTO;
import com.supplychain.module.wms.entity.WmsInventory;
import com.supplychain.module.wms.mapper.WmsInventoryMapper;
import com.supplychain.module.wms.service.WmsExpiryWarningService;
import com.supplychain.module.wms.support.WmsExpirySupport;
import com.supplychain.module.wms.support.WmsStoreNameSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 临期预警查询 Service 实现
 *
 * @author LiuShengDong
 * @since 2026-12-13
 */
@Service
@RequiredArgsConstructor
public class WmsExpiryWarningServiceImpl implements WmsExpiryWarningService {

    private static final int DEFAULT_WARN_DAYS = 30;
    private static final int MIN_WARN_DAYS = 1;
    private static final int MAX_WARN_DAYS = 365;

    private final WmsInventoryMapper inventoryMapper;
    private final WmsStoreNameSupport storeNameSupport;

    @Override
    public PageResult<WmsExpiryWarningDTO> pageWarning(PageParam param, Integer warnDays) {
        LocalDate today = LocalDate.now();
        Page<WmsInventory> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<WmsInventory> wrapper = warningWrapper(today, normalizeWarnDays(warnDays))
                .orderByAsc(WmsInventory::getExpiryDate)
                .orderByAsc(WmsInventory::getId);

        Page<WmsInventory> result = inventoryMapper.selectPage(page, wrapper);
        Map<Long, String> storeNames = storeNameSupport.loadStoreNames(result.getRecords().stream()
                .map(WmsInventory::getStoreId).collect(Collectors.toList()));
        List<WmsExpiryWarningDTO> records = result.getRecords().stream()
                .map(item -> toWarningDTO(item, storeNames, today))
                .collect(Collectors.toList());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public WmsExpirySummaryDTO summary(Integer warnDays) {
        LocalDate today = LocalDate.now();
        List<WmsInventory> rows = inventoryMapper.selectList(
                warningWrapper(today, normalizeWarnDays(warnDays)));

        int expired = 0;
        int within7 = 0;
        int warning = 0;
        for (WmsInventory row : rows) {
            String bucket = WmsExpirySupport.warningBucket(
                    WmsExpirySupport.daysToExpiry(row.getExpiryDate(), today));
            if (WmsExpirySupport.STATUS_EXPIRED.equals(bucket)) {
                expired++;
            } else if (WmsExpirySupport.STATUS_WITHIN_7.equals(bucket)) {
                within7++;
            } else if (WmsExpirySupport.STATUS_WARNING.equals(bucket)) {
                warning++;
            }
        }
        WmsExpirySummaryDTO summary = new WmsExpirySummaryDTO();
        summary.setExpiredCount(expired);
        summary.setWithin7Count(within7);
        summary.setWarningCount(warning);
        return summary;
    }

    /**
     * 已过期批次不受窗口限制；窗口只决定还未到期的批次最远看到哪一天
     */
    private LambdaQueryWrapper<WmsInventory> warningWrapper(LocalDate today, int warnDays) {
        return new LambdaQueryWrapper<WmsInventory>()
                .gt(WmsInventory::getQuantity, BigDecimal.ZERO)
                .isNotNull(WmsInventory::getExpiryDate)
                .le(WmsInventory::getExpiryDate, today.plusDays(warnDays));
    }

    static int normalizeWarnDays(Integer warnDays) {
        if (warnDays == null) {
            return DEFAULT_WARN_DAYS;
        }
        return Math.max(MIN_WARN_DAYS, Math.min(MAX_WARN_DAYS, warnDays));
    }

    private WmsExpiryWarningDTO toWarningDTO(WmsInventory source, Map<Long, String> storeNames,
                                             LocalDate today) {
        WmsExpiryWarningDTO dto = new WmsExpiryWarningDTO();
        dto.setId(source.getId());
        dto.setStoreId(source.getStoreId());
        dto.setStoreName(storeNames.get(source.getStoreId()));
        dto.setProductId(source.getProductId());
        dto.setProductCode(source.getProductCode());
        dto.setProductName(source.getProductName());
        dto.setSpecification(source.getSpecification());
        dto.setUnit(source.getUnit());
        dto.setBatchNo(source.getBatchNo());
        dto.setProductionDate(source.getProductionDate());
        dto.setExpiryDate(source.getExpiryDate());
        Integer daysToExpiry = WmsExpirySupport.daysToExpiry(source.getExpiryDate(), today);
        dto.setDaysToExpiry(daysToExpiry);
        dto.setStatus(WmsExpirySupport.warningBucket(daysToExpiry));
        dto.setQuantity(source.getQuantity());
        BigDecimal quantity = source.getQuantity() == null ? BigDecimal.ZERO : source.getQuantity();
        BigDecimal locked = source.getLockedQty() == null ? BigDecimal.ZERO : source.getLockedQty();
        dto.setAvailableQty(source.getAvailableQty() != null ? source.getAvailableQty()
                : quantity.subtract(locked));
        return dto;
    }
}
