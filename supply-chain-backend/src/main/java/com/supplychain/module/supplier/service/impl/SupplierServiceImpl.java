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
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierServiceImpl implements SupplierService {

    private final SupplierMapper supplierMapper;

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

    @Override
    public Supplier getById(Long id) {
        return supplierMapper.selectById(id);
    }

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

    @Override
    public void update(Supplier supplier) {
        supplierMapper.updateById(supplier);
    }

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

    @Override
    public void updateStatus(Long id, String status) {
        Supplier supplier = new Supplier();
        supplier.setId(id);
        supplier.setStatus(status);
        supplierMapper.updateById(supplier);
    }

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
