package com.supplychain.module.wms.support;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.wms.entity.WmsWarehouse;
import com.supplychain.module.wms.mapper.WmsWarehouseMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

/**
 * 门店仓开通与解析
 *
 * @author supply-chain
 * @since 2026-11-18
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StoreWarehouseSupport {

    /** 门店仓编码前缀 */
    private static final String WAREHOUSE_CODE_PREFIX = "SW";

    private final WmsWarehouseMapper warehouseMapper;
    private final StoreMapper storeMapper;

    /**
     * 取门店仓，未开通时按门店资料自动建仓
     *
     * @param storeId 门店 ID
     * @return 门店仓
     */
    public WmsWarehouse ensureWarehouse(Long storeId) {
        if (storeId == null) {
            throw new BusinessException("STORE_NOT_FOUND", "门店不存在，无法定位门店仓");
        }
        WmsWarehouse warehouse = warehouseMapper.selectByStoreId(storeId);
        if (warehouse != null) {
            return warehouse;
        }

        Store store = storeMapper.selectById(storeId);
        if (store == null) {
            throw new BusinessException("STORE_NOT_FOUND", "门店不存在，无法开通门店仓");
        }

        warehouse = new WmsWarehouse();
        warehouse.setWarehouseCode(WAREHOUSE_CODE_PREFIX + store.getStoreCode());
        warehouse.setWarehouseName(store.getStoreName() + "门店仓");
        warehouse.setWarehouseType(StatusEnum.WmsWarehouseType.STORE.getValue());
        warehouse.setStoreId(storeId);
        warehouse.setAddress(store.getAddress());
        warehouse.setContactName(store.getContactName());
        warehouse.setContactPhone(store.getContactPhone());
        warehouse.setStatus(store.getStatus());
        warehouse.setRemark("门店收货自动入库的目标仓库");
        try {
            warehouseMapper.insert(warehouse);
        } catch (DuplicateKeyException e) {
            // 并发收货时另一路已建好门店仓，唯一索引兜底后重取
            warehouse = warehouseMapper.selectByStoreId(storeId);
            if (warehouse == null) {
                throw new BusinessException("WAREHOUSE_INIT_FAILED", "门店仓初始化失败，请重试");
            }
        }
        log.info("[门店仓开通] storeId: {}, warehouseCode: {}", storeId, warehouse.getWarehouseCode());
        return warehouse;
    }
}
