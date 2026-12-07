package com.supplychain.module.purchase.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 审批风险信号：一条一个可核对的事实，命中与否由服务端规则算出，与模型无关——
 * AI 关闸时这些行照常返回，摘要是另外的字段。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApprovalRiskSignalDTO {

    /** 稳定的机器码，前端按它配色与排序，文案改动不影响样式 */
    private String code;

    private String label;

    /** true 表示这一项需要审核人看一眼 */
    private boolean hit;

    /** HIT-命中、INFO-未命中但给了可比数值、NA-本次没有可比依据 */
    private String state;

    /** 一句人话说明，数字全部来自服务端计算 */
    private String detail;

    /** 本次数量 */
    private BigDecimal quantity;

    /** 可比基准（历史均值或覆盖天数），无可比依据时为空 */
    private BigDecimal baseline;
}
