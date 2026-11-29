package com.supplychain.module.sales.mapper;

import com.supplychain.module.sales.dto.SaleMarginAggDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 毛利报表聚合查询：销售与退货各自按门店 + 商品汇总，Service 层再合并
 *
 * @author supply-chain
 * @since 2026-11-29
 */
@Mapper
public interface SaleMarginMapper {

    /**
     * 期间销售汇总：状态只取生效单，作废单已回滚库存与成本
     */
    @Select({"<script>",
            "SELECT o.store_id AS storeId, i.product_id AS productId,",
            "MAX(i.product_code) AS productCode, MAX(i.product_name) AS productName,",
            "MAX(i.specification) AS specification, MAX(i.unit) AS unit,",
            "IFNULL(SUM(i.qty), 0) AS qty, IFNULL(SUM(i.net_amount), 0) AS amount,",
            "IFNULL(SUM(i.cost_amount), 0) AS costAmount",
            "FROM sale_order_item i",
            "JOIN sale_order o ON o.id = i.order_id AND o.deleted = 0 AND o.status = '0'",
            "WHERE i.deleted = 0",
            "<if test='storeId != null'>AND o.store_id = #{storeId}</if>",
            "<if test='startTime != null'>AND o.sale_time &gt;= #{startTime}</if>",
            "<if test='endTime != null'>AND o.sale_time &lt;= #{endTime}</if>",
            "<if test='keyword != null and keyword != \"\"'>",
            "AND (i.product_code LIKE CONCAT('%', #{keyword}, '%') OR i.product_name LIKE CONCAT('%', #{keyword}, '%'))",
            "</if>",
            "GROUP BY o.store_id, i.product_id",
            "</script>"})
    List<SaleMarginAggDTO> selectSalesAgg(@Param("storeId") Long storeId,
                                          @Param("keyword") String keyword,
                                          @Param("startTime") LocalDateTime startTime,
                                          @Param("endTime") LocalDateTime endTime);

    /**
     * 期间退货汇总：按退货业务时间归期，冲减原销售行的实收与成本
     */
    @Select({"<script>",
            "SELECT o.store_id AS storeId, i.product_id AS productId,",
            "MAX(i.product_code) AS productCode, MAX(i.product_name) AS productName,",
            "MAX(i.specification) AS specification, MAX(i.unit) AS unit,",
            "IFNULL(SUM(i.qty), 0) AS qty, IFNULL(SUM(i.refund_amount), 0) AS amount,",
            "IFNULL(SUM(i.cost_amount), 0) AS costAmount",
            "FROM sale_return_item i",
            "JOIN sale_return_order o ON o.id = i.return_order_id AND o.deleted = 0 AND o.status = '0'",
            "WHERE i.deleted = 0",
            "<if test='storeId != null'>AND o.store_id = #{storeId}</if>",
            "<if test='startTime != null'>AND o.return_time &gt;= #{startTime}</if>",
            "<if test='endTime != null'>AND o.return_time &lt;= #{endTime}</if>",
            "<if test='keyword != null and keyword != \"\"'>",
            "AND (i.product_code LIKE CONCAT('%', #{keyword}, '%') OR i.product_name LIKE CONCAT('%', #{keyword}, '%'))",
            "</if>",
            "GROUP BY o.store_id, i.product_id",
            "</script>"})
    List<SaleMarginAggDTO> selectReturnsAgg(@Param("storeId") Long storeId,
                                            @Param("keyword") String keyword,
                                            @Param("startTime") LocalDateTime startTime,
                                            @Param("endTime") LocalDateTime endTime);
}
