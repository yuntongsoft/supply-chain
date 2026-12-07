package com.supplychain.module.purchase.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 需要审核人重点核对的明细行：只给可比数值与一句本地算出来的说明，
 * 不给模型写的自由文本——门店端与供应商端本来也拿不到这个接口
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApprovalRiskItemDTO {

    private String productCode;

    private String productName;

    private BigDecimal quantity;

    /** 该店该品的历史单次平均量，样本不足时为空 */
    private BigDecimal historyQty;

    /** 本次是历史平均的多少倍，无基线时为空 */
    private BigDecimal multiple;

    /** 现有库存加在途可撑天数，无销量记录时为空 */
    private Integer coverageDays;

    private String note;
}
