package com.supplychain.module.file.handler;

import cn.hutool.core.bean.BeanUtil;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.file.entity.FileUploadInfo;
import com.supplychain.module.purchase.mapper.mapper.FileUploadInfoMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.x.file.storage.core.FileInfo;
import org.dromara.x.file.storage.core.recorder.FileRecorder;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * x-file-storage 文件上传记录处理器
 * <p>
 * 实现 FileRecorder 接口，用于自动记录文件上传信息到数据库
 * 文件上传时会自动调用 save 方法保存记录
 * </p>
 *
 * @author supply-chain
 * @since 2026-07-10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileDetailRecorderHandler implements FileRecorder {

    /**
     * 文件上传记录 Mapper，负责记录的新增、按 URL 查询与逻辑删除
     */
    private final FileUploadInfoMapper fileUploadInfoMapper;

    /**
     * 保存文件记录
     * <p>
     * 文件上传成功后自动调用此方法，将文件信息保存到数据库
     * </p>
     *
     * @param fileInfo 文件信息
     * @return true-保存成功，false-保存失败
     */
    @Override
    public boolean save(FileInfo fileInfo) {
        try {
            // 使用BeanUtil复制属性，提高代码可读性
            FileUploadInfo uploadInfo = BeanUtil.copyProperties(fileInfo, FileUploadInfo.class);
            
            // 设置状态字段
            uploadInfo.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
            
            // 保存到数据库
            fileUploadInfoMapper.insert(uploadInfo);
            
            // 将数据库ID设置回FileInfo对象，供后续使用
            fileInfo.setId(String.valueOf(uploadInfo.getId()));
            
            log.debug("文件记录已保存: id={}, filename={}, url={}",
                    uploadInfo.getId(), uploadInfo.getOriginalFilename(), uploadInfo.getUrl());
            
            return true;
        } catch (Exception e) {
            log.error("保存文件记录失败: filename={}, error={}", 
                    fileInfo.getOriginalFilename(), e.getMessage(), e);
            return false;
        }
    }

    /**
     * 根据 URL 获取文件记录
     * <p>
     * 支持两种方式：
     * 1. URL为数字ID，直接根据ID查询
     * 2. URL为文件访问地址，根据URL查询
     * </p>
     *
     * @param url 文件URL或ID
     * @return 文件信息，不存在返回null
     */
    @Override
    public FileInfo getByUrl(String url) {
        if (url == null || url.trim().isEmpty()) {
            return null;
        }
        
        try {
            // 尝试解析为数字ID
            try {
                Long id = Long.parseLong(url.trim());
                return findById(id);
            } catch (NumberFormatException e) {
                // 不是数字，按URL查询
                return findByUrl(url.trim());
            }
        } catch (Exception e) {
            log.error("获取文件记录失败: url={}, error={}", url, e.getMessage());
            return null;
        }
    }

    /**
     * 根据 URL 删除文件记录
     * <p>
     * 逻辑删除：只更新deleted和status字段，不物理删除
     * </p>
     *
     * @param url 文件URL或ID
     * @return true-删除成功，false-删除失败
     */
    @Override
    public boolean delete(String url) {
        if (url == null || url.trim().isEmpty()) {
            return false;
        }
        
        try {
            Long id;
            try {
                // 尝试解析为数字ID
                id = Long.parseLong(url.trim());
            } catch (NumberFormatException e) {
                // 不是数字，按URL查询ID
                List<FileUploadInfo> records = fileUploadInfoMapper.selectByUrl(url.trim());
                if (records.isEmpty()) {
                    return false;
                }
                id = records.get(0).getId();
            }
            
            // 逻辑删除
            fileUploadInfoMapper.deleteByIdWithLogic(id);
            
            log.debug("文件记录已删除: id={}", id);
            return true;
        } catch (Exception e) {
            log.error("删除文件记录失败: url={}, error={}", url, e.getMessage());
            return false;
        }
    }

    /**
     * 根据ID查询文件记录
     *
     * @param id 记录ID
     * @return 文件信息，不存在返回null
     */
    private FileInfo findById(Long id) {
        FileUploadInfo record = fileUploadInfoMapper.selectById(id);
        if (record == null) {
            log.debug("文件记录不存在: id={}", id);
            return null;
        }
        return convertToFileInfo(record);
    }

    /**
     * 根据URL查询文件记录
     *
     * @param url 文件URL
     * @return 文件信息，不存在返回null
     */
    private FileInfo findByUrl(String url) {
        List<FileUploadInfo> records = fileUploadInfoMapper.selectByUrl(url);
        if (records.isEmpty()) {
            log.debug("文件记录不存在: url={}", url);
            return null;
        }
        return convertToFileInfo(records.get(0));
    }

    /**
     * 将数据库记录转换为 FileInfo 对象
     *
     * @param uploadInfo 数据库记录
     * @return FileInfo对象
     */
    private FileInfo convertToFileInfo(FileUploadInfo uploadInfo) {
        return BeanUtil.copyProperties(uploadInfo, FileInfo.class);
    }
}