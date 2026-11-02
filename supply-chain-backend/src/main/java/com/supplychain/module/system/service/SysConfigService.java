package com.supplychain.module.system.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.system.dto.SysConfigDTO;
import com.supplychain.module.system.entity.SysConfig;
import com.supplychain.module.system.vo.SysConfigAddVO;
import com.supplychain.module.system.vo.SysConfigUpdateVO;

/**
 * 系统参数配置 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-08
 */
public interface SysConfigService {

    /**
     * 分页查询参数列表
     */
    PageResult<SysConfigDTO> page(PageParam param, String configGroup, String keyword,String status);

    /**
     * 根据ID获取参数
     */
    SysConfigDTO getById(Long id);

    /**
     * 根据标识查询参数值
     */
    SysConfigDTO getByCode(String code);

    /**
     * 新增参数
     */
    void save(SysConfigAddVO config);

    /**
     * 更新参数
     */
    void update(SysConfigUpdateVO config);

    /**
     * 删除参数
     */
    void delete(Long id);
}
