package com.supplychain.module.store.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 收货记录实体类
 * 对应 receiving_record 表，门店确认收货的主记录
 *
 * @author supply-chain
 * @since 2026-06-02
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("receiving_record")
public class ReceivingRecord extends BaseEntity {

    /**
     * 采购单ID（关联purchase_order）
     */
    @TableField("order_id")
    private Long orderId;

    /**
     * 门店ID（关联store）
     */
    @TableField("store_id")
    private Long storeId;

    /**
     * 门店名称
     */
    @TableField("store_name")
    private String storeName;

    /**
     * 收货时间
     */
    @TableField("receiving_time")
    private LocalDateTime receivingTime;

    /**
     * 收货状态：0-待收货 1-已收货 2-部分收货 3-异常
     */
    @TableField("status")
    private String status;

    /**
     * 验收备注
     */
    @TableField("remark")
    private String remark;

    /**
     * 异常发生前的收货状态，仅异常覆盖正常收货时有值，异常解除后按此恢复
     */
    @TableField("pre_abnormal_status")
    private String preAbnormalStatus;

    /**
     * 是否仅为表示异常而创建的占位记录：1-是（无实际收货，解除后删除），0-否
     */
    @TableField("abnormal_placeholder")
    private Integer abnormalPlaceholder;

    /**
     * 操作人ID
     */
    @TableField("operator_id")
    private Long operatorId;

    /**
     * 操作人姓名
     */
    @TableField("operator_name")
    private String operatorName;


    /**
     * 收货明细列表（非数据库字段）
     */
    @TableField(exist = false)
    private List<ReceivingItem> items;
}
