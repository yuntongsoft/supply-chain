package com.supplychain.module.wms.support;

import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 门店名解析：单据列表与详情统一按门店ID批量取名，避免逐单查询
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Component
@RequiredArgsConstructor
public class WmsStoreNameSupport {

    private final StoreMapper storeMapper;

    /**
     * @param storeIds 门店ID，允许为 null，内部去重过滤
     * @return 门店ID → 门店名称，空入参返回空 Map
     */
    public Map<Long, String> loadStoreNames(List<Long> storeIds) {
        List<Long> ids = storeIds.stream().filter(id -> id != null).distinct().collect(Collectors.toList());
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> nameMap = new HashMap<>();
        for (Store store : storeMapper.selectBatchIds(ids)) {
            nameMap.put(store.getId(), store.getStoreName());
        }
        return nameMap;
    }
}
