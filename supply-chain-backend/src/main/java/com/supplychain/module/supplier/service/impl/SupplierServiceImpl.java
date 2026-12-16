package com.supplychain.module.supplier.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.supplier.mapper.SupplierAccountMapper;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.supplier.service.SupplierService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 供应商 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-22
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierServiceImpl implements SupplierService {

    /** 供应商 Mapper，负责供应商档案的增删改查 */
    private final SupplierMapper supplierMapper;
    /** 供应商账号 Mapper，驳回或禁用时踢掉在线会话 */
    private final SupplierAccountMapper supplierAccountMapper;

    /**
     * 分页查询供应商，支持名称模糊、等级与状态过滤，按创建时间倒序
     *
     * @param param 分页参数
     * @param keyword 供应商名称关键词，模糊匹配
     * @param level 供应商等级
     * @param status 供应商状态，为空时不过滤
     * @return 供应商分页结果
     */
    @Override
    public PageResult<Supplier> page(PageParam param, String keyword, String level, Integer status) {
        Page<Supplier> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<Supplier> wrapper = new LambdaQueryWrapper<Supplier>()
                .like(keyword != null && !keyword.isEmpty(), Supplier::getSupplierName, keyword)
                .eq(level != null && !level.isEmpty(), Supplier::getLevel, level)
                .eq(status != null, Supplier::getStatus, status)
                .orderByDesc(Supplier::getCreateTime);
        Page<Supplier> result = supplierMapper.selectPage(page, wrapper);
        return PageResult.of(result.getRecords(), result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    /**
     * 按主键查询供应商档案
     *
     * @param id 供应商 ID
     * @return 供应商信息，不存在时返回 null
     */
    @Override
    public Supplier getById(Long id) {
        return supplierMapper.selectById(id);
    }

    /**
     * 新增供应商，编码为空时自动生成，入驻审核状态置为待审核，报价与中标次数清零
     *
     * @param supplier 供应商信息
     */
    @Override
    public void save(Supplier supplier) {
        // 如果前端没有提供供应商编码，自动生成
        if (supplier.getSupplierCode() == null || supplier.getSupplierCode().isEmpty()) {
            supplier.setSupplierCode(generateSupplierCode());
        }
        
        supplier.setAuditStatus(StatusEnum.AuditStatus.PENDING_AUDIT.getValue());
        supplier.setQuoteCount(0);
        supplier.setWinCount(0);
        supplierMapper.insert(supplier);
    }
    
    /**
     * 生成唯一的供应商编码
     * 格式：SUP + 年份后两位 + 月份 + 日期 + 4位随机数
     */
    private String generateSupplierCode() {
        String prefix = "SUP";
        String timestamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyMMdd"));
        String random = String.format("%04d", (int) (Math.random() * 10000));
        String code = prefix + timestamp + random;
        
        // 检查编码是否已存在，确保唯一性
        while (supplierMapper.exists(new LambdaQueryWrapper<Supplier>().eq(Supplier::getSupplierCode, code))) {
            random = String.format("%04d", (int) (Math.random() * 10000));
            code = prefix + timestamp + random;
        }
        
        return code;
    }

    /**
     * 按主键更新供应商档案，仅更新非空字段
     *
     * @param supplier 供应商信息，需携带 ID
     */
    @Override
    public void update(Supplier supplier) {
        supplierMapper.updateById(supplier);
    }

    /**
     * 入驻审核：通过则启用供应商并落下首次通过的入驻时刻，驳回则同步禁用并踢掉该供应商的全部在线账号，
     * 避免驳回后仍能凭旧会话或再次登录进入供应商端
     *
     * @param id 供应商 ID
     * @param status 审核结果：1-通过 2-驳回
     */
    @Override
    public void audit(Long id, String status) {
        Supplier existing = supplierMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException("供应商不存在");
        }
        boolean approved = StatusEnum.AuditStatus.APPROVED.getValue().equals(status);
        boolean rejected = StatusEnum.AuditStatus.REJECTED.getValue().equals(status);
        if (!approved && !rejected) {
            throw new BusinessException("审核结果只能是 1-通过 或 2-驳回");
        }
        Supplier supplier = new Supplier();
        supplier.setId(id);
        supplier.setAuditStatus(status);
        supplier.setStatus(approved
                ? StatusEnum.CommontStatus.ENABLED.getValue()
                : StatusEnum.CommontStatus.DISABLED.getValue());
        // 入驻时刻只在第一次通过时落下：事件时间写一次不回写，驳回后重新通过不该把上次的入驻挪到新月份
        if (approved && existing.getAuditTime() == null) {
            supplier.setAuditTime(LocalDateTime.now());
        }
        supplierMapper.updateById(supplier);

        if (rejected) {
            List<SupplierAccount> accounts = supplierAccountMapper.selectList(
                    new LambdaQueryWrapper<SupplierAccount>().eq(SupplierAccount::getSupplierId, id));
            accounts.forEach(account -> StpUtil.logout(account.getId(), "supplier"));
        }
        log.info("[供应商审核] id: {}, auditStatus: {}, status: {}", id, status, supplier.getStatus());
    }

    /**
     * 切换供应商启用状态
     *
     * @param id 供应商 ID
     * @param status 状态值：0-正常，1-禁用
     */
    @Override
    public void updateStatus(Long id, String status) {
        if (!StatusEnum.CommontStatus.ENABLED.getValue().equals(status)
                && !StatusEnum.CommontStatus.DISABLED.getValue().equals(status)) {
            throw new BusinessException("状态值不合法");
        }
        Supplier supplier = new Supplier();
        supplier.setId(id);
        supplier.setStatus(status);
        supplierMapper.updateById(supplier);
    }

    /**
     * 删除供应商，存在时执行逻辑删除
     *
     * @param id 供应商 ID
     */
    @Override
    public void delete(Long id) {
        log.info("[供应商删除] 删除供应商ID: {}", id);
        
        // 检查供应商是否存在
        Supplier supplier = supplierMapper.selectById(id);
        if (supplier == null) {
            throw new BusinessException("供应商不存在");
        }
        
        supplierMapper.deleteById(id);
        log.info("[供应商删除] 供应商ID: {} 删除成功", id);
    }
}
