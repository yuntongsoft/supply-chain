package com.supplychain.module.inquiry.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.inquiry.entity.QuoteItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 报价明细 Mapper 接口
 */
@Mapper
public interface QuoteItemMapper extends BaseMapper<QuoteItem> {
}
