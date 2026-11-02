package com.supplychain.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.system.entity.SysLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 系统日志 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-05-27
 */
@Mapper
public interface SysLogMapper extends BaseMapper<SysLog> {
}
