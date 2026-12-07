package com.supplychain.module.wms.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.wms.mapper.WmsInboundItemMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 单据明细的商品口径：批量取商品资料、最近入库单价
 * 出库与盘点的明细快照都从这里取，商品存在性校验与单价回退规则只维护一份
 *
 * @author supply-chain
 * @since 2026-11-23
 */
@Component
@RequiredArgsConstructor
public class WmsProductSupport {

    private final ProductMapper productMapper;
    private final WmsInboundItemMapper inboundItemMapper;

    /**
     * 批量取商品资料，顺带校验同商品不重复与商品存在
     *
     * @param productIds       明细商品ID，调用方需先排除 null
     * @param duplicateMessage 同商品重复登记时的提示，各单据按自己的数量语义措辞
     * @return 商品ID → 商品资料
     */
    public Map<Long, Product> requireProducts(List<Long> productIds, String duplicateMessage) {
        if (productIds.stream().distinct().count() < productIds.size()) {
            throw new BusinessException("PARAM_INVALID", duplicateMessage);
        }
        Map<Long, Product> productMap = productMapper.selectBatchIds(productIds).stream()
                .collect(Collectors.toMap(Product::getId, product -> product, (first, second) -> first));
        List<Long> missingProductIds = productIds.stream()
                .filter(productId -> !productMap.containsKey(productId)).distinct().collect(Collectors.toList());
        if (!missingProductIds.isEmpty()) {
            throw new BusinessException("PARAM_INVALID", "商品不存在: " + missingProductIds);
        }
        return productMap;
    }

    /**
     * 批量取商品资料，允许商品已不存在：全盘范围取库存行快照，不因单个商品被下架而整单失败
     *
     * @param productIds 明细商品ID
     * @return 商品ID → 商品资料
     */
    public Map<Long, Product> loadProducts(List<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return productMapper.selectBatchIds(productIds).stream()
                .collect(Collectors.toMap(Product::getId, product -> product, (first, second) -> first));
    }

    /**
     * 按商品编码批量取商品资料，供 Excel 导入按编码匹配
     *
     * @param productCodes 商品编码集合
     * @return 商品编码 → 商品资料
     */
    public Map<String, Product> loadProductsByCodes(Collection<String> productCodes) {
        if (productCodes == null || productCodes.isEmpty()) {
            return Collections.emptyMap();
        }
        return productMapper.selectList(new LambdaQueryWrapper<Product>()
                        .in(Product::getProductCode, productCodes)).stream()
                .collect(Collectors.toMap(Product::getProductCode, product -> product, (first, second) -> first));
    }

    /**
     * 按商品名称批量取商品资料，供销售导入按名称匹配（文件可能只给名称不给编码）
     *
     * @param productNames 商品名称集合
     * @return 商品列表
     */
    public List<Product> loadProductsByNames(Collection<String> productNames) {
        if (productNames == null || productNames.isEmpty()) {
            return Collections.emptyList();
        }
        return productMapper.selectList(new LambdaQueryWrapper<Product>()
                .in(Product::getProductName, productNames));
    }

    /**
     * 估值单价：优先取该仓库该商品最近一次合格入库单价
     *
     * @return 单价，无入库记录时返回 null，由调用方决定是否兜底
     */
    public BigDecimal latestUnitPrice(Long warehouseId, Long productId) {
        if (warehouseId == null || productId == null) {
            return null;
        }
        return inboundItemMapper.selectLatestUnitPrice(warehouseId, productId);
    }
}
