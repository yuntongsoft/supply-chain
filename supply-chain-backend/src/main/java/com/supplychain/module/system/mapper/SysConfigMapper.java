package com.supplychain.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.system.entity.SysConfig;
import org.apache.ibatis.annotations.Mapper;

/**
 * 系统参数配置 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-05-21
 */
@Mapper
public interface SysConfigMapper extends BaseMapper<SysConfig> {
}
