package com.supplychain.module.product.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.enums.SupplierTypeEnum;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.module.product.dto.ProductBindingListDTO;
import com.supplychain.module.product.dto.ProductSupplierBindingDTO;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductCategory;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.product.mapper.ProductCategoryMapper;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.product.service.ProductSupplierBindingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 商品-供应商绑定 Service 实现
 *
 * @author supply-chain
 * @since 2026-07-13
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductSupplierBindingServiceImpl implements ProductSupplierBindingService {

    /**
     * 商品供应商绑定 Mapper
     */
    private final ProductSupplierBindingMapper bindingMapper;
    /**
     * 商品 Mapper，绑定列表以商品为主表分页
     */
    private final ProductMapper productMapper;
    /**
     * 商品分类 Mapper，用于回填分类名称与递归查询子分类
     */
    private final ProductCategoryMapper categoryMapper;
    /**
     * 供应商 Mapper，用于回填供应商名称与编码
     */
    private final SupplierMapper supplierMapper;

    /**
     * 分页查询商品绑定概览，按商品维度汇总绑定数量及主、备用供应商名称
     *
     * @param param      分页参数
     * @param categoryId 分类 ID（含子分类），可为空
     * @param keyword    商品名称或编码关键字，可为空
     * @return 商品绑定列表分页结果
     */
    @Override
    public PageResult<ProductBindingListDTO> getBindingList(PageParam param, Long categoryId, String keyword) {
        Page<Product> productPage = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<Product> productWrapper = new LambdaQueryWrapper<Product>();
        
        // 如果有分类ID，查询该分类及其所有子分类
        if (categoryId != null) {
            List<Long> categoryIds = getAllCategoryIds(categoryId);
            productWrapper.in(Product::getCategoryId, categoryIds);
        }
        
        productWrapper.and(keyword != null && !keyword.isEmpty(), w -> w
                .like(Product::getProductName, keyword)
                .or()
                .like(Product::getProductCode, keyword))
                .orderByDesc(Product::getCreateTime);
        
        Page<Product> resultPage = productMapper.selectPage(productPage, productWrapper);

        List<Product> products = resultPage.getRecords();
        if (products.isEmpty()) {
            return PageResult.of(new ArrayList<>(), resultPage.getTotal(), param.getPageNum(), param.getPageSize());
        }

        List<Long> productIds = products.stream().map(Product::getId).collect(Collectors.toList());
        List<ProductSupplierBinding> bindings = bindingMapper.selectList(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .in(ProductSupplierBinding::getProductId, productIds)
                        .eq(ProductSupplierBinding::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));

        Set<Long> supplierIds = bindings.stream().map(ProductSupplierBinding::getSupplierId).collect(Collectors.toSet());
        final Map<Long, String> supplierNameMap;
        if (!supplierIds.isEmpty()) {
            List<Supplier> suppliers = supplierMapper.selectList(
                    new LambdaQueryWrapper<Supplier>()
                            .in(Supplier::getId, supplierIds));
            supplierNameMap = suppliers.stream()
                    .collect(Collectors.toMap(Supplier::getId, Supplier::getSupplierName));
        } else {
            supplierNameMap = new HashMap<>();
        }

        Set<Long> categoryIds = products.stream().map(Product::getCategoryId).filter(Objects::nonNull).collect(Collectors.toSet());
        final Map<Long, String> categoryNameMap;
        if (!categoryIds.isEmpty()) {
            List<ProductCategory> categories = categoryMapper.selectList(
                    new LambdaQueryWrapper<ProductCategory>()
                            .in(ProductCategory::getId, categoryIds));
            categoryNameMap = categories.stream()
                    .collect(Collectors.toMap(ProductCategory::getId, ProductCategory::getCategoryName));
        } else {
            categoryNameMap = new HashMap<>();
        }

        Map<Long, List<ProductSupplierBinding>> bindingMap = bindings.stream()
                .collect(Collectors.groupingBy(ProductSupplierBinding::getProductId));

        List<ProductBindingListDTO> result = new ArrayList<>();
        for (Product product : products) {
            ProductBindingListDTO dto = new ProductBindingListDTO();
            dto.setProductId(product.getId());
            dto.setProductCode(product.getProductCode());
            dto.setProductName(product.getProductName());
            dto.setBrand(product.getBrand());
            dto.setSpecification(product.getSpecification());
            dto.setCategoryName(categoryNameMap.getOrDefault(product.getCategoryId(), "-"));

            List<ProductSupplierBinding> productBindings = bindingMap.getOrDefault(product.getId(), new ArrayList<>());
            dto.setBindCount(productBindings.size());

            List<String> mainList = productBindings.stream()
                    .filter(b -> SupplierTypeEnum.MAIN_SUPPLIER.getCode().equals(b.getSupplierType()))
                    .map(b -> supplierNameMap.get(b.getSupplierId()))
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            dto.setMainSuppliers(mainList.isEmpty() ? "-" : String.join("、", mainList));

            List<String> backupList = productBindings.stream()
                    .filter(b -> SupplierTypeEnum.BACKUP_SUPPLIER.getCode().equals(b.getSupplierType()))
                    .map(b -> supplierNameMap.get(b.getSupplierId()))
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            dto.setBackupSuppliers(backupList.isEmpty() ? "-" : String.join("、", backupList));

            result.add(dto);
        }

        return PageResult.of(result, resultPage.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 查询指定商品的全部绑定关系，按供应商类型升序排列并回填供应商名称与编码
     *
     * @param productId 商品 ID
     * @return 绑定关系列表，无绑定时返回空列表
     */
    @Override
    public List<ProductSupplierBindingDTO> getByProductId(Long productId) {
        List<ProductSupplierBinding> bindings = bindingMapper.selectList(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .eq(ProductSupplierBinding::getProductId, productId)
                        .orderByAsc(ProductSupplierBinding::getSupplierType));

        if (bindings.isEmpty()) {
            return new ArrayList<>();
        }

        Set<Long> supplierIds = bindings.stream().map(ProductSupplierBinding::getSupplierId).collect(Collectors.toSet());
        List<Supplier> suppliers = supplierMapper.selectList(
                new LambdaQueryWrapper<Supplier>()
                        .in(Supplier::getId, supplierIds));
        Map<Long, Supplier> supplierMap = suppliers.stream()
                .collect(Collectors.toMap(Supplier::getId, s -> s));

        List<ProductSupplierBindingDTO> result = new ArrayList<>();
        for (ProductSupplierBinding binding : bindings) {
            ProductSupplierBindingDTO dto = new ProductSupplierBindingDTO();
            BeanUtils.copyProperties(binding, dto);
            Supplier supplier = supplierMap.get(binding.getSupplierId());
            if (supplier != null) {
                dto.setSupplierName(supplier.getSupplierName());
                dto.setSupplierCode(supplier.getSupplierCode());
            }
            result.add(dto);
        }
        return result;
    }

    /**
     * 全量覆盖保存商品的供应商绑定：先清理历史记录（含已逻辑删除的，避免唯一约束冲突），再逐条插入新绑定
     *
     * @param productId 商品 ID
     * @param bindings  新的绑定关系，为空表示仅解绑
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveBinding(Long productId, List<ProductSupplierBindingDTO> bindings) {
        log.info("保存商品绑定: productId={}, bindingCount={}", productId, bindings.size());
        // 先物理删除已逻辑删除的记录（避免唯一约束冲突）
        bindingMapper.deletePhysical(productId);
        log.info("已清理已删除的绑定记录");
        
        // 再逻辑删除当前有效的绑定记录
        int deleteCount = bindingMapper.delete(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .eq(ProductSupplierBinding::getProductId, productId));
        log.info("已删除原有绑定: {}", deleteCount);
        
        // 如果没有新绑定，直接返回
        if (bindings == null || bindings.isEmpty()) {
            log.info("没有新的绑定数据，跳过插入");
            return;
        }
        
        // 插入新绑定
        for (ProductSupplierBindingDTO dto : bindings) {
            log.info("插入绑定: supplierId={}, type={}, price={}, cycle={}", 
                    dto.getSupplierId(), dto.getSupplierType(), dto.getSupplyPrice(), dto.getSupplyCycle());
            ProductSupplierBinding binding = new ProductSupplierBinding();
            binding.setProductId(productId);
            binding.setSupplierId(dto.getSupplierId());
            binding.setSupplierType(dto.getSupplierType());
            binding.setSupplyPrice(DecimalScale.price(dto.getSupplyPrice()));
            binding.setSupplyCycle(dto.getSupplyCycle());
            binding.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
            binding.setRemark(dto.getRemark());
            bindingMapper.insert(binding);
        }
        log.info("绑定保存完成");
    }

    /**
     * 解除指定商品的全部供应商绑定
     *
     * @param productId 商品 ID
     */
    @Override
    public void unbindAll(Long productId) {
        bindingMapper.delete(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .eq(ProductSupplierBinding::getProductId, productId));
    }
    
    /**
     * 获取分类及其所有子分类的ID列表
     */
    private List<Long> getAllCategoryIds(Long parentId) {
        List<Long> ids = new ArrayList<>();
        ids.add(parentId);
        
        List<ProductCategory> children = categoryMapper.selectList(
                new LambdaQueryWrapper<ProductCategory>()
                        .eq(ProductCategory::getParentId, parentId));
        
        for (ProductCategory child : children) {
            ids.addAll(getAllCategoryIds(child.getId()));
        }
        
        return ids;
    }
}
