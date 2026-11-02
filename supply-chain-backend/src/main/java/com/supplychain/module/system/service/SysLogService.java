package com.supplychain.module.system.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.system.dto.SysLogDTO;
import com.supplychain.module.system.entity.SysLog;
import com.supplychain.module.system.vo.SysLogQueryVO;

import java.time.LocalDateTime;

/**
 * 系统日志 Service 接口
 *
 * @author supply-chain
 * @since 2026-06-03
 */
public interface SysLogService {

    /**
     * 分页查询系统日志
     *
     * @param param 分页参数
     * @param queryVO 查询参数
     * @return 分页结果
     */
    PageResult<SysLogDTO> page(PageParam param, SysLogQueryVO queryVO);
    
    /**
     * 异步保存操作日志
     * 使用 @Async 注解实现异步记录，不影响主业务流程
     *
     * @param sysLog 日志对象
     */
    void saveAsync(SysLog sysLog);
}
