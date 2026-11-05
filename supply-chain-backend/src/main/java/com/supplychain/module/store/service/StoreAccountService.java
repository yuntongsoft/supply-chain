package com.supplychain.module.store.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.store.vo.StoreAccountSaveVO;
import com.supplychain.module.store.vo.StoreAccountUpdateVO;

/**
 * 门店账号 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-16
 */
public interface StoreAccountService {

    /**
     * 分页查询门店账号
     */
    PageResult<StoreAccount> page(PageParam param, Long storeId);

    /**
     * 根据ID获取账号
     */
    StoreAccount getById(Long id);

    /**
     * 新增门店账号
     */
    void save(StoreAccountSaveVO vo);

    /**
     * 更新门店账号
     */
    void update(StoreAccountUpdateVO vo);

    /**
     * 更新账号状态
     */
    void updateStatus(Long id, String status);

    /**
     * 重置密码为随机密码
     *
     * @param id 账号 ID
     * @return 生成的明文密码，仅用于本次返回给管理员
     */
    String resetPassword(Long id);
}
