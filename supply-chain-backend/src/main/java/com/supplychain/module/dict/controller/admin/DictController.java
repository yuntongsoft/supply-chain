package com.supplychain.module.dict.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;

import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.Result;
import com.supplychain.module.dict.dto.DictCategoryDTO;
import com.supplychain.module.dict.dto.DictItemDTO;
import com.supplychain.module.dict.service.DictService;
import com.supplychain.module.dict.vo.DictCategorySaveVO;
import com.supplychain.module.dict.vo.DictItemSaveVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 数据字典管理 Controller
 *
 * @author supply-chain
 * @since 2026-06-04
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/dict")
@Tag(name = "DictController", description = "数据字典管理")
@RequiredArgsConstructor
public class DictController {

    /** 字典服务，负责分类与字典项的查询和维护 */
    private final DictService dictService;

    @GetMapping("/category/list")
    @Operation(summary = "字典分类列表")
    public Result<List<DictCategoryDTO>> categoryList() {
        return Result.success(dictService.getCategories());
    }

    @GetMapping("/all")
    @Operation(summary = "获取所有字典")
    public Result<Map<String, List<DictItemDTO>>> getAllDict() {
        return Result.success(dictService.getAllItems());
    }

    @PostMapping("/category/save")
    @SaCheckPermission("system:dictionary:edit")
    @Operation(summary = "新增字典分类")
    @OperationLog(module = "系统", operationType = "新增", description = "新增字典分类: #{#vo.categoryName}")
    public Result<Void> saveCategory(@Valid @RequestBody DictCategorySaveVO vo) {
        dictService.saveCategory(vo);
        return Result.success();
    }

    @PutMapping("/category/update/{id}")
    @SaCheckPermission("system:dictionary:edit")
    @Operation(summary = "编辑字典分类")
    @OperationLog(module = "系统", operationType = "修改", description = "修改字典分类: #{#vo.categoryName}")
    public Result<Void> updateCategory(@PathVariable Long id, @Valid @RequestBody DictCategorySaveVO vo) {
        dictService.updateCategory(id, vo);
        return Result.success();
    }

    @DeleteMapping("/category/{id}")
    @SaCheckPermission("system:dictionary:edit")
    @Operation(summary = "删除字典分类")
    @OperationLog(module = "系统", operationType = "删除", description = "删除字典分类")
    public Result<Void> deleteCategory(@PathVariable Long id) {
        dictService.deleteCategory(id);
        return Result.success();
    }

    @GetMapping("/{categoryCode}/items")
    @Operation(summary = "字典项列表")
    public Result<List<DictItemDTO>> items(@PathVariable String categoryCode) {
        return Result.success(dictService.getItems(categoryCode));
    }

    @PostMapping("/item/save")
    @SaCheckPermission("system:dictionary:edit")
    @Operation(summary = "新增字典项")
    @OperationLog(module = "系统", operationType = "新增", description = "新增字典项: #{#vo.itemLabel}")
    public Result<Void> saveItem(@Valid @RequestBody DictItemSaveVO vo) {
        dictService.saveItem(vo);
        return Result.success();
    }

    @PutMapping("/item/update/{id}")
    @SaCheckPermission("system:dictionary:edit")
    @Operation(summary = "编辑字典项")
    @OperationLog(module = "系统", operationType = "修改", description = "修改字典项: #{#vo.itemLabel}")
    public Result<Void> updateItem(@PathVariable Long id, @Valid @RequestBody DictItemSaveVO vo) {
        dictService.updateItem(id, vo);
        return Result.success();
    }

    @DeleteMapping("/item/{id}")
    @SaCheckPermission("system:dictionary:edit")
    @Operation(summary = "删除字典项")
    @OperationLog(module = "系统", operationType = "删除", description = "删除字典项")
    public Result<Void> deleteItem(@PathVariable Long id) {
        dictService.deleteItem(id);
        return Result.success();
    }
}
