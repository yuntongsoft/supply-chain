package com.supplychain.module.product.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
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
 *
 * @author supply-chain
 * @since 2026-07-08
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    /**
     * 商品 Mapper
     */
    private final ProductMapper productMapper;
    /**
     * 商品分类 Mapper，用于回填分类名称与递归查询子分类
     */
    private final ProductCategoryMapper productCategoryMapper;
    /**
     * 商品供应商绑定 Mapper，用于统计每个商品的绑定供应商数量
     */
    private final ProductSupplierBindingMapper productSupplierBindingMapper;

    /**
     * 分页查询商品，支持按分类（含子分类）、关键字与状态过滤，并回填分类名称和供应商数量
     *
     * @param param      分页参数
     * @param categoryId 分类 ID，为空表示不限分类
     * @param keyword    商品名称或编码关键字，可为空
     * @param status     商品状态，可为空
     * @return 商品分页结果
     */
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

    /**
     * 批量回填商品的分类名称与绑定供应商数量，避免逐条查询
     *
     * @param products 商品列表
     */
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

    /**
     * 按 P + 日期 + 四位流水号生成商品编码，流水号取当日已有编码的最大值加一
     *
     * @return 商品编码，形如 P20260722-0001
     */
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

    /**
     * 查询商品详情，商品不存在时抛出业务异常
     *
     * @param id 商品 ID
     * @return 商品详情，含分类名称与绑定供应商数量
     */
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

    /**
     * 新增商品，编码为空时自动生成，状态默认为启用
     *
     * @param product 商品信息
     */
    @Override
    public void save(Product product) {
        if (product.getProductCode() == null || product.getProductCode().trim().isEmpty()) {
            product.setProductCode(generateProductCode());
        }
        product.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
        productMapper.insert(product);
    }

    /**
     * 修改商品信息
     *
     * @param product 商品信息，按 ID 更新
     */
    @Override
    public void update(Product product) {
        productMapper.updateById(product);
        // updateById 跳过 null 字段，表单把保质期清空时要显式落库，否则旧值会继续参与效期推算
        if (product.getValidDays() == null) {
            productMapper.update(null, new LambdaUpdateWrapper<Product>()
                    .eq(Product::getId, product.getId())
                    .set(Product::getValidDays, null));
        }
    }

    /**
     * 切换商品上下架状态，启用与停用互换
     *
     * @param id 商品 ID
     */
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

    /**
     * 删除商品
     *
     * @param id 商品 ID
     */
    @Override
    public void delete(Long id) {
        productMapper.deleteById(id);
    }

    /**
     * 查询门店端可选商品，仅返回启用状态，支持按分类与关键字过滤，最多返回 100 条
     *
     * @param categoryId 分类 ID，可为空
     * @param keyword    商品名称或编码关键字，可为空
     * @return 商品简要信息列表
     */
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
