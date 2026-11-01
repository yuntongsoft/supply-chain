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
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StoreAccountServiceImpl implements StoreAccountService {

    private final StoreAccountMapper storeAccountMapper;

    @Override
    public PageResult<StoreAccount> page(PageParam param, Long storeId) {
        Page<StoreAccount> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<StoreAccount> wrapper = new LambdaQueryWrapper<StoreAccount>()
                .eq(storeId != null, StoreAccount::getStoreId, storeId)
                .orderByDesc(StoreAccount::getCreateTime);
        Page<StoreAccount> result = storeAccountMapper.selectPage(page, wrapper);
        return PageResult.of(result.getRecords(), result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public StoreAccount getById(Long id) {
        return storeAccountMapper.selectById(id);
    }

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

    @Override
    public void update(StoreAccountUpdateVO vo) {
        StoreAccount account = new StoreAccount();
        account.setId(vo.getId());
        account.setContactName(vo.getContactName());
        account.setContactPhone(vo.getPhone());
        account.setRemark(vo.getRemark());
        storeAccountMapper.updateById(account);
    }

    @Override
    public void updateStatus(Long id, String status) {
        StoreAccount account = new StoreAccount();
        account.setId(id);
        account.setStatus(status);
        storeAccountMapper.updateById(account);
    }

    @Override
    public void resetPassword(Long id) {
        StoreAccount account = new StoreAccount();
        account.setId(id);
        account.setPassword(PasswordUtil.encode("123456"));
        storeAccountMapper.updateById(account);
    }
}
