package com.supplychain.module.system.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.system.dto.AiModelDTO;
import com.supplychain.module.system.vo.AiModelSaveVO;

/**
 * AI 模型注册表：连接信息、密钥与连通测试
 *
 * @author supply-chain
 * @since 2026-12-04
 */
public interface AiModelService {

    PageResult<AiModelDTO> page(PageParam param, String keyword, String status, Integer endpointType);

    Long save(AiModelSaveVO vo);

    void update(AiModelSaveVO vo);

    void delete(Long id);

    /**
     * 启用/停用：启用以「最近一次连通测试通过」为前提
     */
    void changeStatus(Long id, String status);

    /**
     * 设为默认：文本与视觉各只保留一个
     */
    void setDefault(Long id);

    /**
     * 连通测试：固定探针、不含业务数据，结果回写模型行
     */
    AiModelDTO test(Long id);
}
