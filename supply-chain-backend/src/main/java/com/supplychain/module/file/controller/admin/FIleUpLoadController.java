package com.supplychain.module.file.controller.admin;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.file.dto.UploadFileDto;
import com.supplychain.module.file.service.FileUploadInfoService;
import com.supplychain.module.file.vo.FileIdVO;
import com.supplychain.module.file.vo.UploadFilePageVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;

/**
 * 文件上传
 *
 * @author supply-chain
 * @since 2026-07-17
 */
@Tag(name = "文件上传")
@RestController
@RequestMapping("/api/admin/file")
@RequiredArgsConstructor
public class FIleUpLoadController {

    /**
     * 文件上传记录服务，负责上传、预览、下载与记录维护
     */
    private final FileUploadInfoService uploadService;

    /**
     * 文件分页查询
     * @param pageParam
     * @param uploadFilePageVO
     * @return
     */
    @Operation(summary = "分页")
    @SaCheckPermission("file:list:view")
    @GetMapping("/page")
    public Result<PageResult<UploadFileDto>> page(@Valid PageParam pageParam, UploadFilePageVO uploadFilePageVO) {
        return Result.success(uploadService.page(pageParam,uploadFilePageVO));
    }

    /**
     * 获取文件详情
     * @param id
     * @return
     */
    @Operation(summary = "获取单条详情")
    @SaCheckPermission("file:list:view")
    @GetMapping("/detail")
    public Result<UploadFileDto> findById(Long id) {
        return Result.success(uploadService.findById(id));
    }

    /**
     * 删除文件
     * @param fileIdVOList
     * @return
     */
    @Operation(summary = "删除")
    @SaCheckPermission("file:delete")
    @DeleteMapping("/delete")
    @OperationLog(module = "文件管理", operationType = "删除", description = "删除文件")
    public Result<Void> delete(@RequestBody @Valid @NotEmpty(message = "集合不能为空")
                                      List<FileIdVO> fileIdVOList) {
        uploadService.delete(fileIdVOList);
        return Result.success();
    }

    /**
     * 上传文件
     * @param file
     * @return
     * @throws IOException
     */
    @Operation(summary = "上传")
    @PostMapping("/upload")
    public Result<UploadFileDto> upload(@RequestPart("file") MultipartFile file) throws IOException {
        return Result.success(uploadService.upload(file));
    }

    /**
     * 获取文件预览地址(流量会经过后端)
     * @param id
     * @return
     */
    @Operation(summary = "获取文件预览地址(流量会经过后端)")
    @GetMapping("getFilePreviewUrl")
    public Result<String> getFilePreviewUrl(Long id) {
        return Result.success(uploadService.getFilePreviewUrl(id));
    }


    /**
     * 获取文件预览地址前缀
     * @return
     */
    @Operation(summary = "获取文件预览地址前缀")
    @GetMapping("getFilePreviewUrlPrefix")
    public Result<String> getFilePreviewUrlPrefix() {
        return Result.success(uploadService.getFilePreviewUrlPrefix());
    }

    /**
     * 获取文件下载地址(流量会经过后端)
     * @param id
     * @return
     */
    @Operation(summary = "获取文件下载地址(流量会经过后端)")
    @GetMapping("getFileDownloadUrl")
    public Result<String> getFileDownloadUrl(Long id) {
        return Result.success(uploadService.getFileDownloadUrl(id));
    }

    /**
     * 预览文件(流量会经过后端)
     * @param filename
     * @param response
     */
    @Operation(summary = "预览文件(流量会经过后端)")
    @GetMapping("/file/preview/{filename}")
    public void previewByfilename(@PathVariable String filename,
                                  @RequestParam(required = false) Long expires,
                                  @RequestParam(required = false) String sign,
                                  HttpServletResponse response) {
        uploadService.previewByfilename(filename, expires, sign, response);
    }

    /**
     * 预览文件(流量会经过后端)
     * @param id
     * @param response
     */
    @Operation(summary = "预览文件(流量会经过后端)")
    @GetMapping("/preview/{id}")
    public void preview(@PathVariable Long id,
                        @RequestParam(required = false) Long expires,
                        @RequestParam(required = false) String sign,
                        HttpServletResponse response) {
        uploadService.preview(id, expires, sign, response);
    }

    /**
     * 下载文件(流量会经过后端)
     * @param id
     * @param response
     */
    @Operation(summary = "下载文件(流量会经过后端)")
    @GetMapping("/download/{id}")
    public void download(@PathVariable Long id,
                         @RequestParam(required = false) Long expires,
                         @RequestParam(required = false) String sign,
                         HttpServletResponse response) {
        uploadService.download(id, expires, sign, response);
    }

}
