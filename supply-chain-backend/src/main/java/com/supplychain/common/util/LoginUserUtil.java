package com.supplychain.common.util;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.system.entity.SysUser;

/**
 * 当前登录用户工具类
 * 封装 Sa-Token 常用操作，方便获取当前登录用户信息
 *
 * @author supply-chain
 * @since 2026-05-13
 */
public class LoginUserUtil {

    private LoginUserUtil() {
        // 工具类，私有构造
    }

    /**
     * 获取当前登录用户ID
     *
     * @return 用户ID
     */
    public static Long getUserId() {
        return StpUtil.getLoginIdAsLong();
    }

    /**
     * 获取当前登录用户Token值
     *
     * @return token字符串
     */
    public static String getToken() {
        return StpUtil.getTokenValue();
    }

    /**
     * 判断当前是否已登录
     *
     * @return true-已登录 false-未登录
     */
    public static boolean isLoggedIn() {
        return StpUtil.isLogin();
    }

    /**
     * 获取当前登录用户的角色信息（从Session中获取）
     *
     * @return 角色编码
     */
    public static String getRoleCode() {
        return (String) StpUtil.getTokenSession().get("roleCode");
    }

    /**
     * 获取当前登录用户信息（从Session中获取）
     *
     * @return SysUser对象
     */
    public static SysUser getUser() {
        return (SysUser) StpUtil.getTokenSession().get("user");
    }

    /**
     * 判断当前用户是否拥有指定角色
     *
     * @param roleCode 角色编码
     * @return true-拥有 false-不拥有
     */
    public static boolean hasRole(String roleCode) {
        return StpUtil.hasRole(roleCode);
    }

    /**
     * 判断当前用户是否拥有指定权限
     *
     * @param permission 权限标识
     * @return true-拥有 false-不拥有
     */
    public static boolean hasPermission(String permission) {
        return StpUtil.hasPermission(permission);
    }

    /**
     * 获取当前登录用户的来源（从Session中获取）
     * 可能的值：admin-管理后台, store-门店小程序, supplier-供应商小程序
     *
     * @return 用户来源，默认为 admin
     */
    public static String getSource() {
        String source = (String) StpUtil.getTokenSession().get("source");
        return source != null ? source : "admin";
    }
    
    /**
     * 获取当前登录用户的用户名/账号
     * 支持多端：管理后台、门店小程序、供应商小程序
     *
     * @return 用户名/账号，未登录返回 null
     */
    public static String getUsername() {
        if (!StpUtil.isLogin()) {
            return null;
        }

        String source = getSource();

        if ("admin".equals(source)) {
            SysUser user = getUser();
            return user != null ? user.getUsername() : null;
        }

        Object account = StpUtil.getTokenSession().get("account");
        if ("store".equals(source) && account instanceof StoreAccount storeAccount) {
            return storeAccount.getAccount();
        }
        if ("supplier".equals(source) && account instanceof SupplierAccount supplierAccount) {
            return supplierAccount.getAccount();
        }

        return null;
    }

    /**
     * 当前操作人ID，未登录返回 null
     *
     * @return 用户/账号ID
     */
    public static Long getOperatorId() {
        return isLoggedIn() ? getUserId() : null;
    }

    /**
     * 当前操作人名称：管理端取实名，门店/供应商端 Session 没有 SysUser，退回账号名
     *
     * @return 操作人名称，都取不到返回空串
     */
    public static String getOperatorName() {
        if (!isLoggedIn()) {
            return "";
        }
        SysUser user = getUser();
        if (user != null && user.getRealName() != null && !user.getRealName().isBlank()) {
            return user.getRealName();
        }
        String username = getUsername();
        return username == null ? "" : username;
    }
}