package com.supplychain.module.dict.service;

import com.supplychain.module.dict.dto.DictCategoryDTO;
import com.supplychain.module.dict.dto.DictItemDTO;
import com.supplychain.module.dict.vo.DictCategorySaveVO;
import com.supplychain.module.dict.vo.DictItemSaveVO;

import java.util.List;
import java.util.Map;

/**
 * 数据字典 Service 接口
 *
 * @author supply-chain
 * @since 2026-05-20
 */
public interface DictService {

    /**
     * 获取所有字典分类
     */
    List<DictCategoryDTO> getCategories();

    /**
     * 获取所有字典项（Map：categoryCode -> items)
     */
    Map<String, List<DictItemDTO>> getAllItems();

    /**
     * 根据分类编码获取字典项
     */
    List<DictItemDTO> getItems(String categoryCode);

    /**
     * 新增字典分类
     */
    void saveCategory(DictCategorySaveVO vo);

    /**
     * 更新字典分类
     */
    void updateCategory(Long id, DictCategorySaveVO vo);

    /**
     * 删除字典分类
     */
    void deleteCategory(Long id);

    /**
     * 新增字典项
     */
    void saveItem(DictItemSaveVO vo);

    /**
     * 更新字典项
     */
    void updateItem(Long id, DictItemSaveVO vo);

    /**
     * 删除字典项
     */
    void deleteItem(Long id);
}
