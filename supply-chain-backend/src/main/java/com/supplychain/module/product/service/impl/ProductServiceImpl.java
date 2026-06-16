package com.supplychain.module.product.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.product.dto.ProductSimpleDTO;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductCategory;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.product.mapper.ProductCategoryMapper;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.product.service.ProductService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 商品 Service 实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    private final ProductMapper productMapper;
    private final ProductCategoryMapper productCategoryMapper;
    private final ProductSupplierBindingMapper productSupplierBindingMapper;

    @Override
    public PageResult<Product> page(PageParam param, Long categoryId, String keyword, String status) {
        log.info("[商品分页查询] 开始查询，参数: pageNum={}, pageSize={}, categoryId={}, keyword={}", 
                param.getPageNum(), param.getPageSize(), categoryId, keyword);
        
        Page<Product> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<Product> wrapper = buildProductWrapper(categoryId, keyword, status);
        Page<Product> result = productMapper.selectPage(page, wrapper);
        
        List<Product> records = result.getRecords();
        fillProductExtraFields(records);
        
        log.info("[商品分页查询] 查询完成，总数: {}, 当前页记录数: {}", result.getTotal(), records.size());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    private void fillProductExtraFields(List<Product> products) {
        if (products == null || products.isEmpty()) {
            return;
        }

        List<Long> categoryIds = products.stream()
                .map(Product::getCategoryId)
                .filter(id -> id != null)
                .distinct()
                .collect(Collectors.toList());

        Map<Long, String> categoryNameMap = Map.of();
        if (!categoryIds.isEmpty()) {
            List<ProductCategory> categories = productCategoryMapper.selectBatchIds(categoryIds);
            categoryNameMap = categories.stream()
                    .collect(Collectors.toMap(ProductCategory::getId, ProductCategory::getCategoryName));
        }

        List<Long> productIds = products.stream()
                .map(Product::getId)
                .collect(Collectors.toList());

        Map<Long, Long> supplierCountMap = Map.of();
        if (!productIds.isEmpty()) {
            List<ProductSupplierBinding> bindings = productSupplierBindingMapper.selectList(
                    new LambdaQueryWrapper<ProductSupplierBinding>()
                            .in(ProductSupplierBinding::getProductId, productIds));
            supplierCountMap = bindings.stream()
                    .collect(Collectors.groupingBy(ProductSupplierBinding::getProductId, Collectors.counting()));
        }

        final Map<Long, String> finalCategoryNameMap = categoryNameMap;
        final Map<Long, Long> finalSupplierCountMap = supplierCountMap;

        for (Product product : products) {
            if (product.getCategoryId() != null) {
                product.setCategoryName(finalCategoryNameMap.getOrDefault(product.getCategoryId(), ""));
            }

            product.setSupplierCount(finalSupplierCountMap.getOrDefault(product.getId(), 0L).intValue());
        }
    }

    private String generateProductCode() {
        String dateStr = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        LambdaQueryWrapper<Product> wrapper = new LambdaQueryWrapper<Product>()
                .like(Product::getProductCode, "P" + dateStr)
                .orderByDesc(Product::getId)
                .last("LIMIT 1");
        Product last = productMapper.selectOne(wrapper);
        int seq = 1;
        if (last != null && last.getProductCode() != null) {
            String lastCode = last.getProductCode();
            int idx = lastCode.lastIndexOf("-");
            if (idx > 0) {
                try {
                    seq = Integer.parseInt(lastCode.substring(idx + 1)) + 1;
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return String.format("P%s-%04d", dateStr, seq);
    }

    @Override
    public Product getById(Long id) {
        log.info("[商品详情查询] 开始查询，ID: {}", id);
        
        Product product = productMapper.selectById(id);
        if (product == null) {
            throw new BusinessException("PRODUCT_NOT_FOUND", "商品不存在");
        }
        
        fillProductExtraFields(List.of(product));
        log.info("[商品详情查询] 查询完成，商品编码: {}", product.getProductCode());
        return product;
    }

    @Override
    public void save(Product product) {
        if (product.getProductCode() == null || product.getProductCode().trim().isEmpty()) {
            product.setProductCode(generateProductCode());
        }
        product.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
        productMapper.insert(product);
    }

    @Override
    public void update(Product product) {
        productMapper.updateById(product);
    }

    @Override
    public void toggleStatus(Long id) {
        Product product = productMapper.selectById(id);
        if (product != null) {
            Product update = new Product();
            update.setId(id);
            update.setStatus(StatusEnum.CommontStatus.ENABLED.getValue().equals(product.getStatus()) ? StatusEnum.CommontStatus.DISABLED.getValue() : StatusEnum.CommontStatus.ENABLED.getValue());
            productMapper.updateById(update);
        }
    }

    @Override
    public void delete(Long id) {
        productMapper.deleteById(id);
    }

    @Override
    public List<ProductSimpleDTO> getProductListForStore(Long categoryId, String keyword) {
        Page<Product> page = new Page<>(1, 100); // 默认分页，最多返回100条
        LambdaQueryWrapper<Product> wrapper = new LambdaQueryWrapper<Product>()
                .eq(Product::getStatus, StatusEnum.CommontStatus.ENABLED.getValue())
                .eq(categoryId != null, Product::getCategoryId, categoryId)
                .and(keyword != null && !keyword.isEmpty(), w -> w
                        .like(Product::getProductName, keyword)
                        .or()
                        .like(Product::getProductCode, keyword));
        Page<Product> result = productMapper.selectPage(page, wrapper);
        
        return result.getRecords().stream()
                .map(product -> new ProductSimpleDTO(
                        product.getId(),
                        product.getProductName(),
                        product.getProductCode(),
                        product.getSpecification(),
                        product.getUnit(),
                        product.getReferencePrice(),
                        product.getCategoryId()
                ))
                .collect(Collectors.toList());
    }

    /**
     * 构建商品查询条件
     */
    private LambdaQueryWrapper<Product> buildProductWrapper(Long categoryId, String keyword, String status) {
        LambdaQueryWrapper<Product> wrapper = new LambdaQueryWrapper<Product>()
                .and(keyword != null && !keyword.isEmpty(), w -> w
                        .like(Product::getProductName, keyword)
                        .or()
                        .like(Product::getProductCode, keyword))
                .eq(status != null && !status.isEmpty(), Product::getStatus, status)
                .orderByDesc(Product::getCreateTime);
        
        // 如果指定了分类ID，查询该分类及其所有子分类
        if (categoryId != null) {
            List<Long> categoryIds = getAllCategoryIds(categoryId);
            wrapper.in(!categoryIds.isEmpty(), Product::getCategoryId, categoryIds);
        }
        
        return wrapper;
    }
    
    /**
     * 递归获取分类及其所有子分类的ID列表
     * @param parentId 父分类ID
     * @return 分类ID列表
     */
    private List<Long> getAllCategoryIds(Long parentId) {
        List<Long> ids = new java.util.ArrayList<>();
        ids.add(parentId);
        
        // 查询直接子分类
        LambdaQueryWrapper<ProductCategory> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ProductCategory::getParentId, parentId);
        List<ProductCategory> children = productCategoryMapper.selectList(wrapper);
        
        // 递归获取子分类的子分类
        for (ProductCategory child : children) {
            ids.addAll(getAllCategoryIds(child.getId()));
        }
        
        return ids;
    }
}
