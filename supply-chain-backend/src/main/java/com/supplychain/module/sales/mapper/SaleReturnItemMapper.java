package com.supplychain.module.sales.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.supplychain.module.sales.dto.SaleItemReturnedDTO;
import com.supplychain.module.sales.entity.SaleReturnItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 销售退货明细 Mapper
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Mapper
public interface SaleReturnItemMapper extends BaseMapper<SaleReturnItem> {

    /**
     * 批量统计原销售明细已生效的退货数量、退款金额与冲减成本，作废的退货单不计入
     *
     * @param saleItemIds 原销售明细ID
     * @return 原销售明细ID → 已退数量与金额
     */
    @Select({"<script>",
            "SELECT i.sale_item_id AS saleItemId, IFNULL(SUM(i.qty), 0) AS qty,",
            "IFNULL(SUM(i.refund_amount), 0) AS refundAmount, IFNULL(SUM(i.cost_amount), 0) AS costAmount",
            "FROM sale_return_item i",
            "JOIN sale_return_order o ON o.id = i.return_order_id AND o.deleted = 0 AND o.status = '0'",
            "WHERE i.deleted = 0 AND i.sale_item_id IN",
            "<foreach collection='saleItemIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "GROUP BY i.sale_item_id",
            "</script>"})
    List<SaleItemReturnedDTO> selectReturnedQty(@Param("saleItemIds") List<Long> saleItemIds);
}
