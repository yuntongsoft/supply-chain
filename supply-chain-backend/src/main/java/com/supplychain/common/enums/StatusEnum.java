package com.supplychain.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * 通用状态枚举
 *
 * @author supply-chain
 * @since 2026-05-22
 */
public class StatusEnum {

    /**
     * 审核状态
     * 0-待审核 1-审核通过 2-审核驳回
     */
    @Getter
    @AllArgsConstructor
    public enum AuditStatus {
        PENDING_AUDIT("0", "待审核"),
        APPROVED("1", "审核通过"),
        REJECTED("2", "审核驳回"),
        WITHDRAWN("3", "已撤回");

        private final String value;
        private final String label;

        /**
         * 按状态值取中文标签，未匹配时原样返回
         *
         * @param value 状态值
         * @return 状态中文名称
         */
        public static String getLabel(String value) {
            for (AuditStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 询价单状态
     * 0-待报价 1-已报价 2-评标中 3-已完成 4-已关闭 5-已过期
     */
    @Getter
    @AllArgsConstructor
    public enum InquiryStatus {
        PENDING_QUOTE("0", "待报价"),
        QUOTED("1", "已报价"),
        EVALUATING("2", "评标中"),
        COMPLETED("3", "已完成"),
        CLOSED("4", "已关闭"),
        EXPIRED("5", "已过期");

        private final String value;
        private final String label;

        /**
         * 按状态值取中文标签，未匹配时原样返回
         *
         * @param value 状态值
         * @return 状态中文名称
         */
        public static String getLabel(String value) {
            for (InquiryStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 报价状态（双维度使用）
     * 
     * 【报价单级别 quote.status】
     * 0-待报价 1-已报价 2-平台比价中 3-已中标 4-未中标 5-已过期 6-部分中标 7-已关闭
     * 
     * 【明细级别 quote_item.status】
     * 0-待评标 3-已中标 4-未中标
     */
    @Getter
    @AllArgsConstructor
    public enum QuoteStatus {
        PENDING_QUOTE("0", "待报价"),
        QUOTED("1", "已报价"),
        COMPARING("2", "平台比价中"),
        WON("3", "已中标"),
        LOST("4", "未中标"),
        EXPIRED("5", "已过期"),
        PARTIALLY_WON("6", "部分中标"),  
        CLOSED("7", "已关闭");

        private final String value;
        private final String label;

        /**
         * 按状态值取中文标签，未匹配时原样返回
         *
         * @param value 状态值
         * @return 状态中文名称
         */
        public static String getLabel(String value) {
            for (QuoteStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 采购单状态
     * 0-待配送 1-待配货 2-配货完成 3-已发货 4-门店待收货 5-已完结 6-履约异常 7-部分收货
     * 9-待审核 10-已驳回 11-已作废
     */
    @Getter
    @AllArgsConstructor
    public enum PurchaseOrderStatus {
        PENDING_DELIVERY("0", "待配送"),
        PICKING("1", "待配货"),
        PICKED("2", "配货完成"),
        SHIPPED("3", "已发货"),
        STORE_PENDING_RECEIVE("4", "门店待收货"),
        RECEIVED("5", "已完结"),
        ABNORMAL("6", "履约异常"),
        PARTIALLY_RECEIVED("7", "部分收货"),
        PARTIALLY_ABNORMAL("8", "部分异常"),
        PENDING_AUDIT("9", "待审核"),
        REJECTED("10", "已驳回"),
        VOIDED("11", "已作废");

        /**
         * 不进入履约、也不该出现在数量统计里的状态：待审核的单还没生效，
         * 驳回与作废的单已经终止。读取面用「排除这三值」，不能用「大于等于某值」的范围判断
         */
        public static final List<String> INACTIVE_VALUES = List.of(
                PENDING_AUDIT.getValue(), REJECTED.getValue(), VOIDED.getValue());

        private final String value;
        private final String label;

        /**
         * 该状态是否尚未生效或已终止
         *
         * @param status 状态值
         * @return true 表示不参与履约与统计
         */
        public static boolean isInactive(String status) {
            return INACTIVE_VALUES.contains(status);
        }

        /**
         * 按状态值取中文标签，未匹配时原样返回
         *
         * @param value 状态值
         * @return 状态中文名称
         */
        public static String getLabel(String value) {
            for (PurchaseOrderStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return value;
        }


        
        /**
         * 根据标签获取状态值
         */
        public static String getValueByLabel(String label) {
            for (PurchaseOrderStatus status : values()) {
                if (status.getLabel().equals(label)) {
                    return status.getValue();
                }
            }
            return label;
        }
    }
    /**
     * 配货状态
     * 0-未配货 1-已配货
     */
    @Getter
    @AllArgsConstructor
    public enum PickingStatus{
        UNPICKED("0", "未配货"),
        PICKED("1", "已配货");
        private final String value;
        private final String label;

        /**
         * 按状态值取中文标签，未匹配时原样返回
         *
         * @param value 状态值
         * @return 状态中文名称
         */
        public static String getLabel(String value) {
            for (PickingStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return value;
        }

        /**
         * 根据标签获取状态值
         */
        public static String getValueByLabel(String label) {
            for (PickingStatus status : values()) {
                if (status.getLabel().equals(label)) {
                    return status.getValue();
                }
            }
            return label;
        }
    }
    /**
     * 收货状态
     * 收货状态：0-待收货 1-已收货 2-部分收货 3-异常
     */
    @Getter
    @AllArgsConstructor
    public enum  ReceivingStatus{
        PENDING_RECEIVE("0", "待收货"),
        RECEIVED("1", "已收货"),
        PARTIALLY_RECEIVED("2", "部分收货"),
        EXCEPTION("3", "异常");
        private final String value;
        private final String label;

        /**
         * 按状态值取中文标签，未匹配时原样返回
         *
         * @param value 状态值
         * @return 状态中文名称
         */
        public static String getLabel(String value) {
            for (ReceivingStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return value;
        }

        /**
         * 根据标签获取状态值
         */
        public static String getValueByLabel(String label) {
            for (ReceivingStatus status : values()) {
                if (status.getLabel().equals(label)) {
                    return status.getValue();
                }
            }
            return label;
        }
    }
    /**
     * 阶段状态
     * -1:异常 0-配货中 1-配货完成 2-已发货
     */
    @Getter
    @AllArgsConstructor
    public enum StageStatus {
        EXCEPTION("-1", "异常"),
        PICKING("0", "待配货"),
        PICKED("1", "配货完成"),
        SHIPPED("2", "已发货");

        private final String value;
        private final String label;

        /**
         * 按状态值取中文标签，未匹配时原样返回
         *
         * @param value 状态值
         * @return 状态中文名称
         */
        public static String getLabel(String value) {
            for (StageStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return value;
        }

        /**
         * 根据标签获取状态值
         */
        public static String getValueByLabel(String label) {
            for (StageStatus status : values()) {
                if (status.getLabel().equals(label)) {
                    return status.getValue();
                }
            }
            return label;
        }
    }

    /**
     * 公共状态状态
     */
    @Getter
    @AllArgsConstructor
    public enum CommontStatus {
        ENABLED("0", "正常"),
        DISABLED("1", "禁用");

        private final String value;
        private final String label;

        /**
         * 按状态值取中文标签，未匹配时原样返回
         *
         * @param value 状态值
         * @return 状态中文名称
         */
        public static String getLabel(String value) {
            for (CommontStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return String.valueOf(value);
        }
    }

    /**
     * 显示状态
     */
    @Getter
    @AllArgsConstructor
    public enum VisibleStatus {
        ENABLED("0", "显示"),
        DISABLED("1", "隐藏");

        private final String value;
        private final String label;

        /**
         * 按状态值取中文标签，未匹配时原样返回
         *
         * @param value 状态值
         * @return 状态中文名称
         */
        public static String getLabel(String value) {
            for (VisibleStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return String.valueOf(value);
        }
    }

    /**
     * 成功状态
     * 0-成功 1-失败
     */
    @Getter
    @AllArgsConstructor
    public enum SuccessStatus {
        SUCCESS("0", "成功"),
        FAIL("1", "失败");
        private final String value;
        private final String label;

        /**
         * 按状态值取中文标签，未匹配时原样返回
         *
         * @param value 状态值
         * @return 状态中文名称
         */
        public static String getLabel(String value) {
            for (SuccessStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return String.valueOf(value);
        }
    }


    /**
     * 需求汇总状态
     * 0-待处理 1-已询价 2-已完成
     */
    @Getter
    @AllArgsConstructor
    public enum DemandAggregateStatus {
        PENDING("0", "待处理"),
        INQUIRED("1", "已询价"),
        COMPLETED("2", "已完成");

        private final String value;
        private final String label;

        /**
         * 按状态值取中文标签，未匹配时原样返回
         *
         * @param value 状态值
         * @return 状态中文名称
         */
        public static String getLabel(String value) {
            for (DemandAggregateStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return String.valueOf(value);
        }
    }

    /**
     * 是否已汇总（用于 purchase_request.aggregated 字段）
     * 0-未汇总 1-已汇总
     */
    @Getter
    @AllArgsConstructor
    public enum AggregatedStatus {
        NOT_AGGREGATED("0", "未汇总"),
        AGGREGATED("1", "已汇总");

        private final String value;
        private final String label;

        /**
         * 按状态值取中文标签，未匹配时原样返回
         *
         * @param value 状态值
         * @return 状态中文名称
         */
        public static String getLabel(String value) {
            for (AggregatedStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return String.valueOf(value);
        }
    }

    /**
     * 异常类型枚举
     */
    @Getter
    @AllArgsConstructor
    public enum AbnormalType {
        QUALITY_ISSUE("QUALITY_ISSUE", "质量问题"),
        QUANTITY_SHORTAGE("QUANTITY_SHORTAGE", "数量短缺"),
        WRONG_PRODUCT("WRONG_PRODUCT", "错发商品"),
        DELAY_DELIVERY("DELAY_DELIVERY", "延迟配送"),
        OVERDUE_PICKING("OVERDUE_PICKING", "逾期未配货"),
        OVERDUE_SHIPPING("OVERDUE_SHIPPING", "逾期未发货"),
        PRICE_DISPUTE("PRICE_DISPUTE", "价格争议"),
        OTHER("OTHER", "其他异常");

        private final String code;
        private final String label;

        /**
         * 按异常类型编码取中文标签，未匹配时原样返回编码
         *
         * @param code 异常类型编码
         * @return 异常类型中文名称
         */
        public static String getLabel(String code) {
            for (AbnormalType type : values()) {
                if (type.getCode().equals(code)) {
                    return type.getLabel();
                }
            }
            return code;
        }
    }

    /**
     * 异常处理方式枚举
     */
    @Getter
    @AllArgsConstructor
    public enum AbnormalHandleMethod {
        ONLINE_COMMUNICATION("0", "线上沟通解决"),
        TERMINATE_REPURCHASE("1", "终止并重新采购"),
        PARTIAL_REFUND("2", "部分退款"),
        FULL_REFUND("3", "全额退款"),
        COMPENSATION("4", "赔偿处理");

        private final String code;
        private final String label;

        /**
         * 按处理方式编码取中文标签，未匹配时返回编码的字符串形式
         *
         * @param code 处理方式编码
         * @return 处理方式中文名称
         */
        public static String getLabel(Integer code) {
            for (AbnormalHandleMethod method : values()) {
                if (method.getCode().equals(String.valueOf(code))) {
                    return method.getLabel();
                }
            }
            return String.valueOf(code);
        }
    }

    /**
     * 异常处理状态枚举
     */
    @Getter
    @AllArgsConstructor
    public enum AbnormalStatus {
        PENDING("0", "待处理"),
        PROCESSING("1", "处理中"),
        RESOLVED("2", "已解决"),
        CLOSED("3", "已关闭"),
        ESCALATED("4", "已升级");

        private final String code;
        private final String label;

        /**
         * 按处理状态编码取中文标签，未匹配时返回编码的字符串形式
         *
         * @param code 处理状态编码
         * @return 处理状态中文名称
         */
        public static String getLabel(Integer code) {
            for (AbnormalStatus status : values()) {
                if (status.getCode().equals(String.valueOf(code))) {
                    return status.getLabel();
                }
            }
            return String.valueOf(code);
        }

        /**
         * 列表筛选与统计共用的展示分桶：
         * 0 待处理；1 处理中（含已升级）；2 已解决（含已关闭）。
         * mapper 中 abnormalStatusFilter 片段必须与此保持一致。
         *
         * @param bucket 展示桶编码
         * @return 该桶包含的真实状态编码
         */
        public static List<String> bucketMembers(int bucket) {
            return switch (bucket) {
                case 0 -> List.of(PENDING.getCode());
                case 1 -> List.of(PROCESSING.getCode(), ESCALATED.getCode());
                case 2 -> List.of(RESOLVED.getCode(), CLOSED.getCode());
                default -> List.of(String.valueOf(bucket));
            };
        }
    }

    /**
     * 仓库类型
     * 0-门店仓 1-总仓
     */
    @Getter
    @AllArgsConstructor
    public enum WmsWarehouseType {
        STORE("0", "门店仓"),
        HEAD_QUARTERS("1", "总仓");

        private final String value;
        private final String label;

        public static String getLabel(String value) {
            for (WmsWarehouseType type : values()) {
                if (type.getValue().equals(value)) {
                    return type.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 入库类型
     * 1-采购入库 2-退货入库 3-盘盈入库 4-调拨入库 5-期初入库 6-其他入库
     */
    @Getter
    @AllArgsConstructor
    public enum WmsInboundType {
        PURCHASE("1", "采购入库"),
        RETURN("2", "退货入库"),
        STOCKTAKE_PROFIT("3", "盘盈入库"),
        TRANSFER("4", "调拨入库"),
        INIT("5", "期初入库"),
        OTHER("6", "其他入库");

        private final String value;
        private final String label;

        public static String getLabel(String value) {
            for (WmsInboundType type : values()) {
                if (type.getValue().equals(value)) {
                    return type.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 入库单状态
     * 门店收货确认即完成入库；调拨入库审核通过时为待收货，调入店确认后才入账
     * 0-待收货 2-已入库 3-已作废
     */
    @Getter
    @AllArgsConstructor
    public enum WmsInboundStatus {
        PENDING_RECEIPT("0", "待收货"),
        RECEIVED("2", "已入库"),
        CANCELLED("3", "已作废");

        private final String value;
        private final String label;

        public static String getLabel(String value) {
            for (WmsInboundStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 出库类型
     * 0-门店配送 1-采购退货 2-调拨出库 3-其他出库 4-报损出库 5-领用出库
     * 0 与 2 由调拨单审核自动生成出库单，不提供手工发起入口
     */
    @Getter
    @AllArgsConstructor
    public enum WmsOutboundType {
        STORE_DELIVERY("0", "门店配送"),
        PURCHASE_RETURN("1", "采购退货"),
        TRANSFER("2", "调拨出库"),
        OTHER("3", "其他出库"),
        LOSS("4", "报损出库"),
        REQUISITION("5", "领用出库");

        private final String value;
        private final String label;

        public static String getLabel(String value) {
            for (WmsOutboundType type : values()) {
                if (type.getValue().equals(value)) {
                    return type.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 出库单状态
     * 出库是资产流出，必须经总部审核后才扣减库存，因此比入库单多一组审批态
     * 0-待审核 1-已出库 2-已驳回 3-已作废
     */
    @Getter
    @AllArgsConstructor
    public enum WmsOutboundStatus {
        PENDING_AUDIT("0", "待审核"),
        OUTBOUND("1", "已出库"),
        REJECTED("2", "已驳回"),
        CANCELLED("3", "已作废");

        private final String value;
        private final String label;

        public static String getLabel(String value) {
            for (WmsOutboundStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 盘点类型
     * 全盘按门店仓在库商品自动生成明细，漏盘的商品按账面保留（实盘为空不改账）；抽盘只登记现场清点的差异商品
     * 0-全盘 1-抽盘
     */
    @Getter
    @AllArgsConstructor
    public enum WmsStocktakeType {
        FULL("0", "全盘"),
        SAMPLE("1", "抽盘");

        private final String value;
        private final String label;

        public static String getLabel(String value) {
            for (WmsStocktakeType type : values()) {
                if (type.getValue().equals(value)) {
                    return type.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 盘点单状态
     * 全盘分两阶段：门店创建即盘点中，可分批保存实盘数量，提交后才进入待审核；
     * 抽盘一次登记即待审核。盘点差异必须经总部审核才生效
     * 0-待审核 1-已生效 2-已驳回 3-已作废 4-盘点中
     */
    @Getter
    @AllArgsConstructor
    public enum WmsStocktakeStatus {
        PENDING_AUDIT("0", "待审核"),
        EFFECTIVE("1", "已生效"),
        REJECTED("2", "已驳回"),
        CANCELLED("3", "已作废"),
        COUNTING("4", "盘点中");

        private final String value;
        private final String label;

        public static String getLabel(String value) {
            for (WmsStocktakeStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 调拨类型
     * 沿用出库类型码值，审核通过后生成的调出出库单沿用同一类型
     * 0-门店配送 2-调拨出库
     */
    @Getter
    @AllArgsConstructor
    public enum WmsTransferType {
        STORE_DELIVERY("0", "门店配送"),
        TRANSFER("2", "调拨出库");

        private final String value;
        private final String label;

        public static String getLabel(String value) {
            for (WmsTransferType type : values()) {
                if (type.getValue().equals(value)) {
                    return type.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 调拨单状态
     * 审核通过即调出扣减、调入在途占用，待调入店确认收货后完成
     * 0-待审核 1-待收货 2-已完成 3-已驳回 4-已作废
     */
    @Getter
    @AllArgsConstructor
    public enum WmsTransferStatus {
        PENDING_AUDIT("0", "待审核"),
        PENDING_RECEIPT("1", "待收货"),
        COMPLETED("2", "已完成"),
        REJECTED("3", "已驳回"),
        CANCELLED("4", "已作废");

        private final String value;
        private final String label;

        public static String getLabel(String value) {
            for (WmsTransferStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 库存流水变动类型
     * 1-6 为入库（数量为正），7-12 为出库（数量为负）
     */
    @Getter
    @AllArgsConstructor
    public enum WmsChangeType {
        PURCHASE_IN("1", "采购入库"),
        INIT_IN("2", "期初入库"),
        STOCKTAKE_PROFIT_IN("3", "盘盈入库"),
        TRANSFER_IN("4", "调拨入库"),
        OTHER_IN("5", "其他入库"),
        RETURN_IN("6", "退货入库"),
        LOSS_OUT("7", "报损出库"),
        STOCKTAKE_LOSS_OUT("8", "盘亏出库"),
        TRANSFER_OUT("9", "调拨出库"),
        RETURN_SUPPLIER_OUT("10", "退供出库"),
        REQUISITION_OUT("11", "领用出库"),
        OTHER_OUT("12", "其他出库"),
        INBOUND_CANCEL_OUT("13", "入库作废回滚"),
        OUTBOUND_CANCEL_IN("14", "出库作废回滚"),
        SALES_OUT("15", "销售出库"),
        SALES_RETURN_IN("16", "销售退货入库");

        private final String value;
        private final String label;

        public static String getLabel(String value) {
            for (WmsChangeType type : values()) {
                if (type.getValue().equals(value)) {
                    return type.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 往来台账分录类型
     * 1-6 为正向分录，7-10 是 1/2/3 与 5/6 的作废反向行，金额取反
     */
    @Getter
    @AllArgsConstructor
    public enum LedgerEntryType {
        PURCHASE_ORDER("1", "采购下单"),
        PURCHASE_RECEIVING("2", "采购收货"),
        PURCHASE_RETURN("3", "采购退供"),
        ALLOWANCE("4", "折让赔款"),
        INVOICE("5", "发票登记"),
        PAYMENT("6", "付款登记"),
        PURCHASE_ORDER_REVERSE("7", "下单作废回滚"),
        PURCHASE_RECEIVING_REVERSE("8", "收货作废回滚"),
        PURCHASE_RETURN_REVERSE("9", "退供作废回滚"),
        BILL_REVERSE("10", "结算单作废回滚");

        /**
         * 应付发生额的正向基准：收货建立应付、退供与折让冲减应付。
         * 读取面的投影列还要带上各自的反向行 8/9（见 finance 模块的台账 XML），
         * 本集合是「哪些事件产生应付」的枚举，不是 SQL 里那串 IN 的抄本；
         * 下单承诺是另一条投影，不能并进应付余额，否则未收货的单子会被当成欠款
         */
        public static final List<String> PAYABLE_VALUES = List.of(
                PURCHASE_RECEIVING.getValue(), PURCHASE_RETURN.getValue(), ALLOWANCE.getValue());

        /** 发票与付款对账用的两条投影 */
        public static final List<String> SETTLEMENT_VALUES = List.of(
                INVOICE.getValue(), PAYMENT.getValue());

        /**
         * 金额应为负的分录：退供与折让冲减应付，7/8/10 冲的是正数分录。
         * 9 冲的是负数退供，取反后为正，不能列进来，否则退供作废会把恢复的应付写成欠款
         * 写入方按这个集合校验符号，避免一个取反漏写把欠款算成资产
         */
        public static final List<String> NEGATIVE_VALUES = List.of(
                PURCHASE_RETURN.getValue(), ALLOWANCE.getValue(),
                PURCHASE_ORDER_REVERSE.getValue(), PURCHASE_RECEIVING_REVERSE.getValue(),
                BILL_REVERSE.getValue());

        /**
         * 正向分录对应的作废反向行
         *
         * @param value 正向分录编码
         * @return 反向行编码，没有对应反向行时返回 null
         */
        public static String reverseOf(String value) {
            if (PURCHASE_ORDER.getValue().equals(value)) {
                return PURCHASE_ORDER_REVERSE.getValue();
            }
            if (PURCHASE_RECEIVING.getValue().equals(value)) {
                return PURCHASE_RECEIVING_REVERSE.getValue();
            }
            if (PURCHASE_RETURN.getValue().equals(value)) {
                return PURCHASE_RETURN_REVERSE.getValue();
            }
            if (INVOICE.getValue().equals(value) || PAYMENT.getValue().equals(value)) {
                return BILL_REVERSE.getValue();
            }
            return null;
        }

        private final String value;
        private final String label;

        public static String getLabel(String value) {
            for (LedgerEntryType type : values()) {
                if (type.getValue().equals(value)) {
                    return type.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 结算单类型
     * 1-发票登记 2-付款登记
     */
    @Getter
    @AllArgsConstructor
    public enum FinanceBillType {
        INVOICE("1", "发票登记"),
        PAYMENT("2", "付款登记");

        private final String value;
        private final String label;

        /**
         * 结算类型对应的台账分录类型，确认与作废都按这条映射写行
         *
         * @param value 结算类型
         * @return 分录类型编码，未匹配时返回 null
         */
        public static String toEntryType(String value) {
            if (INVOICE.getValue().equals(value)) {
                return LedgerEntryType.INVOICE.getValue();
            }
            if (PAYMENT.getValue().equals(value)) {
                return LedgerEntryType.PAYMENT.getValue();
            }
            return null;
        }

        public static String getLabel(String value) {
            for (FinanceBillType type : values()) {
                if (type.getValue().equals(value)) {
                    return type.getLabel();
                }
            }
            return value;
        }
    }

    /**
     * 结算单状态
     * 0-待审核 1-已确认 2-已驳回 3-已作废；只有已确认进台账，作废由已确认单写反向行
     */
    @Getter
    @AllArgsConstructor
    public enum FinanceBillStatus {
        PENDING_AUDIT("0", "待审核"),
        CONFIRMED("1", "已确认"),
        REJECTED("2", "已驳回"),
        VOIDED("3", "已作废");

        private final String value;
        private final String label;

        public static String getLabel(String value) {
            for (FinanceBillStatus status : values()) {
                if (status.getValue().equals(value)) {
                    return status.getLabel();
                }
            }
            return value;
        }
    }
}
