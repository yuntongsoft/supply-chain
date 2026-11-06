package com.supplychain.module.supplier.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.util.PasswordUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.supplier.mapper.SupplierAccountMapper;
import com.supplychain.module.supplier.service.SupplierAccountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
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
        boolean exists = supplierAccountMapper.selectCount(
                new LambdaQueryWrapper<SupplierAccount>().eq(SupplierAccount::getAccount, account.getAccount())) > 0;
        if (exists) {
            throw new BusinessException("账号已存在");
        }
        account.setPassword(PasswordUtil.encode(account.getPassword()));
        try {
            supplierAccountMapper.insert(account);
        } catch (DuplicateKeyException e) {
            throw new BusinessException("账号已存在");
        }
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
        if (!StatusEnum.CommontStatus.ENABLED.getValue().equals(status)
                && !StatusEnum.CommontStatus.DISABLED.getValue().equals(status)) {
            throw new BusinessException("状态值不合法");
        }
        SupplierAccount account = new SupplierAccount();
        account.setId(id);
        account.setStatus(status);
        supplierAccountMapper.updateById(account);

        if (StatusEnum.CommontStatus.DISABLED.getValue().equals(status)) {
            StpUtil.logout(id, "supplier");
        }
    }

    /**
     * 将账号密码重置为随机密码（BCrypt 加密存储）
     *
     * @param id 供应商账号 ID
     * @return 本次生成的明文密码，仅在当前响应中返回一次
     */
    @Override
    public String resetPassword(Long id) {
        String rawPassword = PasswordUtil.randomPassword();
        SupplierAccount account = new SupplierAccount();
        account.setId(id);
        account.setPassword(PasswordUtil.encode(rawPassword));
        supplierAccountMapper.updateById(account);
        StpUtil.logout(id, "supplier");
        return rawPassword;
    }
}
