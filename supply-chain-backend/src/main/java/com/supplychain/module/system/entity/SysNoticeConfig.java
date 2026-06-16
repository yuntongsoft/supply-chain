package com.supplychain.module.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 消息通知配置 Entity
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_notice_config")
public class SysNoticeConfig extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String noticeName;

    private String noticeCode;

    private String noticeType;

    private String smsEnabled;

    private String sysEnabled;

    private String emailEnabled;

    private String triggerRule;

    private String remark;

    private String status;
}
