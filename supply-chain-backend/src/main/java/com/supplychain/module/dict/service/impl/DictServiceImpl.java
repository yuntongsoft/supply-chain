package com.supplychain.module.dict.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.dict.dto.DictCategoryDTO;
import com.supplychain.module.dict.dto.DictItemDTO;
import com.supplychain.module.dict.entity.SysDictCategory;
import com.supplychain.module.dict.entity.SysDictItem;
import com.supplychain.module.dict.mapper.SysDictCategoryMapper;
import com.supplychain.module.dict.mapper.SysDictItemMapper;
import com.supplychain.module.dict.service.DictService;
import com.supplychain.module.dict.vo.DictCategorySaveVO;
import com.supplychain.module.dict.vo.DictItemSaveVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 数据字典 Service 实现类
 * 
 * 提供字典分类和字典项的查询、新增、修改、删除功能
 * 支持按分类编码批量获取字典项，用于前端下拉框等场景
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DictServiceImpl implements DictService {

    private final SysDictCategoryMapper dictCategoryMapper;
    private final SysDictItemMapper dictItemMapper;

    /**
     * 获取所有启用的字典分类列表
     * 按排序号升序排列
     * 
     * 性能优化：MyBatis-Plus 自动添加 WHERE deleted = 0 条件
     * 
     * @return 字典分类 DTO 列表
     */
    @Override
    public List<DictCategoryDTO> getCategories() {
        log.info("开始查询所有启用的字典分类");
        
        // MyBatis-Plus 自动添加 WHERE deleted = 0，无需手动指定
        List<SysDictCategory> categories = dictCategoryMapper.selectList(
                new LambdaQueryWrapper<SysDictCategory>()
                        .eq(SysDictCategory::getStatus, StatusEnum.CommontStatus.ENABLED.getValue())
                        .orderByAsc(SysDictCategory::getSortOrder));
        
        log.debug("查询到字典分类数量: {}", categories.size());
        
        return categories.stream()
                .map(this::convertToCategoryDTO)
                .collect(Collectors.toList());
    }

    /**
     * 获取所有字典项（按分类编码分组）
     * 一次性加载所有分类和字典项，适用于前端初始化时缓存全部字典数据
     * 
     * 性能优化：使用 2 次查询代替 N+1 查询
     * 1. 查询所有分类（MyBatis-Plus 自动添加 deleted = 0）
     * 2. 查询所有分类下的字典项（MyBatis-Plus 自动添加 deleted = 0）
     * 
     * @return Map<分类编码, 字典项列表>
     */
    @Override
    public Map<String, List<DictItemDTO>> getAllItems() {
        log.info("开始查询所有字典项（按分类编码分组）");
        
        // 第1次查询：获取所有启用的分类（自动过滤已删除）
        List<SysDictCategory> categories = dictCategoryMapper.selectList(
                new LambdaQueryWrapper<SysDictCategory>()
                        .eq(SysDictCategory::getStatus, StatusEnum.CommontStatus.ENABLED.getValue())
                        .orderByAsc(SysDictCategory::getSortOrder));
        
        if (categories.isEmpty()) {
            log.warn("没有找到任何启用的字典分类");
            return new HashMap<>();
        }
        
        log.debug("查询到字典分类数量: {}", categories.size());
        
        // 提取分类ID列表
        List<Long> categoryIds = categories.stream()
                .map(SysDictCategory::getId)
                .collect(Collectors.toList());
        
        // 构建分类ID到分类编码的映射
        Map<Long, String> idToCodeMap = categories.stream()
                .collect(Collectors.toMap(SysDictCategory::getId, SysDictCategory::getCategoryCode));
        
        // 第2次查询：获取所有分类下的启用字典项（一次性查询，自动过滤已删除）
        List<SysDictItem> allItems = dictItemMapper.selectList(
                new LambdaQueryWrapper<SysDictItem>()
                        .in(SysDictItem::getCategoryId, categoryIds)
                        .eq(SysDictItem::getStatus, StatusEnum.CommontStatus.ENABLED.getValue())  // ⭐ 只查询启用的字典项
                        .orderByAsc(SysDictItem::getSortOrder));
        
        log.debug("查询到字典项总数: {}", allItems.size());
        
        // ⭐ 按分类编码分组（使用已有的 idToCodeMap 缓存）
        Map<String, List<DictItemDTO>> result = new HashMap<>();
        for (SysDictItem item : allItems) {
            String code = idToCodeMap.get(item.getCategoryId());
            if (code != null) {
                // 构建单个分类的缓存
                Map<Long, String> singleCategoryCache = new HashMap<>();
                singleCategoryCache.put(item.getCategoryId(), code);
                result.computeIfAbsent(code, k -> new ArrayList<>())
                        .add(convertToItemDTO(item, singleCategoryCache));
            }
        }
        
        log.info("字典项按分类分组完成，共 {} 个分类有数据", result.size());
        return result;
    }

    /**
     * 根据分类编码获取字典项列表
     * 只返回启用的字典项，按排序号升序排列
     * 
     * @param categoryCode 分类编码
     * @return 字典项 DTO 列表
     */
    @Override
    public List<DictItemDTO> getItems(String categoryCode) {
        log.info("查询字典项，分类编码: {}", categoryCode);
        
        // 第1步：根据分类编码查找分类（自动过滤已删除）
        SysDictCategory category = dictCategoryMapper.selectOne(
                new LambdaQueryWrapper<SysDictCategory>()
                        .eq(SysDictCategory::getCategoryCode, categoryCode));
        
        if (category == null) {
            log.warn("字典分类不存在，分类编码: {}", categoryCode);
            return List.of();
        }
        
        log.debug("找到字典分类: {}", category.getCategoryName());
        
        // 第2步：查询该分类下的所有启用字典项（自动过滤已删除）
        List<SysDictItem> items = dictItemMapper.selectList(
                new LambdaQueryWrapper<SysDictItem>()
                        .eq(SysDictItem::getCategoryId, category.getId())
                        .eq(SysDictItem::getStatus, StatusEnum.CommontStatus.ENABLED.getValue())
                        .orderByAsc(SysDictItem::getSortOrder));
        
        log.debug("查询到字典项数量: {}", items.size());
        
        // ⭐ 性能优化：批量预加载分类信息，避免 N+1 查询
        Map<Long, String> categoryCache = new HashMap<>();
        if (!items.isEmpty()) {
            List<Long> categoryIds = items.stream()
                    .map(SysDictItem::getCategoryId)
                    .distinct()
                    .collect(Collectors.toList());
            
            List<SysDictCategory> categories = dictCategoryMapper.selectBatchIds(categoryIds);
            categoryCache = categories.stream()
                    .collect(Collectors.toMap(SysDictCategory::getId, SysDictCategory::getCategoryCode));
        }
        
        final Map<Long, String> finalCategoryCache = categoryCache;
        return items.stream()
                .map(item -> convertToItemDTO(item, finalCategoryCache))
                .collect(Collectors.toList());
    }

    /**
     * 新增字典分类
     * @param vo 字典分类保存请求对象
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveCategory(DictCategorySaveVO vo) {
        log.info("新增字典分类，分类编码: {}, 分类名称: {}", vo.getCategoryCode(), vo.getCategoryName());
        
        // ⭐ 验证 categoryCode 必填（只在新增时校验）
        if (vo.getCategoryCode() == null || vo.getCategoryCode().trim().isEmpty()) {
            throw new BusinessException("DICT_CATEGORY_CODE_REQUIRED", "分类编码不能为空");
        }
        
        SysDictCategory category = new SysDictCategory();
        BeanUtils.copyProperties(vo, category);
        // MyBatis-Plus 会自动设置 deleted = 0，无需手动设置
        
        // 如果未指定状态，默认为启用
        if (category.getStatus() == null) {
            category.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
        }
        
        dictCategoryMapper.insert(category);
        log.info("字典分类新增成功，ID: {}", category.getId());
    }

    /**
     * 更新字典分类
     * 
     * @param id 分类ID
     * @param vo 字典分类保存请求对象
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateCategory(Long id, DictCategorySaveVO vo) {
        log.info("更新字典分类，ID: {}, 分类编码: {}", id, vo.getCategoryCode());
        
        SysDictCategory category = new SysDictCategory();
        BeanUtils.copyProperties(vo, category);
        category.setId(id);
        
        dictCategoryMapper.updateById(category);
        log.info("字典分类更新成功，ID: {}", id);
    }

    /**
     * 删除字典分类（逻辑删除）
     * 
     * MyBatis-Plus 自动处理逻辑删除：
     * - 调用 deleteById() 时自动执行 UPDATE SET deleted = 1
     * - 无需手动创建对象并设置 deleted = 1
     * 
     * 注意：删除分类后，该分类下的字典项仍然保留，但无法通过正常查询获取
     * 
     * @param id 分类ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteCategory(Long id) {
        log.info("删除字典分类，ID: {}", id);
        
        // 第1步：检查分类是否存在
        SysDictCategory category = dictCategoryMapper.selectById(id);
        if (category == null) {
            log.warn("字典分类不存在，ID: {}", id);
            return;
        }
        
        // 第2步：检查是否有字典项关联
        Long itemCount = dictItemMapper.selectCount(
                new LambdaQueryWrapper<SysDictItem>()
                        .eq(SysDictItem::getCategoryId, id));
        
        if (itemCount > 0) {
            log.warn("字典分类下存在 {} 个字典项，无法删除", itemCount);
            throw new BusinessException("DICT_CATEGORY_HAS_ITEMS", "该分类下存在 " + itemCount + " 个字典项，请先删除字典项");
        }
        
        // 第3步：执行逻辑删除
        dictCategoryMapper.deleteById(id);
        
        log.info("字典分类删除成功，ID: {}", id);
    }

    /**
     * 新增字典项
     * 根据分类编码自动关联分类ID
     * 
     * @param vo 字典项保存请求对象
     * @throws RuntimeException 如果分类编码不存在
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveItem(DictItemSaveVO vo) {
        log.info("新增字典项，分类编码: {}, 字典项标签: {}", vo.getCategoryCode(), vo.getLabel());
        
        // ⭐ 验证 categoryCode 必填（只在新增时校验）
        if (vo.getCategoryCode() == null || vo.getCategoryCode().trim().isEmpty()) {
            throw new BusinessException("DICT_ITEM_CATEGORY_CODE_REQUIRED", "分类编码不能为空");
        }
        
        // 根据分类编码查找分类ID（自动过滤已删除）
        SysDictCategory category = getCategoryByCode(vo.getCategoryCode());
        
        SysDictItem item = new SysDictItem();
        item.setCategoryId(category.getId());
        // ⭐ 手动设置字段，因为 VO 和 Entity 的字段名不一致
        item.setItemLabel(vo.getLabel());           // label -> itemLabel
        item.setItemValue(vo.getValue());           // value -> itemValue
        item.setItemCode(vo.getItemCode());         // itemCode -> itemCode（前端传递，可为空）
        item.setSortOrder(vo.getSortOrder() != null ? vo.getSortOrder() : 0);  // sortOrder -> sortOrder
        item.setStatus(vo.getStatus() != null ? vo.getStatus() : StatusEnum.CommontStatus.ENABLED.getValue());  // status -> status
        item.setRemark(vo.getRemark());             // remark -> remark
        dictItemMapper.insert(item);
        log.info("字典项新增成功，ID: {}", item.getId());
    }

    /**
     * 更新字典项
     * 根据分类编码重新关联分类ID（支持修改所属分类）
     * 
     * @param id 字典项ID
     * @param vo 字典项保存请求对象
     * @throws RuntimeException 如果分类编码不存在
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateItem(Long id, DictItemSaveVO vo) {
        log.info("更新字典项，ID: {}, 分类编码: {}", id, vo.getCategoryCode());
        
        // 第1步：查询原有字典项，避免 null 覆盖
        SysDictItem existingItem = dictItemMapper.selectById(id);
        if (existingItem == null) {
            log.error("字典项不存在，ID: {}", id);
            throw new BusinessException("DICT_ITEM_NOT_FOUND", "字典项不存在");
        }
        
        // 第2步：确定分类ID（如果传了 categoryCode 就重新查找，否则使用原有的）
        Long categoryId;
        if (vo.getCategoryCode() != null && !vo.getCategoryCode().trim().isEmpty()) {
            // 传了 categoryCode，重新查找分类
            SysDictCategory category = getCategoryByCode(vo.getCategoryCode());
            categoryId = category.getId();
        } else {
            // 没传 categoryCode，使用原有的分类ID
            categoryId = existingItem.getCategoryId();
        }
        
        // 第3步：构建更新对象，只更新非 null 字段
        SysDictItem item = new SysDictItem();
        item.setId(id);
        item.setCategoryId(categoryId);
        item.setItemLabel(vo.getLabel() != null ? vo.getLabel() : existingItem.getItemLabel());
        item.setItemValue(vo.getValue() != null ? vo.getValue() : existingItem.getItemValue());
        item.setItemCode(vo.getItemCode() != null ? vo.getItemCode() : existingItem.getItemCode());
        item.setSortOrder(vo.getSortOrder() != null ? vo.getSortOrder() : existingItem.getSortOrder());
        item.setStatus(vo.getStatus() != null ? vo.getStatus() : existingItem.getStatus());
        item.setRemark(vo.getRemark() != null ? vo.getRemark() : existingItem.getRemark());
        
        dictItemMapper.updateById(item);
        log.info("字典项更新成功，ID: {}", id);
    }

    /**
     * 删除字典项（逻辑删除）
     * 
     * MyBatis-Plus 自动处理逻辑删除：
     * - 调用 deleteById() 时自动执行 UPDATE SET deleted = 1
     * - 无需手动创建对象并设置 deleted = 1
     * 
     * @param id 字典项ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteItem(Long id) {
        log.info("删除字典项，ID: {}", id);
        
        // MyBatis-Plus 自动执行逻辑删除：UPDATE sys_dict_item SET deleted = 1 WHERE id = ?
        dictItemMapper.deleteById(id);
        
        log.info("字典项删除成功，ID: {}", id);
    }

    /**
     * 将 SysDictCategory 实体转换为 DictCategoryDTO
     * 
     * @param entity 字典分类实体
     * @return 字典分类 DTO
     */
    private DictCategoryDTO convertToCategoryDTO(SysDictCategory entity) {
        DictCategoryDTO dto = new DictCategoryDTO();
        BeanUtils.copyProperties(entity, dto);
        return dto;
    }

    /**
     * 将 SysDictItem 实体转换为 DictItemDTO
     * ⭐ 性能优化：批量预加载分类信息，避免 N+1 查询问题
     *
     * @param entity 字典项实体
     * @param categoryCache 分类缓存 Map<分类ID, 分类编码>
     * @return 字典项 DTO
     */
    private DictItemDTO convertToItemDTO(SysDictItem entity, Map<Long, String> categoryCache) {
        DictItemDTO dto = new DictItemDTO();
        // ⭐ 大部分字段可以直接复制（字段名一致）
        BeanUtils.copyProperties(entity, dto);
        
        // ⭐ 从缓存中获取分类编码，避免每次查询数据库
        if (entity.getCategoryId() != null && categoryCache != null) {
            String categoryCode = categoryCache.get(entity.getCategoryId());
            if (categoryCode != null) {
                dto.setCategoryCode(categoryCode);
            }
        }
        
        return dto;
    }
    
    /**
     * 根据分类编码查询分类（公共方法，减少代码冗余）
     *
     * @param categoryCode 分类编码
     * @return 字典分类实体
     * @throws RuntimeException 如果分类不存在
     */
    private SysDictCategory getCategoryByCode(String categoryCode) {
        SysDictCategory category = dictCategoryMapper.selectOne(
                new LambdaQueryWrapper<SysDictCategory>()
                        .eq(SysDictCategory::getCategoryCode, categoryCode));
        
        if (category == null) {
            log.error("字典分类不存在，分类编码: {}", categoryCode);
            throw new BusinessException("DICT_CATEGORY_NOT_FOUND", "字典分类不存在");
        }
        
        log.debug("找到字典分类: {}, ID: {}", category.getCategoryName(), category.getId());
        return category;
    }
}
