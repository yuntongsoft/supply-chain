package com.supplychain.module.file.service.impl;

import cn.hutool.core.lang.Dict;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.file.dto.UploadFileDto;
import com.supplychain.module.file.entity.FileStorageConfig;
import com.supplychain.module.file.entity.FileUploadInfo;
import com.supplychain.module.purchase.mapper.mapper.FileStorageConfigMapper;
import com.supplychain.module.purchase.mapper.mapper.FileUploadInfoMapper;
import com.supplychain.module.file.service.FileUploadInfoService;
import com.supplychain.module.file.vo.FileIdVO;
import com.supplychain.module.file.vo.UploadFilePageVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.x.file.storage.core.FileInfo;
import org.dromara.x.file.storage.core.FileStorageService;
import org.dromara.x.file.storage.core.UploadPretreatment;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

/**
 * 文件上传信息服务实现类
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileUploadInfoServiceImpl implements FileUploadInfoService {

    private final FileStorageService fileStorageService;
    private final FileUploadInfoMapper fileUploadInfoMapper;
    private final FileStorageConfigMapper fileStorageConfigMapper;

    @Value("${file.server-url:http://localhost:8080}")
    private String serverUrl;

    @Override
    public PageResult<UploadFileDto> page(PageParam pageParam, UploadFilePageVO uploadFilePageVO) {
        Page<FileUploadInfo> page = new Page<>(pageParam.getPageNum(), pageParam.getPageSize());
        
        LambdaQueryWrapper<FileUploadInfo> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(FileUploadInfo::getStatus, StatusEnum.CommontStatus.ENABLED.getValue());
        
        if (uploadFilePageVO != null) {
            if (uploadFilePageVO.getOriginalFilename() != null && !uploadFilePageVO.getOriginalFilename().isEmpty()) {
                queryWrapper.like(FileUploadInfo::getOriginalFilename, uploadFilePageVO.getOriginalFilename());
            }
            if (uploadFilePageVO.getStartTime() != null) {
                queryWrapper.ge(FileUploadInfo::getCreateTime, uploadFilePageVO.getStartTime());
            }
            if (uploadFilePageVO.getEndTime() != null) {
                queryWrapper.le(FileUploadInfo::getCreateTime, uploadFilePageVO.getEndTime());
            }
            if (uploadFilePageVO.getExt() != null && !uploadFilePageVO.getExt().isEmpty()) {
                queryWrapper.eq(FileUploadInfo::getExt, uploadFilePageVO.getExt());
            }
            if (uploadFilePageVO.getContentType() != null && !uploadFilePageVO.getContentType().isEmpty()) {
                queryWrapper.eq(FileUploadInfo::getContentType, uploadFilePageVO.getContentType());
            }
        }
        
        queryWrapper.orderByDesc(FileUploadInfo::getCreateTime);
        
        IPage<FileUploadInfo> resultPage = fileUploadInfoMapper.selectPage(page, queryWrapper);
        
        PageResult<UploadFileDto> pageResult = new PageResult<>();
        pageResult.setTotal(resultPage.getTotal());
        pageResult.setPageNum((int) resultPage.getCurrent());
        pageResult.setPageSize((int) resultPage.getSize());
        pageResult.setRecords(resultPage.getRecords().stream().map(this::convertToDto).toList());
        
        return pageResult;
    }

    @Override
    public UploadFileDto findById(Long id) {
        FileUploadInfo uploadInfo = fileUploadInfoMapper.selectById(id);
        if (uploadInfo == null) {
            throw new RuntimeException("文件不存在");
        }
        return convertToDto(uploadInfo);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(List<FileIdVO> fileIdVOList) {
        for (FileIdVO vo : fileIdVOList) {
            // 先删除物理文件
            fileStorageService.delete(String.valueOf(vo.getId()));
            
            // 删除数据库记录
            fileUploadInfoMapper.deleteById(vo.getId());
            
            log.info("删除文件成功: id={}", vo.getId());
        }
    }

    @Override
    public UploadFileDto upload(MultipartFile file) throws IOException {
        try {
            UploadPretreatment uploadPretreatment = fileStorageService.of(file);
            if (StrUtil.isNotBlank(file.getOriginalFilename())){
                uploadPretreatment.setOriginalFilename(file.getOriginalFilename());
            }
            uploadPretreatment.setPlatform(this.getFileConfig().getStorage());
            FileInfo fileInfo  =uploadPretreatment.upload();

            if (fileInfo == null) {
                throw new RuntimeException("文件上传失败");
            }

            log.info("文件上传成功: id={}, filename={}", fileInfo.getId(), fileInfo.getOriginalFilename());

            // 查询数据库记录
            FileUploadInfo uploadInfo = fileUploadInfoMapper.selectById(Long.parseLong(fileInfo.getId()));
            if (uploadInfo != null) {
                return convertToDto(uploadInfo);
            }

            // 如果数据库没有记录，直接从FileInfo构建DTO
            return convertFileInfoToDto(fileInfo);
        } catch (Exception e) {
            e.printStackTrace();
            throw new BusinessException("UPLOAD-FAIL", "文件上传失败");
        }
    }

    @Override
    public String getFilePreviewUrl(Long id) {
        return serverUrl + "/api/admin/file/preview/" + id;
    }

    @Override
    public String getFilePreviewUrlPrefix() {
        return serverUrl + "/api/admin/file/preview/";
    }

    @Override
    public String getFileDownloadUrl(Long id) {
        return serverUrl + "/api/admin/file/download/" + id;
    }

    /**
     * 预览文件
     *
     * @param filename       文件名称
     * @param response HTTP响应
     */
    @Override
    public  void previewByfilename(String filename, HttpServletResponse response){
        FileUploadInfo info =  fileUploadInfoMapper.selectByFilename(filename);
        if(info != null){
            preview(info.getId(), response);
        }
    }

    /**
     * 预览文件
     *
     * @param id 文件ID
     * @param response HTTP响应
     */
    @Override
    public void preview(Long id, HttpServletResponse response) {
        try {
            FileInfo fileInfo = fileStorageService.getFileInfoByUrl(String.valueOf(id));
            if (fileInfo == null) {
                response.setStatus(HttpStatus.NOT_FOUND.value());
                return;
            }

            byte[] bytes = fileStorageService.download(fileInfo).bytes();
            if (bytes == null || bytes.length == 0) {
                response.setStatus(HttpStatus.NOT_FOUND.value());
                return;
            }

            String contentType = StrUtil.blankToDefault(fileInfo.getContentType(), getContentType(fileInfo.getExt()));
            response.setContentType(contentType);
            response.setContentLength(bytes.length);

            response.getOutputStream().write(bytes);
            response.getOutputStream().flush();

            log.debug("文件预览成功: id={}", id);

        } catch (IOException e) {
            log.error("文件预览失败: id={}, error={}", id, e.getMessage());
            response.setStatus(HttpStatus.INTERNAL_SERVER_ERROR.value());
        }
    }

    @Override
    public void download(Long id, HttpServletResponse response) {
        try {
            FileInfo fileInfo = fileStorageService.getFileInfoByUrl(String.valueOf(id));
            if (fileInfo == null) {
                response.setStatus(HttpStatus.NOT_FOUND.value());
                return;
            }

            byte[] bytes = fileStorageService.download(fileInfo).bytes();
            if (bytes == null || bytes.length == 0) {
                response.setStatus(HttpStatus.NOT_FOUND.value());
                return;
            }

            String filename = URLEncoder.encode(fileInfo.getOriginalFilename(), StandardCharsets.UTF_8).replace("+", "%20");

            response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            response.setHeader("Content-Disposition", "attachment; filename=\"" + filename + "\"");
            response.setContentLength(bytes.length);

            response.getOutputStream().write(bytes);
            response.getOutputStream().flush();

            log.debug("文件下载成功: id={}", id);

        } catch (IOException e) {
            log.error("文件下载失败: id={}, error={}", id, e.getMessage());
            response.setStatus(HttpStatus.INTERNAL_SERVER_ERROR.value());
        }
    }

    /**
     * 转换为DTO
     */
    private UploadFileDto convertToDto(FileUploadInfo record) {
        UploadFileDto dto = new UploadFileDto();
        dto.setId(record.getId());
        dto.setUrl(record.getUrl());
        dto.setSize(record.getSize());
        dto.setFilename(record.getFilename());
        dto.setOriginalFilename(record.getOriginalFilename());
        dto.setBasePath(record.getBasePath());
        dto.setPath(record.getPath());
        dto.setExt(record.getExt());
        dto.setContentType(record.getContentType());
        dto.setPlatform(record.getPlatform());
        dto.setThUrl(record.getThUrl());
        dto.setThFilename(record.getThFilename());
        dto.setThSize(record.getThSize());
        dto.setThContentType(record.getThContentType());
        dto.setObjectId(record.getObjectId());
        dto.setObjectType(record.getObjectType());
        dto.setCreateTime(record.getCreateTime());
        dto.setPreviewPath(getFilePreviewUrl(record.getId()));
        dto.setDownloadPath(getFileDownloadUrl(record.getId()));
        return dto;
    }

    /**
     * 从FileInfo转换为DTO
     */
    private UploadFileDto convertFileInfoToDto(FileInfo fileInfo) {
        UploadFileDto dto = new UploadFileDto();
        dto.setId(Long.parseLong(fileInfo.getId()));
        dto.setUrl(fileInfo.getUrl());
        dto.setSize(fileInfo.getSize());
        dto.setFilename(fileInfo.getFilename());
        dto.setOriginalFilename(fileInfo.getOriginalFilename());
        dto.setBasePath(fileInfo.getBasePath());
        dto.setPath(fileInfo.getPath());
        dto.setExt(fileInfo.getExt());
        dto.setContentType(fileInfo.getContentType());
        dto.setPlatform(fileInfo.getPlatform());
        dto.setThUrl(fileInfo.getThUrl());
        dto.setThFilename(fileInfo.getThFilename());
        dto.setThSize(fileInfo.getThSize());
        dto.setThContentType(fileInfo.getThContentType());
        dto.setObjectId(fileInfo.getObjectId());
        dto.setObjectType(fileInfo.getObjectType());
        dto.setMetadata(fileInfo.getMetadata());
        dto.setUserMetadata(fileInfo.getUserMetadata());
        dto.setThMetadata(fileInfo.getThMetadata());
        dto.setThUserMetadata(fileInfo.getThUserMetadata());
        if (fileInfo.getAttr() != null) {
            Dict dict = Dict.create();
            dict.putAll(fileInfo.getAttr());
            dto.setAttr(dict);
        }
        dto.setPreviewPath(getFilePreviewUrl(Long.parseLong(fileInfo.getId())));
        dto.setDownloadPath(getFileDownloadUrl(Long.parseLong(fileInfo.getId())));
        return dto;
    }

    /**
     * 根据扩展名获取Content-Type
     */
    private String getContentType(String ext) {
        if (StrUtil.isBlank(ext)) {
            return MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }
        ext = ext.toLowerCase();
        return switch (ext) {
            case "jpg", "jpeg" -> MediaType.IMAGE_JPEG_VALUE;
            case "png" -> MediaType.IMAGE_PNG_VALUE;
            case "gif" -> MediaType.IMAGE_GIF_VALUE;
            case "bmp" -> "image/bmp";
            case "svg" -> "image/svg+xml";
            case "pdf" -> MediaType.APPLICATION_PDF_VALUE;
            case "txt" -> MediaType.TEXT_PLAIN_VALUE;
            case "html" -> MediaType.TEXT_HTML_VALUE;
            case "json" -> MediaType.APPLICATION_JSON_VALUE;
            case "xml" -> MediaType.APPLICATION_XML_VALUE;
            case "doc" -> "application/msword";
            case "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xls" -> "application/vnd.ms-excel";
            case "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "zip" -> "application/zip";
            case "rar" -> "application/x-rar-compressed";
            default -> MediaType.APPLICATION_OCTET_STREAM_VALUE;
        };
    }


    /**
     * 获取主配置
     */
    private  FileStorageConfig getFileConfig() {
        FileStorageConfig fileConfig = fileStorageConfigMapper.selectMasterConfig();
        if(Objects.isNull(fileConfig)){
            throw new BusinessException("NOT-MASTER-CONFIG","未找到主配置");
        }
        return  fileConfig;
    }
}