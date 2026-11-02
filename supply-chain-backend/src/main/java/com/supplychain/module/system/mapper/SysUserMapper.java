package com.supplychain.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.system.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;

/**
 * 系统用户 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-05-22
 */
@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {
}
