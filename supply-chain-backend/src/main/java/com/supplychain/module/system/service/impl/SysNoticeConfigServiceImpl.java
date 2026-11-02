package com.supplychain.module.system.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.system.entity.SysNoticeConfig;
import com.supplychain.module.system.mapper.SysNoticeConfigMapper;
import com.supplychain.module.system.service.SysNoticeConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 消息通知配置 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysNoticeConfigServiceImpl implements SysNoticeConfigService {

    /** 通知配置 Mapper，操作 sys_notice_config 表 */
    private final SysNoticeConfigMapper sysNoticeConfigMapper;

    /**
     * 分页查询通知配置，可按通知类型过滤，关键字匹配通知名称或编码
     *
     * @param param 分页参数
     * @param noticeType 通知类型：business、warning、system，为空不过滤
     * @param keyword 关键字，模糊匹配通知名称与编码
     * @return 配置分页结果，按创建时间倒序
     */
    @Override
    public PageResult<SysNoticeConfig> page(PageParam param, String noticeType, String keyword) {
        Page<SysNoticeConfig> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<SysNoticeConfig> wrapper = new LambdaQueryWrapper<SysNoticeConfig>()
                .eq(StrUtil.isNotBlank(noticeType), SysNoticeConfig::getNoticeType, noticeType)
                .and(StrUtil.isNotBlank(keyword), w -> w
                        .like(SysNoticeConfig::getNoticeName, keyword)
                        .or()
                        .like(SysNoticeConfig::getNoticeCode, keyword))
                .orderByDesc(SysNoticeConfig::getCreateTime);
        Page<SysNoticeConfig> result = sysNoticeConfigMapper.selectPage(page, wrapper);
        return PageResult.of(result.getRecords(), result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 查询全部启用的通知配置，按通知类型、ID 升序
     *
     * @return 启用的配置列表
     */
    @Override
    public List<SysNoticeConfig> listAll() {
        // MyBatis-Plus 自动添加 WHERE deleted = 0，无需手动指定
        return sysNoticeConfigMapper.selectList(
                new LambdaQueryWrapper<SysNoticeConfig>()
                        .eq(SysNoticeConfig::getStatus, StatusEnum.CommontStatus.ENABLED.getValue())
                        .orderByAsc(SysNoticeConfig::getNoticeType)
                        .orderByAsc(SysNoticeConfig::getId)
        );
    }

    /**
     * 按ID查询通知配置，不存在时返回 null
     *
     * @param id 配置ID
     * @return 通知配置
     */
    @Override
    public SysNoticeConfig getById(Long id) {
        return sysNoticeConfigMapper.selectById(id);
    }

    /**
     * 新增通知配置，状态与三个渠道开关未指定时默认开启
     *
     * @param config 通知配置
     */
    @Override
    public void save(SysNoticeConfig config) {
        if (config.getStatus() == null) {
            config.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
        }
        if (config.getSmsEnabled() == null) {
            config.setSmsEnabled(StatusEnum.CommontStatus.ENABLED.getValue());
        }
        if (config.getSysEnabled() == null) {
            config.setSysEnabled(StatusEnum.CommontStatus.ENABLED.getValue());
        }
        if (config.getEmailEnabled() == null) {
            config.setEmailEnabled(StatusEnum.CommontStatus.ENABLED.getValue());
        }
        // MyBatis-Plus 自动设置 deleted = 0，无需手动指定
        sysNoticeConfigMapper.insert(config);
        log.info("新增消息通知配置: {}", config.getNoticeName());
    }

    /**
     * 更新通知配置，仅覆盖传入的非空字段
     *
     * @param config 通知配置，需携带ID
     */
    @Override
    public void update(SysNoticeConfig config) {
        sysNoticeConfigMapper.updateById(config);
        log.info("更新消息通知配置: {}", config.getNoticeName());
    }

    /**
     * 按ID删除通知配置（逻辑删除）
     *
     * @param id 配置ID
     */
    @Override
    public void delete(Long id) {
        // MyBatis-Plus 自动执行逻辑删除：UPDATE SET deleted = 1 WHERE id = ?
        sysNoticeConfigMapper.deleteById(id);
        log.info("删除消息通知配置ID: {}", id);
    }

    /**
     * 单独开关某个推送渠道，channel 取值 sms、sys、email，非法渠道抛出异常
     *
     * @param id 配置ID
     * @param channel 渠道标识：sms 短信、sys 站内信、email 邮件
     * @param enabled 目标开关值：0 关闭、1 开启
     */
    @Override
    public void toggleChannel(Long id, String channel, String enabled) {
        SysNoticeConfig config = sysNoticeConfigMapper.selectById(id);
        if (config == null) {
            throw new BusinessException("配置不存在");
        }
        SysNoticeConfig update = new SysNoticeConfig();
        update.setId(id);
        switch (channel) {
            case "sms" -> update.setSmsEnabled(enabled);
            case "sys" -> update.setSysEnabled(enabled);
            case "email" -> update.setEmailEnabled(enabled);
            default -> throw new BusinessException("无效的渠道");
        }
        sysNoticeConfigMapper.updateById(update);
        log.info("切换消息通知渠道: id={}, channel={}, enabled={}", id, channel, enabled);
    }

    /**
     * 在启用与禁用之间切换配置状态，配置不存在时抛出异常
     *
     * @param id 配置ID
     */
    @Override
    public void toggleStatus(Long id) {
        SysNoticeConfig config = sysNoticeConfigMapper.selectById(id);
        if (config == null) {
            throw new BusinessException("配置不存在");
        }
        SysNoticeConfig update = new SysNoticeConfig();
        update.setId(id);
        update.setStatus(StatusEnum.CommontStatus.ENABLED.getValue().equals(config.getStatus()) ? StatusEnum.CommontStatus.DISABLED.getValue() : StatusEnum.CommontStatus.ENABLED.getValue());
        sysNoticeConfigMapper.updateById(update);
        log.info("切换消息通知配置状态: id={}, newStatus={}", id, update.getStatus());
    }
}
