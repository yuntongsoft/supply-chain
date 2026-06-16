package com.supplychain.module.system.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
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
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysNoticeConfigServiceImpl implements SysNoticeConfigService {

    private final SysNoticeConfigMapper sysNoticeConfigMapper;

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

    @Override
    public SysNoticeConfig getById(Long id) {
        return sysNoticeConfigMapper.selectById(id);
    }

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

    @Override
    public void update(SysNoticeConfig config) {
        sysNoticeConfigMapper.updateById(config);
        log.info("更新消息通知配置: {}", config.getNoticeName());
    }

    @Override
    public void delete(Long id) {
        // MyBatis-Plus 自动执行逻辑删除：UPDATE SET deleted = 1 WHERE id = ?
        sysNoticeConfigMapper.deleteById(id);
        log.info("删除消息通知配置ID: {}", id);
    }

    @Override
    public void toggleChannel(Long id, String channel, String enabled) {
        SysNoticeConfig config = sysNoticeConfigMapper.selectById(id);
        if (config == null) {
            throw new RuntimeException("配置不存在");
        }
        SysNoticeConfig update = new SysNoticeConfig();
        update.setId(id);
        switch (channel) {
            case "sms" -> update.setSmsEnabled(enabled);
            case "sys" -> update.setSysEnabled(enabled);
            case "email" -> update.setEmailEnabled(enabled);
            default -> throw new RuntimeException("无效的渠道");
        }
        sysNoticeConfigMapper.updateById(update);
        log.info("切换消息通知渠道: id={}, channel={}, enabled={}", id, channel, enabled);
    }

    @Override
    public void toggleStatus(Long id) {
        SysNoticeConfig config = sysNoticeConfigMapper.selectById(id);
        if (config == null) {
            throw new RuntimeException("配置不存在");
        }
        SysNoticeConfig update = new SysNoticeConfig();
        update.setId(id);
        update.setStatus(StatusEnum.CommontStatus.ENABLED.getValue().equals(config.getStatus()) ? StatusEnum.CommontStatus.DISABLED.getValue() : StatusEnum.CommontStatus.ENABLED.getValue());
        sysNoticeConfigMapper.updateById(update);
        log.info("切换消息通知配置状态: id={}, newStatus={}", id, update.getStatus());
    }
}
