package com.supplychain.module.purchase.mapper;

import com.supplychain.module.purchase.dto.ApprovalDocRowDTO;
import com.supplychain.module.purchase.dto.ApprovalQtyRowDTO;
import com.supplychain.module.purchase.dto.ApprovalStockRowDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 审批风险摘要的取数入口：只按本次单据涉及的门店与商品取行，不做全表扫描——
 * 补货建议的取数是无过滤批处理口径，审核弹窗是同步等待的交互路径，两者不能共用一份 SQL。
 * 累计与阈值判定在 {@link com.supplychain.module.purchase.support.ApprovalRiskSupport} 里完成。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Mapper
public interface ApprovalRiskMapper {

    /** 同店同品在窗口内审核通过的要货行，按单聚合成「历史一单要多少」 */
    List<ApprovalQtyRowDTO> selectRequestHistory(@Param("storeIds") Collection<Long> storeIds,
                                                 @Param("productIds") Collection<Long> productIds,
                                                 @Param("startTime") LocalDateTime startTime,
                                                 @Param("excludeDocId") Long excludeDocId);

    /** 同店同品在窗口内已完结的采购行，作为采购单的历史基线 */
    List<ApprovalQtyRowDTO> selectOrderHistory(@Param("storeIds") Collection<Long> storeIds,
                                               @Param("productIds") Collection<Long> productIds,
                                               @Param("startTime") LocalDateTime startTime,
                                               @Param("excludeDocId") Long excludeDocId);

    /** 窗口内净销量（销售为正、退货为负），只取生效单据 */
    List<ApprovalQtyRowDTO> selectNetSales(@Param("storeIds") Collection<Long> storeIds,
                                           @Param("productIds") Collection<Long> productIds,
                                           @Param("startTime") LocalDateTime startTime);

    /** 同店同品仍在流程里的其他要货单：待审核，或已通过但尚未进需求汇总 */
    List<ApprovalDocRowDTO> selectDuplicateRequests(@Param("storeIds") Collection<Long> storeIds,
                                                    @Param("productIds") Collection<Long> productIds,
                                                    @Param("startTime") LocalDateTime startTime,
                                                    @Param("excludeDocId") Long excludeDocId);

    /** 同店同品在其他未完结采购单里的行 */
    List<ApprovalDocRowDTO> selectOpenOrderItems(@Param("storeIds") Collection<Long> storeIds,
                                                 @Param("productIds") Collection<Long> productIds,
                                                 @Param("excludeDocId") Long excludeDocId);

    /** 可用库存与未完结在途；excludeDocId 非空时把本单自己的在途剔掉，免得把待审的这笔算成已有货 */
    List<ApprovalStockRowDTO> selectStockAndInbound(@Param("storeIds") Collection<Long> storeIds,
                                                    @Param("productIds") Collection<Long> productIds,
                                                    @Param("excludeDocId") Long excludeDocId);
}
