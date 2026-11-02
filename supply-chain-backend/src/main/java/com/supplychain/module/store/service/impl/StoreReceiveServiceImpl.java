package com.supplychain.module.store.service.impl;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.store.dto.StorePurchaseOrderDTO;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.store.service.StoreReceiveService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 门店收货记录 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StoreReceiveServiceImpl implements StoreReceiveService {

    /** 采购单明细 Mapper，含门店收货记录的分页与计数 SQL */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;

    /**
     * 分页查询门店收货记录，按明细统计商品数量，超过 3 个商品时摘要追加"等"
     *
     * @param storeId 门店 ID
     * @param param 分页参数
     * @return 门店收货记录分页结果
     */
    @Override
    public PageResult<StorePurchaseOrderDTO> getReceiveList(Long storeId, PageParam param) {
        log.info("[门店收货记录] 查询门店ID: {}, 页码: {}, 每页数量: {}", storeId, param.getPageNum(), param.getPageSize());
        
        // 计算偏移量
        int offset = (param.getPageNum() - 1) * param.getPageSize();
        
        // 查询总数
        long total = purchaseOrderItemMapper.selectStoreReceiveListCount(storeId);
        
        if (total == 0) {
            return PageResult.of(new ArrayList<>(), 0L, param.getPageNum(), param.getPageSize());
        }
        
        // 查询分页数据
        List<StorePurchaseOrderDTO> dtoList = purchaseOrderItemMapper.selectStoreReceiveList(
            storeId, offset, param.getPageSize());
        
        // 补充商品摘要的"等"字（如果商品数量超过3个）
        dtoList.forEach(dto -> {
            if (dto.getItemCount() > 3 && dto.getProductSummary() != null) {
                dto.setProductSummary(dto.getProductSummary() + " 等");
            }
        });
        
        return PageResult.of(dtoList, total, param.getPageNum(), param.getPageSize());
    }
}
