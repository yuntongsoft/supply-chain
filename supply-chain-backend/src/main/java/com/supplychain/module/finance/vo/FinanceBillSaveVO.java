package com.supplychain.module.finance.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 结算单登记入参：发票与付款共用一套字段，billType 分流
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@Schema(description = "结算单登记入参")
public class FinanceBillSaveVO {

    @Schema(description = "结算类型：1-发票登记 2-付款登记")
    private String billType;

    @Schema(description = "供应商ID")
    private Long supplierId;

    @Schema(description = "票据日期：开票日或付款日，确认后即为台账行的业务日期")
    private LocalDate billDate;

    @Size(max = 64, message = "发票号码不能超过 64 个字符")
    @Schema(description = "发票号码，付款单留空；登记含税口径，不拆税额")
    private String invoiceNo;

    @Size(max = 2000, message = "附件标识过长，请减少附件数量")
    @Schema(description = "附件文件ID的JSON数组字符串，发票照片或付款凭证")
    private String attachmentFileIds;

    @Size(max = 500, message = "备注不能超过 500 个字符")
    @Schema(description = "备注")
    private String remark;

    @Valid
    @Schema(description = "结算明细")
    private List<Item> items;

    /**
     * 结算明细行入参：商品与单号快照由服务端按采购明细回填，金额由服务端求和
     */
    @Data
    @Schema(description = "结算明细行入参")
    public static class Item {

        @Schema(description = "采购单ID，整单核销可不填")
        private Long orderId;

        @Schema(description = "采购单明细ID，填了才在行级参与三单匹配")
        private Long orderItemId;

        @DecimalMin(value = "0", message = "数量不能为负数")
        @Schema(description = "本次涉及数量，按金额登记时可空")
        private BigDecimal quantity;

        @Schema(description = "本行含税金额，必须大于 0")
        private BigDecimal amount;

        @Size(max = 500, message = "明细备注不能超过 500 个字符")
        @Schema(description = "备注")
        private String remark;
    }
}
