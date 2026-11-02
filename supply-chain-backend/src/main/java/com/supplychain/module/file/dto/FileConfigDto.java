package com.supplychain.module.file.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 文件配置信息
 *
 * @author supply-chain
 * @since 2026-07-01
 */
@Data
@Accessors(chain = true)
public class FileConfigDto {

    @Schema(description = "编号")
    private Long id;

    @Schema(description = "配置名")
    @NotNull(message = "配置名不能为空")
    private String name;

    @Schema(description = "存储器，参见 FileStorageEnum 枚举类")
    private String storage;

    @Schema(description = "存储配置,配置是动态参数，所以使用 Map 接收")
    private Map<String, Object> config;

    @Schema(description = "备注")
    private String remark;

    /** 是否为主配置 **/
    @Schema(description = "是否为主配置")
    private Boolean master;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "存储编号")
    private String code;
}
