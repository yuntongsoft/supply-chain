package com.supplychain.module.inquiry.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.entity.Quote;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 报价单 Mapper 接口
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Mapper
public interface QuoteMapper extends BaseMapper<Quote> {

    /**
     * 根据询价单ID和供应商ID查询报价单（包含明细）
     */
    QuoteDTO selectByInquiryAndSupplier(@Param("inquiryId") Long inquiryId, @Param("supplierId") Long supplierId);

    /**
     * 根据询价单ID查询所有报价单（包含明细）
     */
    List<QuoteDTO> selectByInquiryId(@Param("inquiryId") Long inquiryId);
}
