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
 *
 * @author supply-chain
 * @since 2026-07-03
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierAccountServiceImpl implements SupplierAccountService {

    /** 供应商账号 Mapper，负责供应商登录账号的读写 */
    private final SupplierAccountMapper supplierAccountMapper;

    /**
     * 分页查询供应商账号，可按所属供应商过滤，按创建时间倒序
     *
     * @param param 分页参数
     * @param supplierId 供应商 ID，为空时查询全部供应商
     * @return 供应商账号分页结果
     */
    @Override
    public PageResult<SupplierAccount> page(PageParam param, Long supplierId) {
        Page<SupplierAccount> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<SupplierAccount> wrapper = new LambdaQueryWrapper<SupplierAccount>()
                .eq(supplierId != null, SupplierAccount::getSupplierId, supplierId)
                .orderByDesc(SupplierAccount::getCreateTime);
        Page<SupplierAccount> result = supplierAccountMapper.selectPage(page, wrapper);
        return PageResult.of(result.getRecords(), result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 按主键查询供应商账号
     *
     * @param id 供应商账号 ID
     * @return 供应商账号，不存在时返回 null
     */
    @Override
    public SupplierAccount getById(Long id) {
        return supplierAccountMapper.selectById(id);
    }

    /**
     * 新增供应商账号，密码使用 BCrypt 加密后保存
     *
     * @param account 供应商账号，需携带所属供应商 ID、登录名与明文密码
     */
    @Override
    public void save(SupplierAccount account) {
        account.setPassword(PasswordUtil.encode(account.getPassword()));
        supplierAccountMapper.insert(account);
    }

    /**
     * 更新供应商账号资料，显式清空密码字段以避免覆盖已有密码
     *
     * @param account 供应商账号，需携带 ID
     */
    @Override
    public void update(SupplierAccount account) {
        account.setPassword(null);
        supplierAccountMapper.updateById(account);
    }

    /**
     * 切换账号启用状态
     *
     * @param id 供应商账号 ID
     * @param status 状态值：0-正常，1-禁用
     */
    @Override
    public void updateStatus(Long id, String status) {
        SupplierAccount account = new SupplierAccount();
        account.setId(id);
        account.setStatus(status);
        supplierAccountMapper.updateById(account);
    }

    /**
     * 将账号密码重置为默认值 123456（BCrypt 加密存储）
     *
     * @param id 供应商账号 ID
     */
    @Override
    public void resetPassword(Long id) {
        SupplierAccount account = new SupplierAccount();
        account.setId(id);
        account.setPassword(PasswordUtil.encode("123456"));
        supplierAccountMapper.updateById(account);
    }
}
