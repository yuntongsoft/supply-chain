package com.supplychain.module.file.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.file.dto.UploadFileDto;
import com.supplychain.module.file.vo.FileIdVO;
import com.supplychain.module.file.vo.UploadFilePageVO;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/**
 * 文件上传信息服务接口
 *
 * @author supply-chain
 * @since 2026-07-06
 */
public interface FileUploadInfoService {

    /**
     * 分页查询文件
     *
     * @param pageParam        分页参数
     * @param uploadFilePageVO 查询参数
     * @return 分页结果
     */
    PageResult<UploadFileDto> page(PageParam pageParam, UploadFilePageVO uploadFilePageVO);

    /**
     * 根据ID获取文件详情
     *
     * @param id 文件ID
     * @return 文件DTO
     */
    UploadFileDto findById(Long id);

    /**
     * 删除文件
     *
     * @param fileIdVOList 文件ID参数列表
     */
    void delete(List<FileIdVO> fileIdVOList);

    /**
     * 上传文件
     *
     * @param file     文件
     * @return 上传文件DTO
     * @throws IOException IO异常
     */
    UploadFileDto upload(MultipartFile file) throws IOException;

    /**
     * 获取文件预览地址
     *
     * @param id 文件ID
     * @return 预览地址
     */
    String getFilePreviewUrl(Long id);

    /**
     * 获取文件预览地址前缀
     *
     * @return 预览地址前缀
     */
    String getFilePreviewUrlPrefix();

    /**
     * 获取文件下载地址
     *
     * @param id 文件ID
     * @return 下载地址
     */
    String getFileDownloadUrl(Long id);

    /**
     * 预览文件
     *
     * @param filename       文件名称
     * @param expires        签名过期时间
     * @param sign           访问签名
     * @param response HTTP响应
     */
    void previewByfilename(String filename, Long expires, String sign, HttpServletResponse response);

    /**
     * 预览文件
     *
     * @param id       文件ID
     * @param expires  签名过期时间
     * @param sign     访问签名
     * @param response HTTP响应
     */
    void preview(Long id, Long expires, String sign, HttpServletResponse response);

    /**
     * 下载文件
     *
     * @param id       文件ID
     * @param expires  签名过期时间
     * @param sign     访问签名
     * @param response HTTP响应
     */
    void download(Long id, Long expires, String sign, HttpServletResponse response);
}