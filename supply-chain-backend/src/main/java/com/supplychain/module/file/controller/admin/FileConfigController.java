package com.supplychain.module.file.controller.admin;


import cn.dev33.satoken.annotation.SaCheckPermission;
import com.supplychain.common.annotation.OperationLog;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.dto.Result;
import com.supplychain.module.file.dto.FileConfigDto;
import com.supplychain.module.file.service.FileConfigService;
import com.supplychain.module.file.vo.FileConfigAddVO;
import com.supplychain.module.file.vo.FileConfigEditVO;
import com.supplychain.module.file.vo.FileConfigIdVO;
import com.supplychain.module.file.vo.FileConfigPageVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 文件存储配置
 *
 * @author supply-chain
 * @since 2026-07-20
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/file/config")
@SaCheckPermission("file:config:view")
@Tag(name = "FileConfigController", description = "文件存储配置")
@RequiredArgsConstructor
public class FileConfigController {

    /**
     * 文件存储配置服务，提供配置的新增、修改、删除与查询
     */
    private final FileConfigService fileConfigService;

    /**
     * 创建文件配置
     * @param fileConfigAddVO
     * @return
     */
    @PostMapping("/create")
    @SaCheckPermission("file:config:edit")
    @Operation(summary = "创建文件配置")
    @OperationLog(module = "文件配置", operationType = "新增", description = "创建文件配置: #{#fileConfigAddVO.name}")
    public Result<Void> createFileConfig(@Valid @RequestBody FileConfigAddVO fileConfigAddVO) {
        fileConfigService.createFileConfig(fileConfigAddVO);
        return Result.success();
    }

    /**
     * 更新文件配置
     * @param fileConfigEditVO
     * @return
     */
    @PostMapping("/update")
    @SaCheckPermission("file:config:edit")
    @Operation(summary = "更新文件配置")
    @OperationLog(module = "文件配置", operationType = "修改", description = "更新文件配置: #{#fileConfigEditVO.name}")
    public Result<Void> updateFileConfig(@Valid @RequestBody FileConfigEditVO fileConfigEditVO) {
        fileConfigService.updateFileConfig(fileConfigEditVO);
        return Result.success();
    }

    /**
     * 更新文件配置为 Master
     * @param fileConfigIdVO
     * @return
     */
    @PutMapping("/update-master")
    @SaCheckPermission("file:config:edit")
    @Operation(summary = "更新文件配置为 Master")
    @OperationLog(module = "文件配置", operationType = "设为主配置", description = "设为主配置，ID: #{#fileConfigIdVO.id}")
    public Result<Void> updateFileConfigMaster(@Valid @RequestBody FileConfigIdVO fileConfigIdVO) {
        fileConfigService.updateFileConfigMaster(fileConfigIdVO.getId());
        return Result.success();
    }

    /**
     * 删除文件配置
     * @param fileConfigIdVO
     * @return
     */
    @DeleteMapping("/delete")
    @SaCheckPermission("file:config:edit")
    @Operation(summary = "删除文件配置")
    @OperationLog(module = "文件配置", operationType = "删除", description = "删除文件配置，ID: #{#fileConfigIdVO.id}")
    public Result<Void> deleteFileConfig(@Valid @RequestBody FileConfigIdVO fileConfigIdVO) {
        fileConfigService.deleteFileConfig(fileConfigIdVO.getId());
        return  Result.success();
    }

    /**
     * 获得文件配置
     * @param fileConfigIdVO
     * @return
     */
    @GetMapping("/get")
    @Operation(summary = "获得文件配置")
    public Result<FileConfigDto> getFileConfig(@Valid FileConfigIdVO fileConfigIdVO) {
        return Result.success(fileConfigService.getFileConfig(fileConfigIdVO.getId()));
    }

    /**
     * 获得文件配置分页
     * @param pageParam
     * @param fileConfigPageVO
     * @return
     */
    @GetMapping("/page")
    @Operation(summary = "获得文件配置分页")
    public Result<PageResult<FileConfigDto>> page(PageParam pageParam, FileConfigPageVO fileConfigPageVO) {
        return Result.success(fileConfigService.page(pageParam,fileConfigPageVO));
    }
}
