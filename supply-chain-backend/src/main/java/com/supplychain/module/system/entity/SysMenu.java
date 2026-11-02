package com.supplychain.module.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 系统菜单 Entity
 *
 * @author supply-chain
 * @since 2026-06-10
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_menu")
public class SysMenu extends BaseEntity {

    /** 菜单主键，自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 父菜单 ID，0 表示顶级菜单 */
    private Long parentId;

    /** 菜单名称，展示在侧边栏与面包屑中 */
    private String menuName;

    /** 菜单编码，全局唯一，用于菜单识别与权限关联 */
    private String menuCode;

    /** 菜单类型：directory 目录、menu 菜单、button 按钮 */
    private String menuType;

    /** 前端图标组件名，如 Setting、User */
    private String icon;

    /** 前端路由路径，如 /system/user */
    private String path;

    /** 前端页面组件路径，目录与按钮类型为空 */
    private String component;

    /** 权限标识，如 system:user:view，后端用于接口鉴权 */
    private String permission;

    /** 同级菜单的排序号，升序展示 */
    private Integer sortOrder;

    /** 是否显示：0 显示、1 隐藏 */
    private String visible;

    /** 状态：0 启用、1 禁用 */
    private String status;

    /** 备注 */
    private String remark;


    /** 子菜单集合，非数据库字段，构建菜单树时填充 */
    @TableField(exist = false)
    private List<SysMenu> children;
}
