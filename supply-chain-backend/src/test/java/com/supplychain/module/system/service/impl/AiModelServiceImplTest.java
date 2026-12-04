package com.supplychain.module.system.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supplychain.common.ai.AiCredentialCipher;
import com.supplychain.common.ai.AiEndpoint;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiFailureText;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiModelResolver;
import com.supplychain.common.ai.AiProbeResult;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.system.dto.AiModelDTO;
import com.supplychain.module.system.entity.AiModel;
import com.supplychain.module.system.mapper.AiModelMapper;
import com.supplychain.module.system.vo.AiModelSaveVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 模型注册表的三条硬口径：密钥只写不回显、启用以连通测试为前提、改连接信息就把测试结论清零。
 * 断言直接落在 UPDATE 的 SET 片段上，因为这几列都要能被写回空值，不能指望 updateById。
 *
 * @author supply-chain
 * @since 2026-12-04
 */
@ExtendWith(MockitoExtension.class)
class AiModelServiceImplTest {

    /** SET 片段形如 status=#{ew.paramNameValuePairs.MPGENVAL3}，带类型修饰时也要能解析 */
    private static final Pattern SET_ENTRY =
            Pattern.compile("(\\w+)=#\\{ew\\.paramNameValuePairs\\.(\\w+)[^}]*}");

    private static final String CIPHER = "v1:a8f3c90d1b2e";
    private static final String PLAIN_KEY = "sk-live-abcdef123456";
    /** 与 ai_model.last_test_msg 的列宽一致，结论串按它截断 */
    private static final int LAST_TEST_MSG_MAX = 500;
    /** 截断前没过脱敏，就会在列宽边界上留下这种能读的半截号码 */
    private static final Pattern LONG_DIGIT_RUN = Pattern.compile("\\d{7,}");

    @Mock
    private AiModelMapper aiModelMapper;
    @Mock
    private AiCredentialCipher credentialCipher;
    @Mock
    private AiModelResolver modelResolver;
    @Mock
    private AiGateway aiGateway;

    private AiModelServiceImpl service;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, AiModel.class));
    }

    @BeforeEach
    void setUp() {
        service = new AiModelServiceImpl(aiModelMapper, credentialCipher, modelResolver, aiGateway,
                new AiFailureText(new ObjectMapper()));
    }

    @Test
    void saveMustRegisterDisabledUntestedAndNeverStorePlaintextKey() {
        AiModelSaveVO vo = newSaveVO();
        vo.setBaseUrl("https://api.vendor.com/v1/chat/completions/");
        vo.setCapability("vision,chat");
        vo.setApiKey(PLAIN_KEY);
        when(credentialCipher.isAvailable()).thenReturn(true);
        when(credentialCipher.encrypt(PLAIN_KEY)).thenReturn(CIPHER);
        when(aiModelMapper.insert(any(AiModel.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, AiModel.class).setId(11L);
            return 1;
        });

        assertEquals(11L, service.save(vo).longValue());

        ArgumentCaptor<AiModel> captor = ArgumentCaptor.forClass(AiModel.class);
        verify(aiModelMapper).insert(captor.capture());
        AiModel stored = captor.getValue();
        assertEquals("https://api.vendor.com/v1", stored.getBaseUrl());
        assertEquals("1", stored.getStatus());
        assertEquals(Integer.valueOf(0), stored.getIsDefault());
        assertEquals(Integer.valueOf(0), stored.getLastTestStatus());
        // 放开到 S2 要让价格与成本出境，必须是连通之后另一次显式编辑
        assertEquals(Integer.valueOf(1), stored.getSensitivityLevel());
        assertEquals("openaiCompatible", stored.getProvider());
        assertEquals(Integer.valueOf(100), stored.getPriority());
        assertTrue(stored.getCapability().contains("vision"));
        assertTrue(stored.getCapability().contains("chat"));
        assertEquals(CIPHER, stored.getApiKeyCipher());
    }

    @Test
    void saveWithKeyMustFailLoudlyWhenCipherKeyMissing() {
        AiModelSaveVO vo = newSaveVO();
        vo.setApiKey(PLAIN_KEY);
        when(credentialCipher.isAvailable()).thenReturn(false);

        BusinessException error = assertThrows(BusinessException.class, () -> service.save(vo));

        assertTrue(error.getMessage().contains("AI_CREDENTIAL_KEY"));
        verify(aiModelMapper, never()).insert(any(AiModel.class));
    }

    @Test
    void localEndpointSaveWithoutKeyMustStaySaveable() {
        AiModelSaveVO vo = newSaveVO();
        vo.setEndpointType(0);
        vo.setBaseUrl("http://127.0.0.1:11434/v1");
        when(aiModelMapper.insert(any(AiModel.class))).thenReturn(1);

        service.save(vo);

        ArgumentCaptor<AiModel> captor = ArgumentCaptor.forClass(AiModel.class);
        verify(aiModelMapper).insert(captor.capture());
        assertEquals("http://127.0.0.1:11434/v1", captor.getValue().getBaseUrl());
        assertNull(captor.getValue().getApiKeyCipher());
    }

    @Test
    void changedConnectionMustDisableModelAndVoidTestConclusion() {
        AiModel existing = storedModel();
        existing.setStatus("0");
        existing.setLastTestStatus(1);
        existing.setSupportsJsonMode(1);
        existing.setIsDefault(1);
        when(aiModelMapper.selectById(1L)).thenReturn(existing);
        AiModelSaveVO vo = newSaveVO();
        vo.setId(1L);
        vo.setBaseUrl("https://api.vendor.com/v1");
        // 表单会把上一行的能力位一起带上来，换端点时这种「带过来的声明」不能当成对新端点的确认
        vo.setSupportsJsonMode(1);

        service.update(vo);

        Map<String, Object> sets = setValues(capturedUpdate());
        assertEquals("1", sets.get("status"));
        assertEquals(Integer.valueOf(0), sets.get("last_test_status"));
        assertEquals("连接信息已变更，请重新测试", sets.get("last_test_msg"));
        assertEquals(Integer.valueOf(0), sets.get("supports_json_mode"));
        assertEquals(Integer.valueOf(0), sets.get("is_default"));
        assertFalse(sets.containsKey("api_key_cipher"), "未填密钥表示保持原密文，不能把列写空");
    }

    @Test
    void updateWithoutConnectionChangeMustKeepConclusionAndAllowEnable() {
        AiModel existing = storedModel();
        existing.setBaseUrl("https://api.vendor.com/v1");
        existing.setLastTestStatus(1);
        when(aiModelMapper.selectById(1L)).thenReturn(existing);
        AiModelSaveVO vo = newSaveVO();
        vo.setId(1L);
        vo.setBaseUrl("https://api.vendor.com/v1/");
        vo.setSensitivityLevel(2);
        vo.setStatus("0");

        service.update(vo);

        Map<String, Object> sets = setValues(capturedUpdate());
        assertEquals("0", sets.get("status"));
        assertEquals(Integer.valueOf(2), sets.get("sensitivity_level"));
        assertFalse(sets.containsKey("last_test_status"));
        assertFalse(sets.containsKey("supports_json_mode"));
        assertFalse(sets.containsKey("is_default"));
    }

    /** 探测探不出来的端点要能人工声明，否则这一位永远打不开 */
    @Test
    void explicitJsonDeclarationMustBeWrittenWhenConnectionUnchanged() {
        AiModel existing = storedModel();
        existing.setBaseUrl("https://api.vendor.com/v1");
        existing.setLastTestStatus(1);
        when(aiModelMapper.selectById(1L)).thenReturn(existing);
        AiModelSaveVO vo = newSaveVO();
        vo.setId(1L);
        vo.setBaseUrl("https://api.vendor.com/v1");
        vo.setSupportsJsonMode(1);

        service.update(vo);

        assertEquals(Integer.valueOf(1), setValues(capturedUpdate()).get("supports_json_mode"));
    }

    @Test
    void updateMustRejectEnableBeforePassedTest() {
        AiModel existing = storedModel();
        existing.setBaseUrl("https://api.vendor.com/v1");
        existing.setLastTestStatus(0);
        when(aiModelMapper.selectById(1L)).thenReturn(existing);
        AiModelSaveVO vo = newSaveVO();
        vo.setId(1L);
        vo.setBaseUrl("https://api.vendor.com/v1");
        vo.setStatus("0");

        BusinessException error = assertThrows(BusinessException.class, () -> service.update(vo));

        assertTrue(error.getMessage().contains("连通测试"));
        verify(aiModelMapper, never()).update(isNull(), any());
    }

    @Test
    void changeStatusMustRequirePassedTest() {
        AiModel existing = storedModel();
        existing.setLastTestStatus(2);
        when(aiModelMapper.selectById(1L)).thenReturn(existing);

        BusinessException error = assertThrows(BusinessException.class, () -> service.changeStatus(1L, "0"));

        assertTrue(error.getMessage().contains("连通测试"));
    }

    @Test
    void cloudEnableMustRequireStoredCredential() {
        AiModel existing = storedModel();
        existing.setLastTestStatus(1);
        existing.setApiKeyCipher(null);
        existing.setEndpointType(1);
        when(aiModelMapper.selectById(1L)).thenReturn(existing);

        BusinessException error = assertThrows(BusinessException.class, () -> service.changeStatus(1L, "0"));

        assertTrue(error.getMessage().contains("密钥"));
    }

    @Test
    void disablingDefaultModelMustDropDefaultFlag() {
        AiModel existing = storedModel();
        existing.setIsDefault(1);
        when(aiModelMapper.selectById(1L)).thenReturn(existing);

        service.changeStatus(1L, "1");

        Map<String, Object> sets = setValues(capturedUpdate());
        assertEquals("1", sets.get("status"));
        assertEquals(Integer.valueOf(0), sets.get("is_default"));
    }

    @Test
    void setDefaultMustOnlyClearModelsSharingCapability() {
        AiModel vision = storedModel();
        vision.setCapability("vision");
        vision.setStatus("0");
        when(aiModelMapper.selectById(1L)).thenReturn(vision);
        AiModel chatDefault = storedModel();
        chatDefault.setId(2L);
        chatDefault.setCapability("chat");
        AiModel visionDefault = storedModel();
        visionDefault.setId(3L);
        visionDefault.setCapability("vision,chat");
        when(aiModelMapper.selectList(any())).thenReturn(List.of(chatDefault, visionDefault));

        service.setDefault(1L);

        ArgumentCaptor<LambdaUpdateWrapper<AiModel>> captor = updateWrappers(2);
        List<LambdaUpdateWrapper<AiModel>> wrappers = captor.getAllValues();
        // eq 的条件值是惰性登记的，不先取一次 SQL 片段就看不到 WHERE 里用的是哪一行 ID
        wrappers.get(0).getSqlSegment();
        // 设视觉默认不能顺带清掉文本默认，否则补货与OCR 会同时指向最后一个被设的模型
        assertFalse(wrappers.get(0).getParamNameValuePairs().containsValue(2L));
        assertTrue(wrappers.get(0).getParamNameValuePairs().containsValue(3L));
        assertEquals(Integer.valueOf(0), setValues(wrappers.get(0)).get("is_default"));
        assertEquals(Integer.valueOf(1), setValues(wrappers.get(1)).get("is_default"));
    }

    @Test
    void setDefaultMustRejectDisabledModel() {
        AiModel disabled = storedModel();
        disabled.setStatus("1");
        when(aiModelMapper.selectById(1L)).thenReturn(disabled);

        BusinessException error = assertThrows(BusinessException.class, () -> service.setDefault(1L));

        assertTrue(error.getMessage().contains("启用"));
        verify(aiModelMapper, never()).update(isNull(), any());
    }

    @Test
    void passedProbeMustRecordJsonSupportAndDuration() {
        AiModel model = storedModel();
        AiProbeResult ok = AiProbeResult.ok(1200L, Boolean.TRUE);
        when(aiModelMapper.selectById(1L)).thenReturn(model);
        when(credentialCipher.isAvailable()).thenReturn(true);
        when(modelResolver.resolveById(1L)).thenReturn(endpoint());
        when(aiGateway.probe(any())).thenReturn(ok);

        service.test(1L);

        Map<String, Object> sets = setValues(capturedUpdate());
        assertEquals(Integer.valueOf(1), sets.get("last_test_status"));
        assertEquals(Integer.valueOf(1), sets.get("supports_json_mode"));
        assertTrue(((String) sets.get("last_test_msg")).startsWith("连通正常，耗时 1200ms，支持 JSON 输出"));
        assertInstanceOf(LocalDateTime.class, sets.get("last_test_time"));
    }

    /** 探不出不等于不支持：库里留旧值，结论串必须说明这一位还没确认，否则页面看起来像是已经查过了 */
    @Test
    void unprovenJsonModeMustBeNamedInConclusionAndLeaveStoredValue() {
        AiModel model = storedModel();
        when(aiModelMapper.selectById(1L)).thenReturn(model);
        when(credentialCipher.isAvailable()).thenReturn(true);
        when(modelResolver.resolveById(1L)).thenReturn(endpoint());
        when(aiGateway.probe(any())).thenReturn(AiProbeResult.ok(900L, null));

        service.test(1L);

        Map<String, Object> sets = setValues(capturedUpdate());
        assertFalse(sets.containsKey("supports_json_mode"));
        assertTrue(((String) sets.get("last_test_msg")).contains("JSON 输出未探明"));
    }

    @Test
    void probeMustStopBeforeNetworkWhenCipherKeyMissing() {
        AiModel model = storedModel();
        when(aiModelMapper.selectById(1L)).thenReturn(model);
        when(credentialCipher.isAvailable()).thenReturn(false);

        service.test(1L);

        Map<String, Object> sets = setValues(capturedUpdate());
        assertEquals(Integer.valueOf(2), sets.get("last_test_status"));
        assertTrue(((String) sets.get("last_test_msg")).contains("AI_CREDENTIAL_KEY"));
        verify(aiGateway, never()).probe(any());
        verify(modelResolver, never()).resolveById(any());
    }

    /**
     * 「先替换密钥 → 再脱敏 → 再截断」要跑到截断那一支才算验证：把手机号摆在替换前正好跨过列宽边界的位置，
     * 顺序写反时边界上留下的是 9 位裸号码而不是打码段，页面显示出来就等于把个人信息交付了出去。
     */
    @Test
    void failureConclusionMustMaskBeforeCuttingAtColumnWidth() {
        AiModel model = storedModel();
        when(aiModelMapper.selectById(1L)).thenReturn(model);
        when(credentialCipher.isAvailable()).thenReturn(true);
        when(credentialCipher.decrypt(CIPHER)).thenReturn(PLAIN_KEY);
        when(modelResolver.resolveById(1L)).thenReturn(endpoint());
        // 明文密钥 20 字换成 *** 会让前缀短 17 字，所以按替换前的长度摆位
        String head = "upstream rejected: key " + PLAIN_KEY + " is invalid，联系 ";
        int mobileStart = LAST_TEST_MSG_MAX - 10;
        when(aiGateway.probe(any())).thenReturn(AiProbeResult.fail(AiErrorCode.UPSTREAM_AUTH,
                head + "详".repeat(mobileStart - head.length()) + "13812345678 请尽快联系客服处理。", 80L));

        service.test(1L);

        String msg = (String) setValues(capturedUpdate()).get("last_test_msg");
        assertEquals(LAST_TEST_MSG_MAX, msg.length(), "结论超过列宽必须截断");
        assertTrue(msg.endsWith("…"));
        assertFalse(msg.contains(PLAIN_KEY));
        assertFalse(LONG_DIGIT_RUN.matcher(msg).find(),
                "截断前没脱敏就会留下半截号码：" + msg.substring(msg.length() - 12));
    }

    @Test
    void pageMustMaskCredentialAndKeepBaseUrlVisible() throws Exception {
        AiModel model = storedModel();
        Page<AiModel> selected = new Page<>(1, 10);
        selected.setRecords(List.of(model));
        selected.setTotal(1);
        when(aiModelMapper.selectPage(any(), any())).thenReturn(selected);

        PageResult<AiModelDTO> result = service.page(new PageParam(), "云端", "0", 1);

        AiModelDTO dto = result.getRecords().get(0);
        assertEquals(Boolean.TRUE, dto.getHasApiKey());
        assertEquals("********", dto.getApiKeyMask());
        assertEquals("https://api.vendor.com", dto.getBaseUrl());
        String json = new ObjectMapper().writeValueAsString(dto);
        assertFalse(json.contains(PLAIN_KEY));
        // 出参类里连字段都不该有：只靠「返回前置空」挡不住以后有人直接序列化 entity
        assertTrue(java.util.Arrays.stream(AiModelDTO.class.getDeclaredFields())
                .noneMatch(field -> field.getName().toLowerCase().contains("apikeycipher")));
    }

    @Test
    void deleteMustRequireExistingRow() {
        when(aiModelMapper.selectById(9L)).thenReturn(null);

        BusinessException error = assertThrows(BusinessException.class, () -> service.delete(9L));

        assertTrue(error.getMessage().contains("不存在"));
        verify(aiModelMapper, never()).deleteById(9L);
    }

    private AiModelSaveVO newSaveVO() {
        AiModelSaveVO vo = new AiModelSaveVO();
        vo.setModelName(" 云端模型 ");
        vo.setEndpointType(1);
        vo.setBaseUrl("https://api.vendor.com");
        vo.setModelId("gpt-4o-mini");
        vo.setMaxTokens(1024);
        vo.setTemperature(new BigDecimal("0.20"));
        return vo;
    }

    private AiModel storedModel() {
        AiModel model = new AiModel();
        model.setId(1L);
        model.setModelName("云端模型");
        model.setProvider("openaiCompatible");
        model.setEndpointType(1);
        model.setBaseUrl("https://api.vendor.com");
        model.setApiKeyCipher(CIPHER);
        model.setModelId("gpt-4o-mini");
        model.setCapability("chat");
        model.setSupportsJsonMode(0);
        model.setSensitivityLevel(1);
        model.setStatus("1");
        model.setIsDefault(0);
        model.setLastTestStatus(0);
        return model;
    }

    private AiEndpoint endpoint() {
        return new AiEndpoint(1L, "云端模型", 1, "https://api.vendor.com/v1/chat/completions",
                PLAIN_KEY, "gpt-4o-mini", false, 1, 1024, 0, 0.2D);
    }

    @SuppressWarnings("unchecked")
    private LambdaUpdateWrapper<AiModel> capturedUpdate() {
        ArgumentCaptor<LambdaUpdateWrapper<AiModel>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(aiModelMapper).update(isNull(), captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<LambdaUpdateWrapper<AiModel>> updateWrappers(int expected) {
        ArgumentCaptor<LambdaUpdateWrapper<AiModel>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(aiModelMapper, times(expected)).update(isNull(), captor.capture());
        return captor;
    }

    private Map<String, Object> setValues(LambdaUpdateWrapper<AiModel> wrapper) {
        String sqlSet = wrapper.getSqlSet();
        Map<String, Object> values = new HashMap<>();
        Matcher matcher = SET_ENTRY.matcher(sqlSet == null ? "" : sqlSet);
        while (matcher.find()) {
            values.put(matcher.group(1), wrapper.getParamNameValuePairs().get(matcher.group(2)));
        }
        return values;
    }
}
