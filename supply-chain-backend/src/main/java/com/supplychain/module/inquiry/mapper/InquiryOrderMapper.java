package com.supplychain.module.inquiry.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import org.apache.ibatis.annotations.Mapper;

/**
 * 询价单 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Mapper
public interface InquiryOrderMapper extends BaseMapper<InquiryOrder> {
}
