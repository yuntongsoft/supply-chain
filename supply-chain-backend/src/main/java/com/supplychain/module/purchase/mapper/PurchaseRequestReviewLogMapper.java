package com.supplychain.module.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.purchase.entity.PurchaseRequestReviewLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 要货单审核日志 Mapper 接口
 */
@Mapper
public interface PurchaseRequestReviewLogMapper extends BaseMapper<PurchaseRequestReviewLog> {
}
