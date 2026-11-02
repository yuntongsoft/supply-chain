package com.supplychain.module.system.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.system.entity.SysNoticeConfig;

/**
 * 消息通知配置 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-05
 */
public interface SysNoticeConfigService {

    /**
     * 分页查询配置列表
     */
    PageResult<SysNoticeConfig> page(PageParam param, String noticeType, String keyword);

    /**
     * 获取所有配置
     */
    java.util.List<SysNoticeConfig> listAll();

    /**
     * 根据ID获取配置
     */
    SysNoticeConfig getById(Long id);

    /**
     * 新增配置
     */
    void save(SysNoticeConfig config);

    /**
     * 更新配置
     */
    void update(SysNoticeConfig config);

    /**
     * 删除配置
     */
    void delete(Long id);

    /**
     * 切换通知渠道状态
     */
    void toggleChannel(Long id, String channel, String enabled);

    /**
     * 切换状态
     */
    void toggleStatus(Long id);
}
