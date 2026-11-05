package com.supplychain.module.purchase.support;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;

/**
 * 报价明细 store_allocations JSON 解析
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Slf4j
public final class StoreAllocationParser {

    private StoreAllocationParser() {
    }

    /**
     * 解析格式为 [{"storeId":1,"storeName":"门店A","quantity":30}] 的分配 JSON，
     * 空值或格式错误时返回空列表
     */
    public static List<StoreAllocation> parse(String allocationsJson) {
        List<StoreAllocation> allocations = new ArrayList<>();
        if (allocationsJson == null || allocationsJson.isBlank()) {
            return allocations;
        }
        try {
            JSONArray jsonArray = JSONUtil.parseArray(allocationsJson);
            for (Object obj : jsonArray) {
                JSONObject jsonObj = (JSONObject) obj;
                StoreAllocation allocation = new StoreAllocation();
                allocation.setStoreId(jsonObj.getLong("storeId"));
                allocation.setStoreName(jsonObj.getStr("storeName"));
                allocation.setQuantity(jsonObj.getBigDecimal("quantity"));
                allocation.setStoreAddress("");
                allocations.add(allocation);
            }
        } catch (Exception e) {
            log.error("[解析门店分配] 异常，json: {}, error: {}", allocationsJson, e.getMessage(), e);
        }
        return allocations;
    }
}
