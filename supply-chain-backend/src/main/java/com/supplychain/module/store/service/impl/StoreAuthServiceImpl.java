package com.supplychain.module.store.service.impl;

import cn.dev33.satoken.stp.SaTokenInfo;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.enums.StatusEnum;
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
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StoreAuthServiceImpl implements StoreAuthService {

    private final StoreAccountMapper storeAccountMapper;
    private final StoreMapper storeMapper;

    @Override
    public StoreLoginDTO login(StoreLoginVO vo) {
        // 查询门店账号
        StoreAccount account = storeAccountMapper.selectOne(
                new LambdaQueryWrapper<StoreAccount>()
                        .eq(StoreAccount::getAccount, vo.getUsername()));
        if (account == null) {
            throw new BusinessException("LOGIN_FAILED", "账号或密码错误");
        }
        if (account.getStatus() != null &&  StatusEnum.CommontStatus.DISABLED.getValue().equals(account.getStatus())) {
            throw new BusinessException("ACCOUNT_DISABLED", "账号已被禁用，请联系管理员");
        }
        // 兼容新版 BCrypt 与旧版无盐 MD5 存量数据
        if (!PasswordUtil.matches(vo.getPassword(), account.getPassword())) {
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
        StpUtil.getSession().set("account", account);
        StpUtil.getSession().set("source", "store");  // 设置
        StpUtil.getSession().set("store", store);

        return StoreLoginDTO.builder()
                .token(tokenInfo.getTokenValue())
                .account(account)
                .store(store)
                .storeId(account.getStoreId())
                .build();
    }

    @Override
    public void logout() {
        StpUtil.logout();
    }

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
