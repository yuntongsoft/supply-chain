package com.supplychain.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 系统通知实体类
 * 对应 sys_notification 表，记录站内消息和小程序模板消息
 *
 * @author supply-chain
 * @since 2026-06-15
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_notification")
public class SysNotification extends BaseEntity {

    /**
     * 接收人ID（0-系统广播）
     */
    @TableField("receiver_id")
    private Long receiverId;

    /**
     * 接收人类型：0-门店 1-供应商 2-平台管理员
     */
    @TableField("receiver_type")
    private String receiverType;

    /**
     * 通知标题
     */
    @TableField("title")
    private String title;

    /**
     * 通知内容
     */
    @TableField("content")
    private String content;

    /**
     * 通知类型（数据字典：NOTIFICATION_TYPE）
     */
    @TableField("notify_type")
    private String notifyType;


    /**
     * 通知编码
     */
    @TableField("notify_code")
    private String notifyCode;

    /**
     * 是否已读：0-未读 1-已读
     */
    @TableField("is_read")
    private String isRead;

    /**
     * 阅读时间
     */
    @TableField("read_time")
    private LocalDateTime readTime;

    /**
     * 推送渠道：0-站内消息 1-小程序模板消息 2-全部
     */
    @TableField("push_channel")
    private String pushChannel;

    // ==================== 非数据库字段（管理端展示用） ====================

    /**
     * 接收人名称（瞬态字段，由 Controller 层填充）
     */
    @TableField(exist = false)
    private String receiverName;

    /**
     * 接收人账号（瞬态字段，由 Controller 层填充）
     */
    @TableField(exist = false)
    private String receiverAccount;

}
