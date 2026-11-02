package com.supplychain.module.purchase.mapper.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.module.file.entity.FileStorageConfig;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

/**
 * 文件存储配置Mapper接口
 *
 * @author supply-chain
 * @since 2026-06-10
 */
@Mapper
public interface FileStorageConfigMapper extends BaseMapper<FileStorageConfig> {

    /**
     * 查询主配置
     *
     * @return 主配置实体
     */
    default FileStorageConfig selectMasterConfig() {
        return selectOne(new LambdaQueryWrapper<FileStorageConfig>()
                .eq(FileStorageConfig::getMaster, true));
    }

    /**
     * 根据存储器类型查询配置列表
     *
     * @param storage 存储器类型
     * @return 配置列表
     */
    default List<FileStorageConfig> selectByStorage(String storage) {
        return selectList(new LambdaQueryWrapper<FileStorageConfig>()
                .eq(FileStorageConfig::getStorage, storage));
    }

    /**
     * 根据配置名查询配置
     *
     * @param name 配置名
     * @return 配置实体
     */
    default FileStorageConfig selectByName(String name) {
        return selectOne(new LambdaQueryWrapper<FileStorageConfig>()
                .eq(FileStorageConfig::getName, name));
    }

    /**
     * 查询所有启用的配置（未删除）
     *
     * @return 配置列表
     */
    default List<FileStorageConfig> selectAllEnabled() {
        return selectList(new LambdaQueryWrapper<FileStorageConfig>());
    }

    /**
     * 设置为主配置
     *
     * @param id 配置ID
     * @return 更新条数
     */
    default int setAsMaster(Long id) {
        // 先将所有配置设为非主配置
        FileStorageConfig resetConfig = new FileStorageConfig();
        resetConfig.setMaster(false);
        update(resetConfig, new LambdaQueryWrapper<FileStorageConfig>());
        
        // 再将指定配置设为主配置
        FileStorageConfig masterConfig = new FileStorageConfig();
        masterConfig.setId(id);
        masterConfig.setMaster(true);
        return updateById(masterConfig);
    }

    /**
     * 清除所有主配置标记
     *
     * @return 更新条数
     */
    default int clearMaster() {
        FileStorageConfig resetConfig = new FileStorageConfig();
        resetConfig.setMaster(false);
        return update(resetConfig, new LambdaQueryWrapper<FileStorageConfig>());
    }
}
