package com.supplychain.module.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 消息通知配置 Entity
 *
 * @author supply-chain
 * @since 2026-06-12
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_notice_config")
public class SysNoticeConfig extends BaseEntity {

    /** 配置主键，自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 通知名称，如“要货单已提交” */
    private String noticeName;

    /** 通知编码，全局唯一，业务代码按此编码引用通知模板 */
    private String noticeCode;

    /** 通知类型：business 业务通知、warning 预警提醒、system 系统消息 */
    private String noticeType;

    /** 短信渠道开关：0 关闭、1 开启 */
    private String smsEnabled;

    /** 站内信渠道开关：0 关闭、1 开启 */
    private String sysEnabled;

    /** 邮件渠道开关：0 关闭、1 开启 */
    private String emailEnabled;

    /** 触发规则说明，描述在哪个业务节点发出该通知 */
    private String triggerRule;

    /** 备注 */
    private String remark;

    /** 状态：0 启用、1 禁用 */
    private String status;
}
