package com.supplychain.module.store.service.impl;

import cn.dev33.satoken.stp.SaTokenInfo;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.security.LoginAttemptGuard;
import com.supplychain.common.util.PasswordUtil;
import com.supplychain.module.store.dto.StoreLoginDTO;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.store.mapper.StoreAccountMapper;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.store.service.StoreAuthService;
import com.supplychain.module.store.vo.StoreChangePasswordVO;
import com.supplychain.module.store.vo.StoreLoginVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 门店认证 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-18
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StoreAuthServiceImpl implements StoreAuthService {

    /** 门店账号 Mapper，用于按登录名查账号及更新密码 */
    private final StoreAccountMapper storeAccountMapper;
    /** 门店 Mapper，用于校验账号所属门店是否存在且未被禁用 */
    private final StoreMapper storeMapper;
    /** 登录失败次数限制 */
    private final LoginAttemptGuard loginAttemptGuard;

    /**
     * 门店账号登录：校验账号状态与密码（兼容旧版 MD5 并自动升级为 BCrypt），
     * 再校验门店可用性、登录 Sa-Token（loginType 为 store）并写入会话。
     *
     * @param vo 登录参数，含登录名与明文密码
     * @return 登录结果，含令牌、账号信息与所属门店信息
     */
    @Override
    public StoreLoginDTO login(StoreLoginVO vo) {
        loginAttemptGuard.checkAllowed("store", vo.getUsername());
        // 查询门店账号
        StoreAccount account = storeAccountMapper.selectOne(
                new LambdaQueryWrapper<StoreAccount>()
                        .eq(StoreAccount::getAccount, vo.getUsername()));
        if (account == null) {
            loginAttemptGuard.recordFailure("store", vo.getUsername());
            throw new BusinessException("LOGIN_FAILED", "账号或密码错误");
        }
        if (account.getStatus() != null &&  StatusEnum.CommontStatus.DISABLED.getValue().equals(account.getStatus())) {
            throw new BusinessException("ACCOUNT_DISABLED", "账号已被禁用，请联系管理员");
        }
        // 兼容新版 BCrypt 与旧版无盐 MD5 存量数据
        if (!PasswordUtil.matches(vo.getPassword(), account.getPassword())) {
            loginAttemptGuard.recordFailure("store", vo.getUsername());
            throw new BusinessException("LOGIN_FAILED", "账号或密码错误");
        }
        // 存量 MD5 密码自动升级为 BCrypt（仅当本次输入为明文时）
        if (PasswordUtil.shouldUpgrade(vo.getPassword(), account.getPassword())) {
            StoreAccount upgrade = new StoreAccount();
            upgrade.setId(account.getId());
            upgrade.setPassword(PasswordUtil.encode(vo.getPassword()));
            storeAccountMapper.updateById(upgrade);
            log.info("[门店登录] 旧版密码哈希已升级为BCrypt, accountId: {}", account.getId());
        }
        // 获取门店信息
        Store store = storeMapper.selectById(account.getStoreId());
        if(store== null){
            throw new BusinessException("STORE_NOT_FOUND", "门店不存在");
        }
        if(StatusEnum.CommontStatus.DISABLED.getValue().equals(store.getStatus())){
            throw new BusinessException("STORE_DISABLED", "门店已被禁用，请联系管理员");
        }
        // Sa-Token 登录，loginType = "store"
        StpUtil.login(account.getId(), "store");
        SaTokenInfo tokenInfo = StpUtil.getTokenInfo();



        // 将用户信息放入会话
        StpUtil.getTokenSession().set("account", account);
        StpUtil.getTokenSession().set("source", "store");  // 设置
        StpUtil.getTokenSession().set("store", store);

        loginAttemptGuard.clear("store", vo.getUsername());
        // 响应体中不能带出密码哈希，会话中保留完整账号供后续业务使用
        StoreAccount safeAccount = BeanUtil.copyProperties(account, StoreAccount.class);
        safeAccount.setPassword(null);
        return StoreLoginDTO.builder()
                .token(tokenInfo.getTokenValue())
                .account(safeAccount)
                .store(store)
                .storeId(account.getStoreId())
                .build();
    }

    /** 注销当前门店登录会话 */
    @Override
    public void logout() {
        StpUtil.logout();
    }

    /**
     * 修改当前登录门店账号的密码，校验旧密码与两次新密码一致性后以 BCrypt 存储
     *
     * @param vo 修改密码参数，含旧密码、新密码与确认密码
     */
    @Override
    public void changePassword(StoreChangePasswordVO vo) {
        // 获取当前登录的门店账号ID
        Long accountId = StpUtil.getLoginIdAsLong();
        
        // 查询账号信息
        StoreAccount account = storeAccountMapper.selectById(accountId);
        if (account == null) {
            throw new BusinessException("ACCOUNT_NOT_FOUND", "账号不存在");
        }
        
        // 校验旧密码（兼容旧版 MD5 存量数据）
        if (!PasswordUtil.matches(vo.getOldPassword(), account.getPassword())) {
            throw new BusinessException("OLD_PASSWORD_ERROR", "旧密码错误");
        }
        
        // 验证新密码和确认密码是否一致
        if (!vo.getNewPassword().equals(vo.getConfirmPassword())) {
            throw new BusinessException("PASSWORD_MISMATCH", "新密码与确认密码不一致");
        }
        
        // 新密码统一使用 BCrypt 加盐存储
        StoreAccount updateAccount = new StoreAccount();
        updateAccount.setId(accountId);
        updateAccount.setPassword(PasswordUtil.encode(vo.getNewPassword()));
        storeAccountMapper.updateById(updateAccount);
        
        log.info("门店账号修改密码成功, accountId: {}", accountId);
    }
}
