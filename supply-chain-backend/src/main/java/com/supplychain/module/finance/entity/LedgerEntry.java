package com.supplychain.module.finance.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 往来台账流水实体类，对应 ledger_entry 表
 * 供应商某一时点的应付由本表按分录类型分投影求和得出，任何单一合计都不是余额
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ledger_entry")
public class LedgerEntry extends BaseEntity {

    /**
     * 往来单位类型，本期只有 supplier；预留客户方向，避免接入应收时改表
     */
    @TableField("party_type")
    private String partyType;

    /**
     * 往来单位ID（供应商ID），应付余额与账龄都按这一列分组
     */
    @TableField("party_id")
    private Long partyId;

    /**
     * 往来单位名称快照，供应商改名不影响历史行
     */
    @TableField("party_name")
    private String partyName;

    /**
     * 分录类型，取 StatusEnum.LedgerEntryType 编码；7-10 是作废反向行
     */
    @TableField("entry_type")
    private String entryType;

    /**
     * 带符号金额：增应付为正、冲减为负，反向行取被冲销原行的符号反过来
     */
    @TableField("amount")
    private BigDecimal amount;

    /**
     * 业务日期，归期唯一依据；取审核通过日、收货日、出库日、结案日或票据日
     */
    @TableField("biz_date")
    private LocalDate bizDate;

    /**
     * 期间键 yyyyMM，数据库由 biz_date 派生，只读不可写
     */
    @TableField(value = "period_key", insertStrategy = FieldStrategy.NEVER,
            updateStrategy = FieldStrategy.NEVER)
    private String periodKey;

    /**
     * 应付到期日，只有收货行写入；取写入时供应商账期天数的快照，之后改账期不回溯
     */
    @TableField("due_date")
    private LocalDate dueDate;

    /**
     * 采购单ID，三单匹配的单据维度
     */
    @TableField("order_id")
    private Long orderId;

    /**
     * 采购单明细ID，四投影按这一列在行级对齐
     */
    @TableField("order_item_id")
    private Long orderItemId;

    /**
     * 商品ID，对账单按行定位差异用
     */
    @TableField("product_id")
    private Long productId;

    /**
     * 来源单据类型，与 sourceId 一起定位产生本行的那一行
     */
    @TableField("source_type")
    private String sourceType;

    /**
     * 来源单据行ID
     */
    @TableField("source_id")
    private Long sourceId;

    /**
     * 来源单据编号快照，列表与导出直接展示
     */
    @TableField("source_no")
    private String sourceNo;

    /**
     * 冲销指向：反向行记录被它冲掉的原行ID，正向行为空
     */
    @TableField("reverse_of")
    private Long reverseOf;

    /**
     * 事件时间，即审核/收货/出库/确认的实际时刻，与 biz_date 配对但不参与分桶
     */
    @TableField("event_time")
    private LocalDateTime eventTime;

    /**
     * 操作人ID
     */
    @TableField("operator_id")
    private Long operatorId;

    /**
     * 操作人名称快照
     */
    @TableField("operator_name")
    private String operatorName;

    /**
     * 备注
     */
    @TableField("remark")
    private String remark;

    /**
     * 幂等键 {entryType}:{sourceType}:{sourceId}，唯一索引挡住重复写入，
     * 存量回填与业务写入共用同一套键，重跑不会插出第二份
     */
    @TableField("idempotency_key")
    private String idempotencyKey;
}
