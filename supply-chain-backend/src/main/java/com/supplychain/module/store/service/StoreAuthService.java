package com.supplychain.module.store.service;

import com.supplychain.module.store.dto.StoreLoginDTO;
import com.supplychain.module.store.vo.StoreChangePasswordVO;
import com.supplychain.module.store.vo.StoreLoginVO;

/**
 * 门店认证 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-15
 */
public interface StoreAuthService {

    /**
     * 门店账号登录
     * @param vo 登录请求
     * @return 登录结果
     */
    StoreLoginDTO login(StoreLoginVO vo);

    /**
     * 登出
     */
    void logout();

    /**
     * 修改密码
     * @param vo 修改密码请求
     */
    void changePassword(StoreChangePasswordVO vo);
}
