package com.supplychain.module.system.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.ai.AiCredentialCipher;
import com.supplychain.common.ai.AiEndpoint;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiFailureText;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiModelResolver;
import com.supplychain.common.ai.AiProbeResult;
import com.supplychain.common.ai.AiUrlSupport;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.system.dto.AiModelDTO;
import com.supplychain.module.system.entity.AiModel;
import com.supplychain.module.system.mapper.AiModelMapper;
import com.supplychain.module.system.service.AiModelService;
import com.supplychain.module.system.vo.AiModelSaveVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * AI 模型注册表实现。三条硬口径：密钥只写不回显、启用以连通测试通过为前提、
 * 连接信息一改就把测试结论清零并停用——留着旧的「通过」等于让线上跑着一个没人测过的地址。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiModelServiceImpl implements AiModelService {

    private static final String ENABLED = "0";
    private static final String DISABLED = "1";
    private static final int TEST_UNTESTED = 0;
    private static final int TEST_PASSED = 1;
    private static final int TEST_FAILED = 2;
    private static final int LAST_TEST_MSG_MAX = 500;
    private static final Set<String> CAPABILITIES = Set.of("chat", "vision");

    private final AiModelMapper aiModelMapper;
    private final AiCredentialCipher credentialCipher;
    private final AiModelResolver modelResolver;
    private final AiGateway aiGateway;
    private final AiFailureText failureText;

    @Override
    public PageResult<AiModelDTO> page(PageParam param, String keyword, String status, Integer endpointType) {
        Page<AiModel> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<AiModel> wrapper = new LambdaQueryWrapper<AiModel>()
                .eq(StrUtil.isNotBlank(status), AiModel::getStatus, status)
                .eq(endpointType != null, AiModel::getEndpointType, endpointType)
                .and(StrUtil.isNotBlank(keyword), w -> w
                        .like(AiModel::getModelName, keyword)
                        .or()
                        .like(AiModel::getModelId, keyword))
                .orderByDesc(AiModel::getIsDefault)
                .orderByAsc(AiModel::getPriority)
                .orderByDesc(AiModel::getId);
        Page<AiModel> result = aiModelMapper.selectPage(page, wrapper);
        List<AiModelDTO> records = result.getRecords().stream().map(this::toDTO).collect(Collectors.toList());
        return PageResult.of(records, result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public Long save(AiModelSaveVO vo) {
        AiModel entity = new AiModel();
        entity.setModelName(vo.getModelName().trim());
        entity.setProvider(StrUtil.isBlank(vo.getProvider()) ? "openaiCompatible" : vo.getProvider().trim());
        entity.setEndpointType(vo.getEndpointType());
        entity.setBaseUrl(AiUrlSupport.normalizeBaseUrl(vo.getBaseUrl(), vo.getEndpointType()));
        entity.setModelId(vo.getModelId().trim());
        entity.setCapability(normalizeCapability(vo.getCapability()));
        entity.setSupportsJsonMode(Integer.valueOf(1).equals(vo.getSupportsJsonMode()) ? 1 : 0);
        // 新增一律 S1 起：放开到 S2 要让价格与成本出境，必须是连通之后另一次显式编辑
        entity.setSensitivityLevel(1);
        entity.setMaxTokens(vo.getMaxTokens());
        entity.setTimeoutMs(vo.getTimeoutMs() == null ? 0 : vo.getTimeoutMs());
        entity.setTemperature(vo.getTemperature());
        entity.setPriority(vo.getPriority() == null ? 100 : vo.getPriority());
        entity.setStatus(DISABLED);
        entity.setIsDefault(0);
        entity.setLastTestStatus(TEST_UNTESTED);
        entity.setRemark(vo.getRemark());
        entity.setApiKeyCipher(encryptIfPresent(vo.getApiKey()));
        aiModelMapper.insert(entity);
        log.info("[AI模型] 新增: id={}, name={}, endpointType={}", entity.getId(), entity.getModelName(),
                entity.getEndpointType());
        return entity.getId();
    }

    @Override
    public void update(AiModelSaveVO vo) {
        AiModel existing = require(vo.getId());
        String baseUrl = AiUrlSupport.normalizeBaseUrl(vo.getBaseUrl(), vo.getEndpointType());
        String newCipher = StrUtil.isBlank(vo.getApiKey()) ? null : encryptRequired(vo.getApiKey());
        boolean connectionChanged = !Objects.equals(existing.getBaseUrl(), baseUrl)
                || !Objects.equals(existing.getModelId(), vo.getModelId())
                || newCipher != null;

        Integer sensitivity = vo.getSensitivityLevel() == null ? existing.getSensitivityLevel() : vo.getSensitivityLevel();
        String status = StrUtil.isBlank(vo.getStatus()) ? existing.getStatus() : vo.getStatus();
        if (connectionChanged) {
            // 已启用的模型改了地址或密钥：那份「通过」已经不代表当前配置，直接停用等重测，
            // 列表上「未测试 + 停用」就是提示，不需要再让管理员先手动停用一次
            status = DISABLED;
        } else if (ENABLED.equals(status) && !Integer.valueOf(TEST_PASSED).equals(existing.getLastTestStatus())) {
            throw new BusinessException("该模型未通过连通测试，不能启用");
        }

        LambdaUpdateWrapper<AiModel> update = new LambdaUpdateWrapper<AiModel>()
                .eq(AiModel::getId, existing.getId())
                .set(AiModel::getModelName, vo.getModelName().trim())
                .set(AiModel::getProvider, StrUtil.isBlank(vo.getProvider()) ? "openaiCompatible" : vo.getProvider().trim())
                .set(AiModel::getEndpointType, vo.getEndpointType())
                .set(AiModel::getBaseUrl, baseUrl)
                .set(AiModel::getModelId, vo.getModelId().trim())
                .set(AiModel::getCapability, normalizeCapability(vo.getCapability()))
                .set(AiModel::getSensitivityLevel, sensitivity)
                .set(AiModel::getMaxTokens, vo.getMaxTokens())
                .set(AiModel::getTimeoutMs, vo.getTimeoutMs() == null ? 0 : vo.getTimeoutMs())
                .set(AiModel::getTemperature, vo.getTemperature())
                .set(AiModel::getPriority, vo.getPriority() == null ? existing.getPriority() : vo.getPriority())
                .set(AiModel::getStatus, status)
                .set(AiModel::getRemark, vo.getRemark());
        if (newCipher != null) {
            update.set(AiModel::getApiKeyCipher, newCipher);
        }
        if (connectionChanged) {
            update.set(AiModel::getLastTestStatus, TEST_UNTESTED)
                    .set(AiModel::getLastTestMsg, "连接信息已变更，请重新测试")
                    // 默认标记与 JSON 能力位都是对旧端点得出的结论，换地址后不能留；
                    // 表单会把旧值一起带上来，所以这里不能认这次请求里的「声明」
                    .set(AiModel::getSupportsJsonMode, 0)
                    .set(AiModel::getIsDefault, 0);
        } else if (vo.getSupportsJsonMode() != null) {
            update.set(AiModel::getSupportsJsonMode, Integer.valueOf(1).equals(vo.getSupportsJsonMode()) ? 1 : 0);
        }
        aiModelMapper.update(null, update);
        log.info("[AI模型] 更新: id={}, 连接信息变更={}", existing.getId(), connectionChanged);
    }

    @Override
    public void delete(Long id) {
        require(id);
        aiModelMapper.deleteById(id);
        log.info("[AI模型] 删除: id={}", id);
    }

    @Override
    public void changeStatus(Long id, String status) {
        AiModel existing = require(id);
        if (!ENABLED.equals(status) && !DISABLED.equals(status)) {
            throw new BusinessException("状态只能是 0-启用 或 1-停用");
        }
        if (ENABLED.equals(status)) {
            if (!Integer.valueOf(TEST_PASSED).equals(existing.getLastTestStatus())) {
                throw new BusinessException("该模型未通过连通测试，不能启用");
            }
            // 本地/内网可以不设密钥，云端缺密钥启用后每次调用都会失败
            if (!Integer.valueOf(AiUrlSupport.ENDPOINT_LOCAL).equals(existing.getEndpointType())
                    && StrUtil.isBlank(existing.getApiKeyCipher())) {
                throw new BusinessException("云端模型未配置密钥，不能启用");
            }
        }
        LambdaUpdateWrapper<AiModel> patch = new LambdaUpdateWrapper<AiModel>()
                .eq(AiModel::getId, id)
                .set(AiModel::getStatus, status);
        if (DISABLED.equals(status) && Integer.valueOf(1).equals(existing.getIsDefault())) {
            // 停用的模型不能继续挂着默认标记：它不参与选模，摘要却会指向这一行
            patch.set(AiModel::getIsDefault, 0);
        }
        aiModelMapper.update(null, patch);
        log.info("[AI模型] 状态变更: id={}, status={}", id, status);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void setDefault(Long id) {
        AiModel model = require(id);
        if (!ENABLED.equals(model.getStatus())) {
            throw new BusinessException("请先启用该模型再设为默认");
        }
        Set<String> capability = splitCapability(model.getCapability());
        List<AiModel> others = aiModelMapper.selectList(new LambdaQueryWrapper<AiModel>()
                .eq(AiModel::getIsDefault, 1)
                .ne(AiModel::getId, id));
        // 文本与视觉各只有一个默认：只清与本模型能力位相交的那些，否则设一个视觉模型会把文本默认一起清掉
        for (AiModel other : others) {
            if (capability.stream().noneMatch(splitCapability(other.getCapability())::contains)) {
                continue;
            }
            aiModelMapper.update(null, new LambdaUpdateWrapper<AiModel>()
                    .eq(AiModel::getId, other.getId())
                    .set(AiModel::getIsDefault, 0));
            log.info("[AI模型] 取消默认: id={}, name={}", other.getId(), other.getModelName());
        }
        aiModelMapper.update(null, new LambdaUpdateWrapper<AiModel>()
                .eq(AiModel::getId, id)
                .set(AiModel::getIsDefault, 1));
    }

    @Override
    public AiModelDTO test(Long id) {
        AiModel model = require(id);
        AiProbeResult result = probe(model);
        LocalDateTime now = LocalDateTime.now();
        LambdaUpdateWrapper<AiModel> update = new LambdaUpdateWrapper<AiModel>()
                .eq(AiModel::getId, id)
                .set(AiModel::getLastTestStatus, result.success() ? TEST_PASSED : TEST_FAILED)
                .set(AiModel::getLastTestTime, now)
                .set(AiModel::getLastTestMsg, testMsg(result, model));
        if (result.supportsJsonMode() != null) {
            update.set(AiModel::getSupportsJsonMode, result.supportsJsonMode() ? 1 : 0);
        }
        aiModelMapper.update(null, update);
        return toDTO(require(id));
    }

    /**
     * 口令缺失时所有密文都解成空串，此时按探针回「密钥无效」会把人引去重抄密钥，
     * 所以要先把这条单独拦出来。
     */
    private AiProbeResult probe(AiModel model) {
        if (StrUtil.isNotBlank(model.getApiKeyCipher()) && !credentialCipher.isAvailable()) {
            return AiProbeResult.fail(AiErrorCode.CREDENTIAL_ERROR,
                    "模型密钥无法解密：请检查环境变量 AI_CREDENTIAL_KEY 是否缺失或已变更", 0);
        }
        AiEndpoint endpoint = modelResolver.resolveById(model.getId());
        if (endpoint == null) {
            throw new BusinessException("模型不存在或已被删除");
        }
        return aiGateway.probe(endpoint);
    }

    private String testMsg(AiProbeResult result, AiModel model) {
        StringBuilder text = new StringBuilder();
        text.append(result.success() ? "连通正常" : StrUtil.blankToDefault(result.message(), "连通失败"));
        text.append("，耗时 ").append(result.durationMs()).append("ms");
        if (result.success()) {
            // 三态都要说出口：探不出来的时候库里留的是旧值，只写「连通正常」等于让管理员以为已经确认过
            if (Boolean.TRUE.equals(result.supportsJsonMode())) {
                text.append("，支持 JSON 输出");
            } else if (Boolean.FALSE.equals(result.supportsJsonMode())) {
                text.append("，不支持 JSON 输出");
            } else {
                text.append("，JSON 输出未探明（探测请求超时或回复不是完整 JSON 对象），可在编辑里显式声明");
            }
        }
        // 与 ai_task_log 同一套加工顺序与同一个方法：先替换明文密钥 → 再脱敏 → 最后按列宽截断
        return failureText.finish(text.toString(), credentialCipher.decrypt(model.getApiKeyCipher()), LAST_TEST_MSG_MAX);
    }

    private AiModel require(Long id) {
        AiModel model = id == null ? null : aiModelMapper.selectById(id);
        if (model == null) {
            throw new BusinessException("AI 模型不存在");
        }
        return model;
    }

    private String encryptIfPresent(String apiKey) {
        return StrUtil.isBlank(apiKey) ? null : encryptRequired(apiKey);
    }

    private String encryptRequired(String apiKey) {
        if (!credentialCipher.isAvailable()) {
            throw new BusinessException("未配置模型密钥口令，请设置环境变量 AI_CREDENTIAL_KEY（至少 32 字节）后再保存");
        }
        return credentialCipher.encrypt(apiKey.trim());
    }

    private String normalizeCapability(String capability) {
        Set<String> set = splitCapability(capability);
        if (set.isEmpty()) {
            return "chat";
        }
        return String.join(",", set);
    }

    private Set<String> splitCapability(String capability) {
        if (StrUtil.isBlank(capability)) {
            return new LinkedHashSet<>(List.of("chat"));
        }
        Set<String> set = Arrays.stream(capability.split(","))
                .map(String::trim)
                .filter(item -> !item.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (!CAPABILITIES.containsAll(set)) {
            throw new BusinessException("能力位只能是 chat 或 vision");
        }
        return set;
    }

    private AiModelDTO toDTO(AiModel model) {
        AiModelDTO dto = BeanUtil.copyProperties(model, AiModelDTO.class);
        boolean configured = StrUtil.isNotBlank(model.getApiKeyCipher());
        dto.setHasApiKey(configured);
        dto.setApiKeyMask(configured ? "********" : null);
        return dto;
    }
}
