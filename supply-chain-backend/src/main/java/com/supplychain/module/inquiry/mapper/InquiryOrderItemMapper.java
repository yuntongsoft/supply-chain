package com.supplychain.module.inquiry.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 询价单明细 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-05
 */
@Mapper
public interface InquiryOrderItemMapper extends BaseMapper<InquiryOrderItem> {
}
