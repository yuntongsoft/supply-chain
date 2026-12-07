package com.supplychain.module.inquiry.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 询价供应商名单建议出参：绑定关系、中标率、履约分、供货周期与历史响应时长全部来自既有表，
 * 由规则算出，不调用模型，因此不受 AI 总开关影响，建单选供应商时实时计算。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierShortlistDTO {

    /** 本次要询价的商品数（去重后） */
    private Integer productCount;

    /** 一个启用绑定都没有的商品数：这些商品在自动/手动询价里都会被拦下，只能先去绑定页补 */
    private Integer productsWithoutBinding;

    /** 候选供应商，推荐位排在前面 */
    private List<SupplierSuggestion> suppliers;

    /** 建议的报价截止时间，已向上取整到整点；直接填进询价单的 deadline */
    private LocalDateTime deadline;

    /** P90=按历史响应时长算出，DEFAULT=样本不足退回 inquiry_order.valid_days 的默认 7 天 */
    private String deadlineBasis;

    /** 决定这次截止日的是哪家供应商，DEFAULT 时为 null */
    private String deadlineSupplierName;

    /** 参与取该次 P90 的样本条数，DEFAULT 时为已扫到的不足 3 条的样本数 */
    private Integer deadlineSamples;

    /** 一句说明，页面直接显示，不再由前端拼口径 */
    private String deadlineNote;

    /** 一个候选供应商：勾选依据与它被排在前面的原因 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SupplierSuggestion {

        private Long supplierId;

        private String supplierName;

        /** supplier.status='0'；禁用供应商不参与推荐，但仍列出来，否则采购员会以为漏了 */
        private Boolean enabled;

        /** 本次商品中以主供身份绑定的个数 */
        private Integer primaryProducts;

        /** 本次商品中有启用绑定的个数，主供与备选合计 */
        private Integer coveredProducts;

        /** 相关绑定里最长的供货周期（天），保守取最大值而不是均值 */
        private Integer maxSupplyCycleDays;

        private BigDecimal winRate;

        private BigDecimal performanceScore;

        /** 同类目历史报价响应时长 P90（分钟）；样本不足 3 条时为 null */
        private Long responseP90Minutes;

        /** 得出 responseP90Minutes 的那组样本条数 */
        private Integer responseSamples;

        /** 建议勾选：覆盖本次商品的推荐位 */
        private Boolean recommended;

        /** 推荐理由，一行一句 */
        private List<String> reasons;
    }
}
