package com.supplychain.module.file.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.file.dto.FileConfigDto;
import com.supplychain.module.file.vo.FileConfigAddVO;
import com.supplychain.module.file.vo.FileConfigEditVO;
import com.supplychain.module.file.vo.FileConfigPageVO;

/**
 * 文件配置服务接口
 *
 * @author supply-chain
 * @since 2026-07-07
 */
public interface FileConfigService {

    /**
     * 创建文件配置
     *
     * @param fileConfigAddVO 添加参数
     */
    void createFileConfig(FileConfigAddVO fileConfigAddVO);

    /**
     * 更新文件配置
     *
     * @param fileConfigEditVO 编辑参数
     */
    void updateFileConfig(FileConfigEditVO fileConfigEditVO);

    /**
     * 更新文件配置为Master
     *
     * @param id 配置ID
     */
    void updateFileConfigMaster(Long id);

    /**
     * 删除文件配置
     *
     * @param id 配置ID
     */
    void deleteFileConfig(Long id);

    /**
     * 获取文件配置
     *
     * @param id 配置ID
     * @return 文件配置DTO
     */
    FileConfigDto getFileConfig(Long id);

    /**
     * 分页查询文件配置
     *
     * @param pageParam        分页参数
     * @param fileConfigPageVO 查询参数
     * @return 分页结果
     */
    PageResult<FileConfigDto> page(PageParam pageParam, FileConfigPageVO fileConfigPageVO);
}