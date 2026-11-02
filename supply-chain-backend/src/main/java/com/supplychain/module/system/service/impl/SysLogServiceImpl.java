package com.supplychain.module.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.system.dto.SysLogDTO;
import com.supplychain.module.system.entity.SysLog;
import com.supplychain.module.system.mapper.SysLogMapper;
import com.supplychain.module.system.service.SysLogService;
import com.supplychain.module.system.vo.SysLogQueryVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.stream.Collectors;

/**
 * 系统日志 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-04
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysLogServiceImpl implements SysLogService {

    /** 系统日志 Mapper，操作 sys_log 表 */
    private final SysLogMapper sysLogMapper;

    /**
     * 分页查询操作日志，各查询条件为空时不过滤，结果按操作时间倒序
     *
     * @param param 分页参数
     * @param queryVO 查询条件：来源、模块、操作人、操作类型与时间区间
     * @return 日志分页结果
     */
    @Override
    public PageResult<SysLogDTO> page(PageParam param, SysLogQueryVO queryVO) {
        log.info("[日志查询] source={}, module={}, operator={}, operationType={}, startTime={}, endTime={}", 
                queryVO.getSource(), queryVO.getModule(), queryVO.getOperator(), 
                queryVO.getOperationType(), queryVO.getStartTime(), queryVO.getEndTime());
        
        Page<SysLog> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<SysLog> wrapper = new LambdaQueryWrapper<SysLog>()
                .eq(queryVO.getSource() != null && !queryVO.getSource().isEmpty(), SysLog::getSource, queryVO.getSource())
                .eq(queryVO.getModule() != null && !queryVO.getModule().isEmpty(), SysLog::getModule, queryVO.getModule())
                .like(queryVO.getOperator() != null && !queryVO.getOperator().isEmpty(), SysLog::getOperatorName, queryVO.getOperator())
                .eq(queryVO.getOperationType() != null && !queryVO.getOperationType().isEmpty(), SysLog::getOperationType, queryVO.getOperationType())
                .ge(queryVO.getStartTime() != null, SysLog::getOperationTime, queryVO.getStartTime())
                .le(queryVO.getEndTime() != null, SysLog::getOperationTime, queryVO.getEndTime())
                .orderByDesc(SysLog::getOperationTime);
        Page<SysLog> result = sysLogMapper.selectPage(page, wrapper);
        
        log.info("[日志查询] 查询成功，总数: {}", result.getTotal());
        
        return PageResult.of(
                result.getRecords().stream()
                        .map(this::convertToDTO)
                        .collect(Collectors.toList()),
                result.getTotal(),
                param.getPageNum(),
                param.getPageSize()
        );
    }
    
    /**
     * 异步保存操作日志
     * 使用 @Async 实现异步记录，不影响主业务流程
     * 使用 REQUIRES_NEW 传播级别，确保日志独立事务
     *
     * @param sysLog 日志对象
     */
    @Override
    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveAsync(SysLog sysLog) {
        try {
            log.debug("[操作日志] 开始保存: module={}, type={}, operator={}", 
                sysLog.getModule(), sysLog.getOperationType(), sysLog.getOperatorName());
            
            // 设置创建时间（如果需要）
            if (sysLog.getCreateTime() == null) {
                sysLog.setCreateTime(LocalDateTime.now());
            }
            if (sysLog.getUpdateTime() == null) {
                sysLog.setUpdateTime(LocalDateTime.now());
            }
            
            sysLogMapper.insert(sysLog);
            
            log.debug("[操作日志] 保存成功: id={}", sysLog.getId());
            
        } catch (Exception e) {
            log.error("[操作日志] 保存失败: module={}, type={}", 
                sysLog.getModule(), sysLog.getOperationType(), e);
            // 不抛出异常，避免影响主业务
        }
    }

    /**
     * 将 SysLog 转换为 SysLogDTO
     */
    private SysLogDTO convertToDTO(SysLog entity) {
        SysLogDTO dto = new SysLogDTO();
        BeanUtils.copyProperties(entity, dto);
        return dto;
    }
}
