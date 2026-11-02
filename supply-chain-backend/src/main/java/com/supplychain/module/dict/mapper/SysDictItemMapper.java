package com.supplychain.module.dict.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.dict.entity.SysDictItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 数据字典项 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-05-13
 */
@Mapper
public interface SysDictItemMapper extends BaseMapper<SysDictItem> {
}
