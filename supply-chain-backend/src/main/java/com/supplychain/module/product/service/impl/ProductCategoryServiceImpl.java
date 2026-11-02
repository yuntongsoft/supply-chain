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
 *
 * @author supply-chain
 * @since 2026-07-14
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductCategoryServiceImpl implements ProductCategoryService {

    /**
     * 商品分类 Mapper
     */
    private final ProductCategoryMapper productCategoryMapper;
    /**
     * 商品 Mapper，删除分类时用于校验分类下是否仍有商品
     */
    private final ProductMapper productMapper;

    /**
     * 查询全部分类并按 sortOrder 升序组装为树，顶级分类的 parentId 为 0
     *
     * @return 分类树，子节点放在 children 中
     */
    @Override
    public List<ProductCategory> tree() {
        List<ProductCategory> allCategories = productCategoryMapper.selectList(
                new LambdaQueryWrapper<ProductCategory>()
                        .orderByAsc(ProductCategory::getSortOrder));
        return buildTree(allCategories, 0L);
    }

    /**
     * 分页查询分类，支持按分类名称或编码模糊搜索，并回填上级分类名称
     *
     * @param param   分页参数，页码与每页条数缺省时取 1 和 10
     * @param keyword 搜索关键字，可为空
     * @return 分类分页结果
     */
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

    /**
     * 批量回填上级分类名称，顶级分类统一显示为“顶级分类”，同时去除分类编码首尾空格
     *
     * @param categories 待处理的分类列表
     */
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

    /**
     * 递归按 parentId 组装分类树，并设置树控件使用的 label 字段
     *
     * @param all      全部分类
     * @param parentId 当前层级的父分类 ID
     * @return 该父分类下的子分类列表
     */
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

    /**
     * 新增分类，默认启用；层级按父分类层级加一，无父分类时为一级
     *
     * @param category 分类信息
     */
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

    /**
     * 修改分类信息
     *
     * @param category 分类信息，按 ID 更新
     */
    @Override
    public void update(ProductCategory category) {
        log.info("Updating category: id={}, name={}, code={}, parentId={}, sortOrder={}, status={}",
                category.getId(), category.getCategoryName(), category.getCategoryCode(),
                category.getParentId(), category.getSortOrder(), category.getStatus());
        productCategoryMapper.updateById(category);
    }

    /**
     * 删除分类，存在子分类或分类下仍有商品时拒绝删除
     *
     * @param id 分类 ID
     */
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

    /**
     * 查询启用状态的分类，按排序号升序，仅保留 ID 与名称供下拉选择使用
     *
     * @return 分类简要信息列表
     */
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
