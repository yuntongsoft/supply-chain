package com.supplychain.module.product.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.product.dto.ProductBindingListDTO;
import com.supplychain.module.product.dto.ProductSupplierBindingDTO;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductCategory;
import com.supplychain.module.product.service.ProductCategoryService;
import com.supplychain.module.product.service.ProductService;
import com.supplychain.module.product.service.ProductSupplierBindingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 商品管理 Controller
 *
 * @author supply-chain
 * @since 2026-07-22
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/product")
@Tag(name = "ProductController", description = "商品管理")
@RequiredArgsConstructor
public class ProductController {

    /**
     * 商品服务，负责商品的分页、详情、增删改与上下架
     */
    private final ProductService productService;
    /**
     * 商品分类服务，负责分类树、分页与分类维护
     */
    private final ProductCategoryService productCategoryService;
    /**
     * 商品供应商绑定服务，维护商品与供应商的供货关系
     */
    private final ProductSupplierBindingService productSupplierBindingService;

    // ========== 分类管理 ==========

    @GetMapping("/category/tree")
    @Operation(summary = "获取商品分类树")
    public Result<List<ProductCategory>> categoryTree() {
        return Result.success(productCategoryService.tree());
    }

    @GetMapping("/category/list")
    @SaCheckPermission("product:category:view")
    @Operation(summary = "商品分类分页列表")
    public Result<PageResult<ProductCategory>> categoryList(@Valid PageParam param,
                                                            @RequestParam(required = false) String keyword) {
        return Result.success(productCategoryService.page(param, keyword));
    }

    @PostMapping("/category/save")
    @SaCheckPermission("product:category:edit")
    @Operation(summary = "新增商品分类")
    @OperationLog(module = "商品管理", operationType = "新增", description = "新增商品分类: #{#category.categoryName}")
    public Result<Void> saveCategory(@Valid @RequestBody ProductCategory category) {
        productCategoryService.save(category);
        return Result.success();
    }

    @PutMapping("/category/update")
    @SaCheckPermission("product:category:edit")
    @Operation(summary = "编辑商品分类")
    @OperationLog(module = "商品管理", operationType = "修改", description = "修改商品分类: #{#category.categoryName}")
    public Result<Void> updateCategory(@Valid @RequestBody ProductCategory category) {
        productCategoryService.update(category);
        return Result.success();
    }

    @DeleteMapping("/category/{id}")
    @SaCheckPermission("product:category:edit")
    @Operation(summary = "删除商品分类")
    @OperationLog(module = "商品管理", operationType = "删除", description = "删除商品分类")
    public Result<Void> deleteCategory(@PathVariable Long id) {
        productCategoryService.delete(id);
        return Result.success();
    }

    // ========== 商品管理 ==========

    @GetMapping("/list")
    @SaCheckPermission("product:list:view")
    @Operation(summary = "商品分页列表")
    public Result<PageResult<Product>> list(@Valid PageParam param,
                                            @RequestParam(required = false) Long categoryId,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) String status) {
        return Result.success(productService.page(param, categoryId, keyword, status));
    }

    @GetMapping("/{id}")
    @SaCheckPermission("product:list:view")
    @Operation(summary = "获取商品详情")
    public Result<Product> detail(@PathVariable Long id) {
        return Result.success(productService.getById(id));
    }

    @PostMapping("/save")
    @SaCheckPermission("product:edit")
    @Operation(summary = "新增商品")
    @OperationLog(module = "商品管理", operationType = "新增", description = "新增商品: #{#product.productName}")
    public Result<Void> save(@Valid @RequestBody Product product) {
        productService.save(product);
        return Result.success();
    }

    @PutMapping("/update")
    @SaCheckPermission("product:edit")
    @Operation(summary = "编辑商品")
    @OperationLog(module = "商品管理", operationType = "修改", description = "修改商品: #{#product.productName}")
    public Result<Void> update(@Valid @RequestBody Product product) {
        productService.update(product);
        return Result.success();
    }

    @PostMapping("/{id}/toggle-status")
    @SaCheckPermission("product:edit")
    @Operation(summary = "上架/下架商品")
    @OperationLog(module = "商品管理", operationType = "状态切换", description = "上架/下架商品")
    public Result<Void> toggleStatus(@PathVariable Long id) {
        productService.toggleStatus(id);
        return Result.success();
    }

    @DeleteMapping("/{id}")
    @SaCheckPermission("product:edit")
    @Operation(summary = "删除商品")
    @OperationLog(module = "商品管理", operationType = "删除", description = "删除商品")
    public Result<Void> delete(@PathVariable Long id) {
        productService.delete(id);
        return Result.success();
    }

    // ========== 供应商绑定 ==========

    @GetMapping("/binding-list")
    @SaCheckPermission("product:binding:view")
    @Operation(summary = "获取商品绑定列表")
    public Result<PageResult<ProductBindingListDTO>> bindingList(@Valid PageParam param,
                                                                  @RequestParam(required = false) Long categoryId,
                                                                  @RequestParam(required = false) String keyword) {
        return Result.success(productSupplierBindingService.getBindingList(param, categoryId, keyword));
    }

    @GetMapping("/{id}/supplier-bindings")
    @SaCheckPermission("product:binding:view")
    @Operation(summary = "获取商品供应商绑定列表")
    public Result<List<ProductSupplierBindingDTO>> supplierBindings(@PathVariable Long id) {
        return Result.success(productSupplierBindingService.getByProductId(id));
    }

    @PostMapping("/supplier-binding/save")
    @SaCheckPermission("product:binding:edit")
    @Operation(summary = "保存供应商绑定关系")
    @OperationLog(module = "商品管理", operationType = "修改", description = "保存商品供应商绑定关系")
    public Result<Void> saveBinding(@RequestBody Map<String, Object> params) {
        Long productId = Long.valueOf(params.get("productId").toString());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> bindings = (List<Map<String, Object>>) params.get("bindings");
        List<ProductSupplierBindingDTO> bindingList = bindings.stream().map(m -> {
            ProductSupplierBindingDTO dto = new ProductSupplierBindingDTO();
            dto.setSupplierId(Long.valueOf(m.get("supplierId").toString()));
            dto.setSupplierType(m.get("supplierType").toString());
            if (m.get("supplyPrice") != null) {
                dto.setSupplyPrice(new java.math.BigDecimal(m.get("supplyPrice").toString()));
            }
            if (m.get("supplyCycle") != null) {
                dto.setSupplyCycle(Integer.valueOf(m.get("supplyCycle").toString()));
            }
            dto.setRemark((String) m.get("remark"));
            return dto;
        }).toList();
        productSupplierBindingService.saveBinding(productId, bindingList);
        return Result.success();
    }

    @PostMapping("/{id}/supplier-binding/unbind-all")
    @SaCheckPermission("product:binding:edit")
    @Operation(summary = "解绑所有供应商")
    @OperationLog(module = "商品管理", operationType = "删除", description = "解绑商品所有供应商")
    public Result<Void> unbindAll(@PathVariable Long id) {
        productSupplierBindingService.unbindAll(id);
        return Result.success();
    }
}
