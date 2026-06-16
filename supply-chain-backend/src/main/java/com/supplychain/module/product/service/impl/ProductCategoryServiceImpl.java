package com.supplychain.module.product.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.product.dto.ProductCategorySimpleDTO;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductCategory;
import com.supplychain.module.product.mapper.ProductCategoryMapper;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.product.service.ProductCategoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 商品分类 Service 实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductCategoryServiceImpl implements ProductCategoryService {

    private final ProductCategoryMapper productCategoryMapper;
    private final ProductMapper productMapper;

    @Override
    public List<ProductCategory> tree() {
        List<ProductCategory> allCategories = productCategoryMapper.selectList(
                new LambdaQueryWrapper<ProductCategory>()
                        .orderByAsc(ProductCategory::getSortOrder));
        return buildTree(allCategories, 0L);
    }

    @Override
    public PageResult<ProductCategory> page(PageParam param, String keyword) {
        int pageNum = param.getPageNum() != null ? param.getPageNum() : 1;
        int pageSize = param.getPageSize() != null ? param.getPageSize() : 10;

        Page<ProductCategory> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<ProductCategory> wrapper = new LambdaQueryWrapper<ProductCategory>()
                .orderByAsc(ProductCategory::getSortOrder);

        if (keyword != null && !keyword.trim().isEmpty()) {
            wrapper.and(w -> w.like(ProductCategory::getCategoryName, keyword.trim())
                    .or()
                    .like(ProductCategory::getCategoryCode, keyword.trim()));
        }

        Page<ProductCategory> result = productCategoryMapper.selectPage(page, wrapper);
        List<ProductCategory> records = result.getRecords();

        fillParentNames(records);

        return PageResult.of(records, result.getTotal(), pageNum, pageSize);
    }

    private void fillParentNames(List<ProductCategory> categories) {
        if (categories == null || categories.isEmpty()) {
            return;
        }

        List<Long> parentIds = categories.stream()
                .map(ProductCategory::getParentId)
                .filter(id -> id != null && id != 0)
                .distinct()
                .collect(Collectors.toList());

        Map<Long, String> parentNameMap = Map.of();
        if (!parentIds.isEmpty()) {
            List<ProductCategory> parentCategories = productCategoryMapper.selectBatchIds(parentIds);
            parentNameMap = parentCategories.stream()
                    .collect(Collectors.toMap(ProductCategory::getId, ProductCategory::getCategoryName));
        }

        for (ProductCategory category : categories) {
            if (category.getCategoryCode() != null) {
                category.setCategoryCode(category.getCategoryCode().trim());
            }

            if (category.getParentId() != null && category.getParentId() != 0) {
                category.setParentName(parentNameMap.getOrDefault(category.getParentId(), "顶级分类"));
            } else {
                category.setParentName("顶级分类");
            }
        }
    }

    private List<ProductCategory> buildTree(List<ProductCategory> all, Long parentId) {
        List<ProductCategory> children = all.stream()
                .filter(c -> c.getParentId() != null && c.getParentId().equals(parentId))
                .collect(Collectors.toList());
        for (ProductCategory child : children) {
            child.setLabel(child.getCategoryName());
            List<ProductCategory> subs = buildTree(all, child.getId());
            child.setChildren(subs);
        }
        return children;
    }

    @Override
    public void save(ProductCategory category) {
        category.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
        if (category.getParentId() == null || category.getParentId() == 0) {
            category.setLevel(1);
        } else {
            ProductCategory parent = productCategoryMapper.selectById(category.getParentId());
            category.setLevel(parent != null ? parent.getLevel() + 1 : 1);
        }
        productCategoryMapper.insert(category);
    }

    @Override
    public void update(ProductCategory category) {
        log.info("Updating category: id={}, name={}, code={}, parentId={}, sortOrder={}, status={}",
                category.getId(), category.getCategoryName(), category.getCategoryCode(),
                category.getParentId(), category.getSortOrder(), category.getStatus());
        productCategoryMapper.updateById(category);
    }

    @Override
    public void delete(Long id) {
        // 检查是否有子分类
        Long childCount = productCategoryMapper.selectCount(
                new LambdaQueryWrapper<ProductCategory>()
                        .eq(ProductCategory::getParentId, id));
        if (childCount > 0) {
            throw new BusinessException("该分类下有子分类，无法删除");
        }
        
        // 检查该分类下是否有商品（此时已无子分类，只需检查当前分类）
        Long productCount = productMapper.selectCount(
                new LambdaQueryWrapper<Product>()
                        .eq(Product::getCategoryId, id));
        if (productCount > 0) {
            throw new BusinessException("该分类下有商品，无法删除");
        }
        
        productCategoryMapper.deleteById(id);
    }

    @Override
    public List<ProductCategorySimpleDTO> getCategoryList() {
        List<ProductCategory> categories = productCategoryMapper.selectList(new LambdaQueryWrapper<ProductCategory>()
                .eq(ProductCategory::getStatus, StatusEnum.CommontStatus.ENABLED.getValue())
                .orderByAsc(ProductCategory::getSortOrder));
        
        return categories.stream()
                .map(cat -> new ProductCategorySimpleDTO(cat.getId(), cat.getCategoryName()))
                .collect(Collectors.toList());
    }
}
