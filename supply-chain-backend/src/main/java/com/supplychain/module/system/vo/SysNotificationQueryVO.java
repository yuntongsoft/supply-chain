package com.supplychain.module.system.vo;

import lombok.Data;

/**
 * 系统通知查询条件 VO
 *
 * @author supply-chain
 * @since 2026-06-01
 */
@Data
public class SysNotificationQueryVO {

    /**
     * 接收类型：0 门店、1 供应商、2 管理员
     */
    private String receiverType;

    /**
     * 接收人ID
     */
    private Long receiverId;

    /**
     * 通知类型
     */
    private String notifyType;

    /**
     * 关键词（标题/内容）
     */
    private String keyword;

    /**
     * 是否已读（0-未读，1-已读）
     */
    private String isRead;
}