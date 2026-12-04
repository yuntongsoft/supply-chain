package com.supplychain.module.system.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.ai.AiSwitchGuard;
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

import java.util.Set;
import java.util.stream.Collectors;

/**
 * 系统参数配置 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysConfigServiceImpl implements SysConfigService {

    private static final String AI_ON = "1";
    private static final String AI_OFF = "0";

    /** 系统参数 Mapper，操作 sys_config 表 */
    private final SysConfigMapper sysConfigMapper;

    /** AI 开关键名的取值约束以读取方为准，避免两处口径漂移 */
    private final AiSwitchGuard aiSwitchGuard;

    /**
     * 分页查询系统参数，支持按参数分组、状态精确过滤，关键字匹配参数名称或参数键
     *
     * @param param 分页参数
     * @param configGroup 参数分组，为空不过滤
     * @param keyword 关键字，模糊匹配参数名称与参数键
     * @param status 状态，0 启用、1 禁用，为空不过滤
     * @return 参数分页结果，按创建时间倒序
     */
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

    /**
     * 按主键查询参数，不存在时抛出业务异常
     *
     * @param id 参数ID
     * @return 参数详情
     */
    @Override
    public SysConfigDTO getById(Long id) {
        SysConfig config = sysConfigMapper.selectById(id);
        if (config == null) {
            throw new BusinessException("参数不存在");
        }
        return BeanUtil.copyProperties(config, SysConfigDTO.class);
    }

    /**
     * 按参数键（configKey）查询参数，供业务代码读取配置值，不存在时抛出业务异常
     *
     * @param code 参数键
     * @return 参数详情
     */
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

    /**
     * 新增参数，先校验参数键唯一，未指定状态时默认启用
     *
     * @param config 新增参数请求对象
     */
    @Override
    public void save(SysConfigAddVO config) {
        // 检查 config_key 是否已存在
        Long count = sysConfigMapper.selectCount(new LambdaQueryWrapper<SysConfig>()
                .eq(SysConfig::getConfigKey, config.getConfigKey()));
        if (count > 0) {
            throw new BusinessException("参数键名已存在");
        }
        validateAiKey(config.getConfigKey(), config.getConfigValue());

        if (config.getStatus() == null) {
            config.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
        }
        sysConfigMapper.insert(BeanUtil.copyProperties(config, SysConfig.class));
        log.info("新增系统参数: {}", config.getConfigKey());
    }

    /**
     * 更新参数，先确认参数存在再整条更新
     *
     * @param config 更新参数请求对象，需携带参数ID
     */
    @Override
    public void update(SysConfigUpdateVO config) {
        SysConfig existing = sysConfigMapper.selectById(config.getId());
        if (existing == null) {
            throw new BusinessException("系统参数不存在");
        }
        String key = StrUtil.isBlank(config.getConfigKey()) ? existing.getConfigKey() : config.getConfigKey();
        String value = config.getConfigValue() == null ? existing.getConfigValue() : config.getConfigValue();
        validateAiKey(key, value);
        sysConfigMapper.updateById(BeanUtil.copyProperties(config, SysConfig.class));
        log.info("更新系统参数: {}", config.getConfigKey());
    }

    /**
     * AI 两个键的取值约束。判定侧只认 '1' 与登记过的环节编码，写入时放开格式
     * 就会造出「管理员以为开了、实际按未启用判」的死配置，因此在此拦下。
     */
    private void validateAiKey(String configKey, String configValue) {
        if (AiSwitchGuard.KEY_GLOBAL.equals(configKey)) {
            if (!AI_ON.equals(configValue) && !AI_OFF.equals(configValue)) {
                throw new BusinessException("AI 总开关取值只能是 0（关闭）或 1（开启）");
            }
            return;
        }
        if (AiSwitchGuard.KEY_LLM_DISABLED.equals(configKey)) {
            Set<String> illegal = aiSwitchGuard.unknownOrRuleOnlyTasks(configValue);
            if (!illegal.isEmpty()) {
                throw new BusinessException("环节级收紧只能填写会调用模型的环节，以下不合法："
                        + String.join("、", illegal));
            }
        }
    }

    /**
     * 按ID删除参数（逻辑删除）
     *
     * @param id 参数ID
     */
    @Override
    public void delete(Long id) {
        sysConfigMapper.deleteById(id);
        log.info("删除系统参数ID: {}", id);
    }
}
