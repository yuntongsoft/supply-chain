package com.supplychain.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.system.entity.SysNotification;
import org.apache.ibatis.annotations.Mapper;

/**
 * 系统通知 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-05-25
 */
@Mapper
public interface SysNotificationMapper extends BaseMapper<SysNotification> {
}
