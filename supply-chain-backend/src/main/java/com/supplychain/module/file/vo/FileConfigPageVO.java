package com.supplychain.module.file.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 文件配置查询参数
 *
 * @author supply-chain
 * @since 2026-06-29
 */
@Data
@Accessors(chain = true)
@Schema(title = "文件配置查询参数")
public class FileConfigPageVO {

    @Schema(description = "配置名(关键词)")
    private String keyword;

    @Schema(description = "存储器")
    private String storage;
}
