package com.supplychain.module.system.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.system.dto.SysConfigDTO;
import com.supplychain.module.system.entity.SysConfig;
import com.supplychain.module.system.mapper.SysConfigMapper;
import com.supplychain.module.system.service.SysConfigService;
import com.supplychain.module.system.vo.SysConfigAddVO;
import com.supplychain.module.system.vo.SysConfigUpdateVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.stream.Collectors;

/**
 * 系统参数配置 Service 实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysConfigServiceImpl implements SysConfigService {

    private final SysConfigMapper sysConfigMapper;

    @Override
    public PageResult<SysConfigDTO> page(PageParam param, String configGroup, String keyword,String status) {
        Page<SysConfig> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<SysConfig> wrapper = new LambdaQueryWrapper<SysConfig>()
                .eq(StrUtil.isNotBlank(configGroup), SysConfig::getConfigGroup, configGroup)
                .eq(StrUtil.isNotBlank(status), SysConfig::getStatus, status)
                .and(StrUtil.isNotBlank(keyword), w -> w
                        .like(SysConfig::getConfigName, keyword)
                        .or()
                        .like(SysConfig::getConfigKey, keyword))
                .orderByDesc(SysConfig::getCreateTime);
        Page<SysConfig> result = sysConfigMapper.selectPage(page, wrapper);
        return PageResult.of(result.getRecords().stream().map(config->{return BeanUtil.copyProperties(config, SysConfigDTO.class);}).collect(Collectors.toList()), result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public SysConfigDTO getById(Long id) {
        SysConfig config = sysConfigMapper.selectById(id);
        if (config == null) {
            throw new BusinessException("参数不存在");
        }
        return BeanUtil.copyProperties(config, SysConfigDTO.class);
    }

    @Override
    public SysConfigDTO getByCode(String code) {
        SysConfig config = sysConfigMapper.selectOne(
                new LambdaQueryWrapper<SysConfig>()
                        .eq(SysConfig::getConfigKey, code));
        if (config == null) {
            throw new BusinessException("参数不存在");
        }
        return BeanUtil.copyProperties(config, SysConfigDTO.class);
    }

    @Override
    public void save(SysConfigAddVO config) {
        // 检查 config_key 是否已存在
        Long count = sysConfigMapper.selectCount(new LambdaQueryWrapper<SysConfig>()
                .eq(SysConfig::getConfigKey, config.getConfigKey()));
        if (count > 0) {
            throw new BusinessException("参数键名已存在");
        }
        
        if (config.getStatus() == null) {
            config.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
        }
        sysConfigMapper.insert(BeanUtil.copyProperties(config, SysConfig.class));
        log.info("新增系统参数: {}", config.getConfigKey());
    }

    @Override
    public void update(SysConfigUpdateVO config) {
        SysConfig existing = sysConfigMapper.selectById(config.getId());
        if (existing == null) {
            throw new BusinessException("系统参数不存在");
        }
        sysConfigMapper.updateById(BeanUtil.copyProperties(config, SysConfig.class));
        log.info("更新系统参数: {}", config.getConfigKey());
    }

    @Override
    public void delete(Long id) {
        sysConfigMapper.deleteById(id);
        log.info("删除系统参数ID: {}", id);
    }
}
