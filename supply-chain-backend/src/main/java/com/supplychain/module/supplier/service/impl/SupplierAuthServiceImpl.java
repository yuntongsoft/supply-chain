package com.supplychain.module.supplier.service.impl;

import cn.dev33.satoken.stp.SaTokenInfo;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.security.LoginAttemptGuard;
import com.supplychain.common.util.PasswordUtil;
import com.supplychain.module.supplier.dto.SupplierLoginDTO;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.supplier.mapper.SupplierAccountMapper;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.supplier.service.SupplierAuthService;
import com.supplychain.module.supplier.vo.SupplierChangePasswordVO;
import com.supplychain.module.supplier.vo.SupplierLoginVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 供应商认证 Service 实现
 * 处理供应商账号登录、登出、获取信息、修改密码等认证相关业务逻辑
 *
 * @author supply-chain
 * @since 2026-06-02
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierAuthServiceImpl implements SupplierAuthService {

    /** 供应商账号 Mapper，用于按登录名查账号、升级密码哈希 */
    private final SupplierAccountMapper supplierAccountMapper;
    /** 供应商 Mapper，用于校验供应商是否存在且未禁用并写入会话 */
    private final SupplierMapper supplierMapper;
    /** 登录失败次数限制 */
    private final LoginAttemptGuard loginAttemptGuard;

    /**
     * 供应商账号登录
     *
     * @param vo 登录请求，包含 username 和 password
     * @return 登录结果，包含 token、账号信息、供应商信息
     */
    @Override
    public SupplierLoginDTO login(SupplierLoginVO vo) {
        log.info("[供应商登录] 开始登录流程, username: {}", vo.getUsername());
        loginAttemptGuard.checkAllowed("supplier", vo.getUsername());

        SupplierAccount account = querySupplierAccount(vo.getUsername());

        //验证账号状态
        validateAccountStatus(account);

        //验证密码
        validatePassword(vo.getUsername(), vo.getPassword(), account.getPassword());
        // 存量 MD5 密码自动升级为 BCrypt（仅当本次输入为明文时）
        if (PasswordUtil.shouldUpgrade(vo.getPassword(), account.getPassword())) {
            SupplierAccount upgrade = new SupplierAccount();
            upgrade.setId(account.getId());
            upgrade.setPassword(PasswordUtil.encode(vo.getPassword()));
            supplierAccountMapper.updateById(upgrade);
            log.info("[供应商登录] 旧版密码哈希已升级为BCrypt, accountId: {}", account.getId());
        }
        Supplier supplier = getSupplierInfo(account.getSupplierId());

        if(supplier == null) {
            log.warn("[供应商登录] 供应商不存在, supplierId: {}", account.getSupplierId());
            throw new BusinessException("NOT_FOUND", "供应商不存在");
        }
        if(supplier.getStatus() != null && StatusEnum.CommontStatus.DISABLED.getValue().equals(supplier.getStatus())){
            log.warn("[供应商登录] 供应商已禁用, supplierId: {}", account.getSupplierId());
            throw new BusinessException("NOT_FOUND", "供应商不存在");
        }
        if(StatusEnum.AuditStatus.REJECTED.getValue().equals(supplier.getAuditStatus())
                || StatusEnum.AuditStatus.WITHDRAWN.getValue().equals(supplier.getAuditStatus())){
            log.warn("[供应商登录] 入驻审核未通过, supplierId: {}, auditStatus: {}",
                    account.getSupplierId(), supplier.getAuditStatus());
            throw new BusinessException("NOT_FOUND", "供应商不存在");
        }
        SaTokenInfo tokenInfo = executeLogin(account.getId());
        setupSession(account, supplier);

        SupplierLoginDTO result = buildLoginResponse(tokenInfo, account, supplier);
        loginAttemptGuard.clear("supplier", vo.getUsername());

        log.info("[供应商登录] 登录成功, account: {}, supplierId: {}", vo.getUsername(), account.getSupplierId());
        return result;
    }

    /**
     * 供应商账号登出
     */
    @Override
    public void logout() {
        log.info("[供应商登出] 执行登出操作");
        StpUtil.logout();
        log.info("[供应商登出] 登出成功");
    }

    /**
     * 获取当前登录的供应商信息
     *
     * @return 供应商详细信息
     */
    @Override
    public Supplier getCurrentSupplier() {
        Supplier supplier = (Supplier) StpUtil.getTokenSession().get("supplier");
        if (supplier == null) {
            log.warn("[获取供应商信息] 未登录或会话已过期");
            throw new BusinessException("NOT_LOGIN", "未登录或登录已过期");
        }
        return supplier;
    }

    /**
     * 修改密码
     *
     * @param vo 修改密码参数，包含旧密码、新密码、确认密码
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(SupplierChangePasswordVO vo) {
        log.info("[修改密码] 开始修改密码流程");

        SupplierAccount account = getCurrentAccount();

        //验证旧密码
        validateOldPassword(vo.getOldPassword(), account.getPassword());

        //验证新密码一致性
        validateNewPasswordConsistency(vo.getNewPassword(), vo.getConfirmPassword());

        updatePassword(account.getId(), vo.getNewPassword());
        StpUtil.logout(account.getId(), "supplier");

        log.info("[修改密码] 修改成功, accountId: {}", account.getId());
    }

    // 私有方法

    /**
     * 查询供应商账号
     *
     * @param username 账号
     * @return 供应商账号信息
     */
    private SupplierAccount querySupplierAccount(String username) {
        SupplierAccount account = supplierAccountMapper.selectOne(
                new LambdaQueryWrapper<SupplierAccount>()
                        .eq(SupplierAccount::getAccount, username));

        if (account == null) {
            log.warn("[查询供应商账号] 账号不存在, username: {}", username);
            loginAttemptGuard.recordFailure("supplier", username);
            throw new BusinessException("AUTH_ERROR", "账号或密码错误");
        }

        return account;
    }

    /**
     * 验证账号状态
     *
     * @param account 供应商账号
     */
    private void validateAccountStatus(SupplierAccount account) {
        if (account.getStatus() != null && StatusEnum.CommontStatus.DISABLED.getValue().equals(account.getStatus())) {
            log.warn("[验证账号状态] 账号已被禁用, accountId: {}", account.getId());
            throw new BusinessException("ACCOUNT_DISABLED", "账号已被禁用，请联系管理员");
        }
    }

    /**
     * 验证密码，兼容新版 BCrypt 与旧版无盐 MD5 存量数据
     *
     * @param username          登录账号
     * @param rawPassword       前端上送的密码
     * @param encryptedPassword 数据库中存储的密码哈希
     */
    private void validatePassword(String username, String rawPassword, String encryptedPassword) {
        if (!PasswordUtil.matches(rawPassword, encryptedPassword)) {
            log.warn("[验证密码] 密码错误");
            loginAttemptGuard.recordFailure("supplier", username);
            throw new BusinessException("AUTH_ERROR", "账号或密码错误");
        }
    }

    /**
     * 执行登录
     *
     * @param accountId 账号ID
     * @return Token 信息
     */
    private SaTokenInfo executeLogin(Long accountId) {
        StpUtil.login(accountId, "supplier");
        SaTokenInfo tokenInfo = StpUtil.getTokenInfo();

        StpUtil.getTokenSession().set("source", "supplier");

        return tokenInfo;
    }

    /**
     * 获取供应商信息
     *
     * @param supplierId 供应商ID
     * @return 供应商详细信息
     */
    private Supplier getSupplierInfo(Long supplierId) {
        Supplier supplier = supplierMapper.selectById(supplierId);
        if (supplier == null) {
            log.error("[获取供应商信息] 供应商不存在, supplierId: {}", supplierId);
            throw new BusinessException("DATA_NOT_FOUND", "供应商信息不存在");
        }
        return supplier;
    }

    /**
     * 设置会话信息
     *
     * @param account  供应商账号
     * @param supplier 供应商信息
     */
    private void setupSession(SupplierAccount account, Supplier supplier) {
        StpUtil.getTokenSession().set("account", account);
        StpUtil.getTokenSession().set("supplier", supplier);
    }

    /**
     * 构建登录响应数据
     *
     * @param tokenInfo Token 信息
     * @param account   供应商账号
     * @param supplier  供应商信息
     * @return 登录响应 DTO
     */
    private SupplierLoginDTO buildLoginResponse(SaTokenInfo tokenInfo, SupplierAccount account, Supplier supplier) {
        // 响应体中不能带出密码哈希，会话中保留完整账号供后续业务使用
        SupplierAccount safeAccount = BeanUtil.copyProperties(account, SupplierAccount.class);
        safeAccount.setPassword(null);
        return SupplierLoginDTO.builder()
                .token(tokenInfo.getTokenValue())
                .account(safeAccount)
                .supplier(supplier)
                .supplierName(supplier.getSupplierName())
                .level(supplier.getLevel())
                .performanceScore(supplier.getPerformanceScore())
                .supplierId(account.getSupplierId())
                .build();
    }

    /**
     * 获取当前登录的供应商账号
     *
     * @return 供应商账号
     */
    private SupplierAccount getCurrentAccount() {
        SupplierAccount account = (SupplierAccount) StpUtil.getTokenSession().get("account");
        if (account == null) {
            log.warn("[获取当前账号] 未登录或会话已过期");
            throw new BusinessException("NOT_LOGIN", "未登录或登录已过期");
        }
        return account;
    }

    /**
     * 验证旧密码
     * 前端已对密码进行MD5加密，直接比对即可
     *
     * @param oldPassword       前端加密后的密码（MD5）
     * @param encryptedPassword 数据库中加密后的密码
     */
    private void validateOldPassword(String oldPassword, String encryptedPassword) {
        if (!PasswordUtil.matches(oldPassword, encryptedPassword)) {
            log.warn("[验证旧密码] 密码错误");
            throw new BusinessException("PASSWORD_ERROR", "旧密码错误");
        }
    }

    /**
     * 验证新密码一致性
     *
     * @param newPassword     新密码
     * @param confirmPassword 确认密码
     */
    private void validateNewPasswordConsistency(String newPassword, String confirmPassword) {
        if (!newPassword.equals(confirmPassword)) {
            log.warn("[验证新密码一致性] 两次输入不一致");
            throw new BusinessException("PARAM_ERROR", "两次输入的新密码不一致");
        }
    }

    /**
     * 更新密码
     * 前端已对密码进行MD5加密，直接存储即可
     *
     * @param accountId   账号ID
     * @param newPassword 前端加密后的新密码（MD5）
     */
    private void updatePassword(Long accountId, String newPassword) {
        SupplierAccount updateAccount = new SupplierAccount();
        updateAccount.setId(accountId);
        // 新密码统一使用 BCrypt 加盐存储
        updateAccount.setPassword(PasswordUtil.encode(newPassword));
        supplierAccountMapper.updateById(updateAccount);
    }
}
