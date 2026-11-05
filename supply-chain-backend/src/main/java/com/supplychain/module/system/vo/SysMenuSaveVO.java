package com.supplychain.module.system.vo;

import com.supplychain.common.validation.CreateGroup;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 菜单新增/编辑请求
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Data
public class SysMenuSaveVO {

    private Long id;

    private Long parentId;

    @NotBlank(message = "菜单名称不能为空")
    private String menuName;

    @NotBlank(message = "菜单编码不能为空", groups = CreateGroup.class)
    private String menuCode;

    private String menuType;

    private String icon;

    private String path;

    private String component;

    private String permission;

    private Integer sortOrder;

    @Pattern(regexp = "[01]", message = "显示状态取值不合法")
    private String visible;

    @Pattern(regexp = "[01]", message = "菜单状态取值不合法")
    private String status;

    private String remark;
}
