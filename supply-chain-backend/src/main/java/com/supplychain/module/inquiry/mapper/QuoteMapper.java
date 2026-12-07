package com.supplychain.module.inquiry.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.dto.SupplierResponseSampleDTO;
import com.supplychain.module.inquiry.entity.Quote;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.Collection;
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

    /**
     * 历史报价响应样本：同一 (supplier_id, inquiry_id) 在 quote 上被唯一索引挡住，只会有一行活记录，
     * 因此一次响应就是一个样本。类目过滤必须用 EXISTS 而不是 JOIN inquiry_order_item——
     * 一张询价单里 3 个同类目明细会经 JOIN 变成 3 行，同一次响应被重复计入，P90 会偏向多明细的那几张单。
     */
    @Select({"<script>",
            "SELECT q.inquiry_id AS inquiryId, q.supplier_id AS supplierId,",
            "io.create_time AS inquiryCreateTime, q.quote_submit_time AS submitTime",
            "FROM quote q",
            "JOIN inquiry_order io ON io.id = q.inquiry_id AND io.deleted = 0",
            "WHERE q.deleted = 0 AND q.quote_submit_time IS NOT NULL",
            "AND io.create_time &gt;= #{since}",
            "AND q.supplier_id IN",
            "<foreach collection='supplierIds' item='supplierId' open='(' separator=',' close=')'>",
            "#{supplierId}",
            "</foreach>",
            "AND EXISTS (SELECT 1 FROM inquiry_order_item it",
            "JOIN product pr ON pr.id = it.product_id AND pr.deleted = 0",
            "WHERE it.inquiry_id = q.inquiry_id AND it.deleted = 0",
            "AND pr.category_id = #{categoryId})",
            "</script>"})
    List<SupplierResponseSampleDTO> selectResponseSamples(@Param("since") LocalDateTime since,
                                                         @Param("supplierIds") Collection<Long> supplierIds,
                                                         @Param("categoryId") Long categoryId);
}
