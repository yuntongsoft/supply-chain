package com.supplychain.module.file.service.impl;

import cn.hutool.core.lang.Dict;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.util.FileAccessSigner;
import com.supplychain.module.file.dto.UploadFileDto;
import com.supplychain.module.file.entity.FileStorageConfig;
import com.supplychain.module.file.entity.FileUploadInfo;
import com.supplychain.module.file.mapper.FileStorageConfigMapper;
import com.supplychain.module.file.mapper.FileUploadInfoMapper;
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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 文件上传信息服务实现类
 *
 * @author supply-chain
 * @since 2026-07-08
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileUploadInfoServiceImpl implements FileUploadInfoService {

    /** 单个文件大小上限：20MB */
    private static final long MAX_UPLOAD_SIZE = 20L * 1024 * 1024;

    /** 允许上传的扩展名 */
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "jpg", "jpeg", "png", "gif", "bmp", "webp",
            "pdf", "doc", "docx", "xls", "xlsx", "txt", "zip", "rar");

    /**
     * x-file-storage 存储服务，负责实际的上传、下载与删除动作
     */
    private final FileStorageService fileStorageService;
    /**
     * 文件上传记录 Mapper
     */
    private final FileUploadInfoMapper fileUploadInfoMapper;
    /**
     * 文件存储配置 Mapper，用于取出当前主配置确定上传平台
     */
    private final FileStorageConfigMapper fileStorageConfigMapper;
    /**
     * 文件访问签名器，为预览与下载地址生成短期签名
     */
    private final FileAccessSigner fileAccessSigner;

    /**
     * 后端服务访问地址，用于拼接预览与下载地址
     */
    @Value("${file.server-url:http://localhost:8081}")
    private String serverUrl;

    /**
     * 分页查询文件记录，仅返回启用状态数据，支持按文件名、时间区间、扩展名与内容类型过滤
     *
     * @param pageParam         分页参数
     * @param uploadFilePageVO  查询条件，可为空
     * @return 文件记录分页结果
     */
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

    /**
     * 按 ID 查询文件记录，附带预览地址与下载地址
     *
     * @param id 文件记录 ID
     * @return 文件详情
     */
    @Override
    public UploadFileDto findById(Long id) {
        FileUploadInfo uploadInfo = fileUploadInfoMapper.selectById(id);
        if (uploadInfo == null) {
            throw new BusinessException("文件不存在");
        }
        return convertToDto(uploadInfo);
    }

    /**
     * 批量删除文件：先校验业务引用并删除数据库记录，事务提交后再删除存储平台上的物理文件，
     * 避免事务回滚后文件已不可恢复。
     *
     * @param fileIdVOList 待删除的文件 ID 列表
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(List<FileIdVO> fileIdVOList) {
        List<Long> fileIds = fileIdVOList.stream()
                .map(FileIdVO::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (fileIds.isEmpty()) {
            return;
        }
        Map<Long, FileUploadInfo> records = fileUploadInfoMapper.selectBatchIds(fileIds).stream()
                .collect(Collectors.toMap(FileUploadInfo::getId, Function.identity()));
        List<String> referencingJson = fileUploadInfoMapper.selectReferencingJson(fileIds);

        List<FileInfo> physicalDeletes = new ArrayList<>();
        for (Long fileId : fileIds) {
            FileUploadInfo record = records.get(fileId);
            if (record == null) {
                log.warn("待删除文件不存在，跳过: id={}", fileId);
                continue;
            }
            assertNotReferenced(fileId, record, referencingJson);
            physicalDeletes.add(buildFileInfo(record));

            fileUploadInfoMapper.deleteById(fileId);
            log.info("删除文件记录成功: id={}", fileId);
        }

        if (physicalDeletes.isEmpty()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    deletePhysicalFiles(physicalDeletes);
                }
            });
        } else {
            deletePhysicalFiles(physicalDeletes);
        }
    }

    /**
     * 校验文件是否仍被业务数据引用，已引用时禁止删除
     */
    private void assertNotReferenced(Long fileId, FileUploadInfo record, List<String> referencingJson) {
        boolean referenced = StrUtil.isNotBlank(record.getObjectId()) || isIdInJson(referencingJson, fileId);
        if (referenced) {
            throw new BusinessException("FILE_IN_USE",
                    "文件 " + StrUtil.blankToDefault(record.getOriginalFilename(), String.valueOf(fileId))
                            + " 已被业务数据引用，无法删除");
        }
    }

    /**
     * JSON 数组（文件 ID 列表）中是否包含指定文件 ID，兼容数字与字符串两种写法
     */
    private boolean isIdInJson(List<String> jsonList, Long fileId) {
        String target = String.valueOf(fileId);
        for (String json : jsonList) {
            if (StrUtil.isBlank(json) || !json.contains(target)) {
                continue;
            }
            try {
                JSONArray array = JSONUtil.parseArray(json);
                for (Object element : array) {
                    if (element != null && target.equals(element.toString().trim())) {
                        return true;
                    }
                }
            } catch (Exception e) {
                log.warn("业务引用的文件 ID 列表不是合法 JSON，跳过校验: {}", json);
            }
        }
        return false;
    }

    /**
     * 删除存储平台上的物理文件，失败仅记录日志，不影响已提交的删除结果
     */
    private void deletePhysicalFiles(List<FileInfo> fileInfos) {
        for (FileInfo fileInfo : fileInfos) {
            try {
                if (!fileStorageService.delete(fileInfo)) {
                    log.warn("物理文件删除未成功，需人工清理: id={}, path={}", fileInfo.getId(), fileInfo.getPath());
                }
            } catch (Exception e) {
                log.error("物理文件删除异常，需人工清理: id={}, path={}", fileInfo.getId(), fileInfo.getPath(), e);
            }
        }
    }

    /**
     * 上传文件，使用当前主配置对应的存储平台，成功后返回文件记录
     *
     * @param file 上传的文件
     * @return 上传后的文件信息；记录未落库时直接由存储返回信息转换
     * @throws IOException 读取上传流失败时抛出
     */
    @Override
    public UploadFileDto upload(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("FILE_EMPTY", "上传文件不能为空");
        }
        if (file.getSize() > MAX_UPLOAD_SIZE) {
            throw new BusinessException("FILE_TOO_LARGE", "文件大小不能超过 20MB");
        }
        String originalFilename = file.getOriginalFilename();
        String ext = StrUtil.subAfter(StrUtil.nullToEmpty(originalFilename), ".", true).toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new BusinessException("FILE_TYPE_NOT_ALLOWED", "不支持的文件类型");
        }
        try {
            UploadPretreatment uploadPretreatment = fileStorageService.of(file);
            if (StrUtil.isNotBlank(originalFilename)){
                uploadPretreatment.setOriginalFilename(originalFilename);
            }
            uploadPretreatment.setPlatform(this.getFileConfig().getStorage());
            FileInfo fileInfo  =uploadPretreatment.upload();

            if (fileInfo == null) {
                throw new BusinessException("文件上传失败");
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
            log.error("文件上传失败", e);
            throw new BusinessException("UPLOAD-FAIL", "文件上传失败");
        }
    }

    /**
     * 拼接文件预览地址，流量经后端转发
     *
     * @param id 文件记录 ID
     * @return 完整预览地址
     */
    @Override
    public String getFilePreviewUrl(Long id) {
        return fileAccessSigner.buildSignedUrl(serverUrl, "/api/admin/file/preview/", id);
    }

    /**
     * 拼接文件下载地址，流量经后端转发
     *
     * @param id 文件记录 ID
     * @return 完整下载地址
     */
    @Override
    public String getFileDownloadUrl(Long id) {
        return fileAccessSigner.buildSignedUrl(serverUrl, "/api/admin/file/download/", id);
    }

    /**
     * 预览文件
     *
     * @param filename       文件名称
     * @param expires        签名过期时间
     * @param sign           访问签名
     * @param response HTTP响应
     */
    @Override
    public void previewByfilename(String filename, Long expires, String sign, HttpServletResponse response) {
        FileUploadInfo info = fileUploadInfoMapper.selectByFilename(filename);
        if (info == null) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            return;
        }
        if (!fileAccessSigner.verify(info.getId(), expires, sign)) {
            response.setStatus(HttpStatus.FORBIDDEN.value());
            return;
        }
        writeFile(info, response, false);
    }

    /**
     * 预览文件
     *
     * @param id 文件ID
     * @param expires 签名过期时间
     * @param sign 访问签名
     * @param response HTTP响应
     */
    @Override
    public void preview(Long id, Long expires, String sign, HttpServletResponse response) {
        if (!fileAccessSigner.verify(id, expires, sign)) {
            response.setStatus(HttpStatus.FORBIDDEN.value());
            return;
        }
        FileUploadInfo record = fileUploadInfoMapper.selectById(id);
        if (record == null) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            return;
        }
        writeFile(record, response, false);
    }

    /**
     * 下载文件
     *
     * @param id 文件记录 ID
     * @param expires 签名过期时间
     * @param sign 访问签名
     * @param response HTTP 响应
     */
    @Override
    public void download(Long id, Long expires, String sign, HttpServletResponse response) {
        if (!fileAccessSigner.verify(id, expires, sign)) {
            response.setStatus(HttpStatus.FORBIDDEN.value());
            return;
        }
        FileUploadInfo record = fileUploadInfoMapper.selectById(id);
        if (record == null) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            return;
        }
        writeFile(record, response, true);
    }

    /**
     * 将文件字节流写入响应
     */
    private void writeFile(FileUploadInfo record, HttpServletResponse response, boolean download) {
        try {
            FileInfo fileInfo = buildFileInfo(record);
            byte[] bytes = fileStorageService.download(fileInfo).bytes();
            if (bytes == null || bytes.length == 0) {
                response.setStatus(HttpStatus.NOT_FOUND.value());
                return;
            }

            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setContentLength(bytes.length);
            if (download) {
                String originalFilename = StrUtil.blankToDefault(record.getOriginalFilename(), record.getFilename());
                String filename = URLEncoder.encode(originalFilename, StandardCharsets.UTF_8).replace("+", "%20");
                response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
                response.setHeader("Content-Disposition", "attachment; filename=\"" + filename + "\"");
            } else {
                response.setContentType(resolvePreviewContentType(record.getExt()));
            }

            response.getOutputStream().write(bytes);
            response.getOutputStream().flush();
            log.debug("文件{}成功: id={}", download ? "下载" : "预览", record.getId());
        } catch (IOException e) {
            log.error("文件读取失败: id={}, error={}", record.getId(), e.getMessage());
            response.setStatus(HttpStatus.INTERNAL_SERVER_ERROR.value());
        }
    }

    /**
     * 从文件记录还原存储信息，避免按数字 ID 解析 URL
     */
    private FileInfo buildFileInfo(FileUploadInfo record) {
        FileInfo fileInfo = new FileInfo();
        fileInfo.setPlatform(StrUtil.blankToDefault(record.getPlatform(), getFileConfig().getStorage()));
        fileInfo.setBasePath(record.getBasePath());
        fileInfo.setPath(record.getPath());
        fileInfo.setFilename(record.getFilename());
        fileInfo.setOriginalFilename(record.getOriginalFilename());
        fileInfo.setExt(record.getExt());
        fileInfo.setContentType(record.getContentType());
        fileInfo.setSize(record.getSize());
        fileInfo.setUrl(record.getUrl());
        return fileInfo;
    }

    /**
     * 预览只允许浏览器内联展示的安全类型，其余按二进制下载，防止 HTML/SVG 被渲染
     */
    private String resolvePreviewContentType(String ext) {
        if (StrUtil.isBlank(ext)) {
            return MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }
        return switch (ext.toLowerCase(Locale.ROOT)) {
            case "jpg", "jpeg" -> MediaType.IMAGE_JPEG_VALUE;
            case "png" -> MediaType.IMAGE_PNG_VALUE;
            case "gif" -> MediaType.IMAGE_GIF_VALUE;
            case "bmp" -> "image/bmp";
            case "webp" -> "image/webp";
            case "pdf" -> MediaType.APPLICATION_PDF_VALUE;
            case "txt" -> MediaType.TEXT_PLAIN_VALUE;
            default -> MediaType.APPLICATION_OCTET_STREAM_VALUE;
        };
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