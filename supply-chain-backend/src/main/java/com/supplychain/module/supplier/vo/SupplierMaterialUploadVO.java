package com.supplychain.module.supplier.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 供应商上传素材请求 VO
 */
@Data
@Schema(description = "供应商上传素材请求")
public class SupplierMaterialUploadVO {

    @Schema(description = "素材URL")
    private String materialUrl;

    @Schema(description = "素材名称")
    private String materialName;
}
