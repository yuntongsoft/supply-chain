package com.supplychain.module.inquiry.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.module.inquiry.dto.InquiryOrderDetailDTO;
import com.supplychain.module.inquiry.dto.InquiryOrderItemDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.entity.Quote;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 询价单实体与 DTO 转换、列表查询条件构建
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Component
@RequiredArgsConstructor
public class InquiryOrderConverter {

    /** 询价单明细 Mapper */
    private final InquiryOrderItemMapper inquiryOrderItemMapper;
    /** 报价单 Mapper */
    private final QuoteMapper quoteMapper;

    /**
     * 将 InquiryOrder 转换为 InquiryOrderDetailDTO（含明细）
     */
    public InquiryOrderDetailDTO convertToDetailDTOWithItems(InquiryOrder order) {
        InquiryOrderDetailDTO dto = convertToDetailDTO(order);
        
        // 查询明细
        List<InquiryOrderItem> items = inquiryOrderItemMapper.selectList(
                new LambdaQueryWrapper<InquiryOrderItem>()
                        .eq(InquiryOrderItem::getInquiryId, order.getId()));
        
        List<InquiryOrderItemDTO> itemDTOs = items.stream()
                .map(this::convertToItemDTO)
                .collect(Collectors.toList());
        
        dto.setItems(itemDTOs);
        dto.setProductCount(items.size());
        
        // 获取报价数量
        Long quoteCount = quoteMapper.selectCount(
                new LambdaQueryWrapper<Quote>()
                        .eq(Quote::getInquiryId, order.getId()));
        dto.setQuoteCount(quoteCount.intValue());
        
        return dto;
    }

    /**
     * 将 InquiryOrder 转换为 InquiryOrderDetailDTO（不含明细）
     */
    public InquiryOrderDetailDTO convertToDetailDTO(InquiryOrder order) {
        InquiryOrderDetailDTO dto = new InquiryOrderDetailDTO();
        BeanUtils.copyProperties(order, dto);
        return dto;
    }

    /**
     * 将 InquiryOrderItem 转换为 InquiryOrderItemDTO
     */
    public InquiryOrderItemDTO convertToItemDTO(InquiryOrderItem entity) {
        InquiryOrderItemDTO dto = new InquiryOrderItemDTO();
        BeanUtils.copyProperties(entity, dto);
        return dto;
    }

    /**
     * 构建询价单查询条件
     */
    public LambdaQueryWrapper<InquiryOrder> buildInquiryOrderWrapper(String status, String inquiryNo, 
                                                                        String deadlineStart, String deadlineEnd) {
        return new LambdaQueryWrapper<InquiryOrder>()
                .eq(status != null && !status.isEmpty(), InquiryOrder::getStatus, status)
                .like(inquiryNo != null && !inquiryNo.isEmpty(), InquiryOrder::getInquiryNo, inquiryNo)
                .ge(deadlineStart != null && !deadlineStart.isEmpty(), InquiryOrder::getDeadline, deadlineStart)
                .le(deadlineEnd != null && !deadlineEnd.isEmpty(), InquiryOrder::getDeadline, deadlineEnd + " 23:59:59")
                .orderByDesc(InquiryOrder::getCreateTime);
    }
}
