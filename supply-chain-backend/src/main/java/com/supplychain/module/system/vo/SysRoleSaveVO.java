package com.supplychain.module.system.vo;

import com.supplychain.common.validation.CreateGroup;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 角色新增/编辑请求
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Data
public class SysRoleSaveVO {

    private Long id;

    @NotBlank(message = "角色名称不能为空")
    private String roleName;

    @NotBlank(message = "角色编码不能为空", groups = CreateGroup.class)
    private String roleCode;

    private String description;

    @Pattern(regexp = "[01]", message = "角色状态取值不合法")
    private String status;

    private Integer sortOrder;
}
