package com.supplychain.module.file.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 文件编号参数
 *
 * @author supply-chain
 * @since 2026-07-01
 */
@Data
@Accessors(chain = true)
@Schema(title = "文件编号参数")
public class FileIdVO {
    @Schema(description = "编号")
    @NotNull(message = "编号不能为空")
    private Long id;

}
