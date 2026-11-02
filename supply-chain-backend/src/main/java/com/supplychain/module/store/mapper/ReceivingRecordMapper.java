package com.supplychain.module.store.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.store.entity.ReceivingRecord;
import org.apache.ibatis.annotations.Mapper;

/**
 * 收货记录 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-05
 */
@Mapper
public interface ReceivingRecordMapper extends BaseMapper<ReceivingRecord> {
}
