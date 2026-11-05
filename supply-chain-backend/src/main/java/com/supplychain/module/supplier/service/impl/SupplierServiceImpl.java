package com.supplychain.module.supplier.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.supplier.service.SupplierService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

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
     * 入驻审核：写入审核状态，审核结果为禁用（即驳回）时同步把供应商置为启用前的正常状态
     *
     * @param id 供应商 ID
     * @param status 审核结果，取 StatusEnum.CommontStatus
     */
    @Override
    public void audit(Long id, String status) {
        Supplier supplier = new Supplier();
        supplier.setId(id);
        supplier.setAuditStatus(status);
        if (StatusEnum.CommontStatus.DISABLED.getValue().equals(status)) {
            supplier.setStatus(StatusEnum.CommontStatus.ENABLED.getValue());
        }
        supplierMapper.updateById(supplier);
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
        
        // 执行删除
        supplierMapper.deleteById(id);
        log.info("[供应商删除] 供应商ID: {} 删除成功", id);
    }
}
