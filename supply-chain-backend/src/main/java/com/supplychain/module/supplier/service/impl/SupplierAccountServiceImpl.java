package com.supplychain.module.supplier.service.impl;

import com.supplychain.common.util.PasswordUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.supplier.mapper.SupplierAccountMapper;
import com.supplychain.module.supplier.service.SupplierAccountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 供应商账号 Service 实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierAccountServiceImpl implements SupplierAccountService {

    private final SupplierAccountMapper supplierAccountMapper;

    @Override
    public PageResult<SupplierAccount> page(PageParam param, Long supplierId) {
        Page<SupplierAccount> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<SupplierAccount> wrapper = new LambdaQueryWrapper<SupplierAccount>()
                .eq(supplierId != null, SupplierAccount::getSupplierId, supplierId)
                .orderByDesc(SupplierAccount::getCreateTime);
        Page<SupplierAccount> result = supplierAccountMapper.selectPage(page, wrapper);
        return PageResult.of(result.getRecords(), result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public SupplierAccount getById(Long id) {
        return supplierAccountMapper.selectById(id);
    }

    @Override
    public void save(SupplierAccount account) {
        account.setPassword(PasswordUtil.encode(account.getPassword()));
        supplierAccountMapper.insert(account);
    }

    @Override
    public void update(SupplierAccount account) {
        account.setPassword(null);
        supplierAccountMapper.updateById(account);
    }

    @Override
    public void updateStatus(Long id, String status) {
        SupplierAccount account = new SupplierAccount();
        account.setId(id);
        account.setStatus(status);
        supplierAccountMapper.updateById(account);
    }

    @Override
    public void resetPassword(Long id) {
        SupplierAccount account = new SupplierAccount();
        account.setId(id);
        account.setPassword(PasswordUtil.encode("123456"));
        supplierAccountMapper.updateById(account);
    }
}
