package com.supplychain.module.system.dto;

import lombok.Data;

import java.util.List;

/**
 * 管理后台 - 批量发送通知请求 DTO
 */
@Data
public class AdminSendNoticeDTO {

    /**
     * 通知标题
     */
    private String title;

    /**
     * 通知内容
     */
    private String content;

    /**
     * 通知编码
     */
    private String notifyCode;

    /**
     * 接收类型: all-全部 / 0-门店 / 1-供应商 / 2-管理员
     */
    private String receiverType;

    /**
     * 指定接收者ID列表（receiverType != "all" 时使用）
     */
    private List<Long> receiverIds;
}
