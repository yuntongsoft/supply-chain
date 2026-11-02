package com.supplychain.module.store.service.impl;

import com.supplychain.common.util.PasswordUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.store.mapper.StoreAccountMapper;
import com.supplychain.module.store.service.StoreAccountService;
import com.supplychain.module.store.vo.StoreAccountSaveVO;
import com.supplychain.module.store.vo.StoreAccountUpdateVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 门店账号 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StoreAccountServiceImpl implements StoreAccountService {

    /** 门店账号 Mapper，负责门店登录账号的读写 */
    private final StoreAccountMapper storeAccountMapper;

    /**
     * 分页查询门店账号，可按所属门店过滤，按创建时间倒序
     *
     * @param param 分页参数
     * @param storeId 门店 ID，为空时查询全部门店
     * @return 门店账号分页结果
     */
    @Override
    public PageResult<StoreAccount> page(PageParam param, Long storeId) {
        Page<StoreAccount> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<StoreAccount> wrapper = new LambdaQueryWrapper<StoreAccount>()
                .eq(storeId != null, StoreAccount::getStoreId, storeId)
                .orderByDesc(StoreAccount::getCreateTime);
        Page<StoreAccount> result = storeAccountMapper.selectPage(page, wrapper);
        return PageResult.of(result.getRecords(), result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 按主键查询门店账号
     *
     * @param id 门店账号 ID
     * @return 门店账号，不存在时返回 null
     */
    @Override
    public StoreAccount getById(Long id) {
        return storeAccountMapper.selectById(id);
    }

    /**
     * 新增门店账号，密码使用 BCrypt 加密后保存
     *
     * @param vo 门店账号新增参数，含所属门店、登录名、密码与联系人信息
     */
    @Override
    public void save(StoreAccountSaveVO vo) {
        StoreAccount account = new StoreAccount();
        account.setStoreId(vo.getStoreId());
        account.setAccount(vo.getUsername());
        account.setPassword(PasswordUtil.encode(vo.getPassword()));
        account.setContactName(vo.getContactName());
        account.setContactPhone(vo.getPhone());
        account.setRemark(vo.getRemark());
        // MyBatis-Plus 自动设置 deleted = 0，无需手动指定
        storeAccountMapper.insert(account);
    }

    /**
     * 修改门店账号的联系人信息，不涉及登录名与密码
     *
     * @param vo 门店账号修改参数，需携带账号 ID
     */
    @Override
    public void update(StoreAccountUpdateVO vo) {
        StoreAccount account = new StoreAccount();
        account.setId(vo.getId());
        account.setContactName(vo.getContactName());
        account.setContactPhone(vo.getPhone());
        account.setRemark(vo.getRemark());
        storeAccountMapper.updateById(account);
    }

    /**
     * 切换账号启用状态
     *
     * @param id 门店账号 ID
     * @param status 状态值，取 StatusEnum.CommontStatus，ENABLED 为启用、DISABLED 为禁用
     */
    @Override
    public void updateStatus(Long id, String status) {
        StoreAccount account = new StoreAccount();
        account.setId(id);
        account.setStatus(status);
        storeAccountMapper.updateById(account);
    }

    /**
     * 将账号密码重置为默认值 123456（BCrypt 加密存储）
     *
     * @param id 门店账号 ID
     */
    @Override
    public void resetPassword(Long id) {
        StoreAccount account = new StoreAccount();
        account.setId(id);
        account.setPassword(PasswordUtil.encode("123456"));
        storeAccountMapper.updateById(account);
    }
}
