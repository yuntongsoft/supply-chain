package com.supplychain.module.system.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.constant.Constants;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.enums.NotifyTypeEnum;
import com.supplychain.common.enums.PushChannelEnum;
import com.supplychain.common.enums.ReceiverTypeEnum;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.system.dto.AdminSendNoticeDTO;
import com.supplychain.module.system.dto.UnreadCountDTO;
import com.supplychain.module.system.entity.SysNotification;
import com.supplychain.module.store.entity.StoreAccount;
import com.supplychain.module.supplier.entity.SupplierAccount;
import com.supplychain.module.store.mapper.StoreAccountMapper;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.supplier.mapper.SupplierAccountMapper;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.system.entity.SysRole;
import com.supplychain.module.system.mapper.SysNotificationMapper;
import com.supplychain.module.system.entity.SysNoticeConfig;
import com.supplychain.module.system.mapper.SysNoticeConfigMapper;
import com.supplychain.module.system.service.SysNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 系统通知 Service 实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysNotificationServiceImpl implements SysNotificationService {

    private final SysNotificationMapper sysNotificationMapper;
    private final SysNoticeConfigMapper sysNoticeConfigMapper;
    private final StoreAccountMapper storeAccountMapper;
    private final SupplierAccountMapper supplierAccountMapper;
    private final StoreMapper storeMapper;
    private final SupplierMapper supplierMapper;

    @Override
    public PageResult<SysNotification> page(PageParam param, Integer receiverType, Long receiverId, String notifyType, 
                                            Boolean unreadOnly, String keyword, String isRead) {
        Page<SysNotification> page = new Page<>(param.getPageNum(), param.getPageSize());
        LambdaQueryWrapper<SysNotification> wrapper = new LambdaQueryWrapper<SysNotification>()
                .eq(receiverType != null, SysNotification::getReceiverType, receiverType)
                .eq(receiverId != null, SysNotification::getReceiverId, receiverId)
                .eq(notifyType != null && !notifyType.isEmpty(), SysNotification::getNotifyType, notifyType)
                .eq(isRead != null && !isRead.isEmpty(), SysNotification::getIsRead, isRead)
                .and(keyword != null && !keyword.isEmpty(), w -> 
                    w.like(SysNotification::getTitle, keyword).or().like(SysNotification::getContent, keyword));
        if (Boolean.TRUE.equals(unreadOnly)) {
            wrapper.eq(SysNotification::getIsRead, 0);
        }
        wrapper.orderByDesc(SysNotification::getCreateTime);
        Page<SysNotification> result = sysNotificationMapper.selectPage(page, wrapper);
        return PageResult.of(result.getRecords(), result.getTotal(), param.getPageNum(), param.getPageSize());
    }

    @Override
    public void sendBatch(List<SysNotification> notifications) {
        for (SysNotification notification : notifications) {
            notification.setIsRead(Constants.UNREAD);
            if (notification.getPushChannel() == null) {
                notification.setPushChannel(PushChannelEnum.INTERNAL.getCode());
            }
            sysNotificationMapper.insert(notification);
        }
        log.info("批量发送消息, 共{}条", notifications.size());
    }

    @Override
    public void markRead(Long id, Long receiverId) {
        SysNotification notification = sysNotificationMapper.selectById(id);
        if (notification != null) {
            SysNotification update = new SysNotification();
            update.setId(id);
            update.setIsRead(Constants.READ);
            update.setReadTime(LocalDateTime.now());
            sysNotificationMapper.updateById(update);
        }
    }

    @Override
    public void markAllRead(Long receiverId, Integer receiverType) {
        List<SysNotification> unreadList = sysNotificationMapper.selectList(
                new LambdaQueryWrapper<SysNotification>()
                        .eq(SysNotification::getIsRead, Constants.UNREAD)
                        .eq(SysNotification::getReceiverId, receiverId)
                        .eq(receiverType != null, SysNotification::getReceiverType, receiverType));
        LocalDateTime now = LocalDateTime.now();
        for (SysNotification notification : unreadList) {
            SysNotification update = new SysNotification();
            update.setId(notification.getId());
            update.setIsRead(Constants.READ);
            update.setReadTime(now);
            sysNotificationMapper.updateById(update);
        }
        log.info("全部标记已读, receiverId: {}, count: {}", receiverId, unreadList.size());
    }

    @Override
    public void markAllReadByFilter(Integer receiverType, String notifyType, String keyword) {
        LambdaUpdateWrapper<SysNotification> wrapper = new LambdaUpdateWrapper<SysNotification>()
                .set(SysNotification::getIsRead, Constants.READ)
                .set(SysNotification::getReadTime, LocalDateTime.now())
                .eq(SysNotification::getIsRead, Constants.UNREAD)
                .eq(receiverType != null, SysNotification::getReceiverType, receiverType)
                .eq(notifyType != null && !notifyType.isEmpty(), SysNotification::getNotifyType, notifyType)
                .and(keyword != null && !keyword.isEmpty(), w ->
                        w.like(SysNotification::getTitle, keyword).or().like(SysNotification::getContent, keyword));
        int count = sysNotificationMapper.update(null, wrapper);
        log.info("按筛选条件全部标记已读, receiverType: {}, notifyType: {}, keyword: {}, count: {}",
                receiverType, notifyType, keyword, count);
    }

    // ==================== 业务通知便捷方法 ====================

    @Override
    public void notifyRequestSubmitted(Long storeId, String storeName, String requestNo, int itemCount) {
        sendToAdmin( NotifyTypeEnum.BUSINESS.getCode(), "PURCHASE_REQUEST",
                "新要货申请",
                String.format("%s 提交了要货申请【%s】，共%d项商品，请及时审核", storeName, requestNo, itemCount));
    }

    @Override
    public void notifyRequestApproved(Long storeId, String requestNo) {
        sendToStore(storeId,  NotifyTypeEnum.BUSINESS.getCode(), "PURCHASE_REQUEST",
                "要货申请通过",
                String.format("您的要货申请【%s】已审核通过，将进入采购流程", requestNo));
    }

    @Override
    public void notifyRequestRejected(Long storeId, String requestNo, String rejectReason) {
        sendToStore(storeId,  NotifyTypeEnum.BUSINESS.getCode(), "PURCHASE_REQUEST",
                "要货申请驳回",
                String.format("您的要货申请【%s】已被驳回，原因：%s", requestNo, rejectReason));
    }

    @Override
    public void notifyInquiryInvite(Long supplierId, String inquiryNo) {
        sendToSupplier(supplierId,  NotifyTypeEnum.BUSINESS.getCode(), "INQUIRY",
                "新询价邀请",
                String.format("您有一笔新的询价【%s】，请及时报价", inquiryNo));
    }

    @Override
    public void notifyQuoteSubmit(String supplierName, String inquiryNo) {
        sendToAdmin( NotifyTypeEnum.BUSINESS.getCode(), "INQUIRY",
                "供应商已报价",
                String.format("%s 已完成询价【%s】的报价", supplierName, inquiryNo));
    }

    @Override
    public void notifyBidWon(Long supplierId, String inquiryNo) {
        sendToSupplier(supplierId,  NotifyTypeEnum.BUSINESS.getCode(),"INQUIRY",
                "中标通知",
                String.format("恭喜！您在询价【%s】中中标，请查看采购单", inquiryNo));
    }

    @Override
    public void notifyBidLost(Long supplierId, String inquiryNo) {
        sendToSupplier(supplierId,  NotifyTypeEnum.BUSINESS.getCode(), "INQUIRY",
                "未中标通知",
                String.format("很遗憾，您在询价【%s】中未中标", inquiryNo));
    }

    @Override
    public void notifyPoCreated(Long supplierId, String orderNo) {
        sendToSupplier(supplierId,  NotifyTypeEnum.BUSINESS.getCode(),"PURCHASE_ORDER",
                "新采购单",
                String.format("您有一笔新的采购单【%s】，请及时配货", orderNo));
    }

    @Override
    public void notifyShipped(Long storeId, String orderNo, String supplierName) {
        sendToStore(storeId,  NotifyTypeEnum.BUSINESS.getCode(),"PURCHASE_ORDER",
                "发货通知",
                String.format("供应商%s已发货，采购单【%s】，请注意收货", supplierName, orderNo));
    }

    @Override
    public void notifyReceived(Long supplierId, String orderNo, String storeName) {
        sendToSupplier(supplierId,  NotifyTypeEnum.BUSINESS.getCode(), "PURCHASE_ORDER",
                "收货确认",
                String.format("门店%s已确认收货，采购单【%s】", storeName, orderNo));
    }

    @Override
    public void notifyAbnormal(Long supplierId, String orderNo) {
        // 通知供应商
        sendToSupplier(supplierId,  NotifyTypeEnum.BUSINESS.getCode(), "PURCHASE_ORDER",
                "履约异常",
                String.format("采购单【%s】出现履约异常，请及时处理", orderNo));
        
        // 通知管理员
        sendToAdmin( NotifyTypeEnum.BUSINESS.getCode(), "PURCHASE_ORDER",
                "履约异常",
                String.format("采购单【%s】出现履约异常，请及时处理", orderNo));
    }
    
    /**
     * 通知门店和供应商（管理员标记异常时使用）
     */
    public void notifyAbnormalToStoreAndSupplier(Long storeId, Long supplierId, String orderNo) {
        // 通知门店
        sendToStore(storeId,  NotifyTypeEnum.BUSINESS.getCode(), "PURCHASE_ORDER",
                "订单异常通知",
                String.format("采购单【%s】被管理员标记为异常，请关注", orderNo));
        
        // 通知供应商
        sendToSupplier(supplierId,  NotifyTypeEnum.BUSINESS.getCode(), "PURCHASE_ORDER",
                "履约异常",
                String.format("采购单【%s】被管理员标记为异常，请及时处理", orderNo));
        
        // 通知管理员
        sendToAdmin( NotifyTypeEnum.BUSINESS.getCode(),"PURCHASE_ORDER",
                "履约异常",
                String.format("采购单【%s】被管理员标记为异常", orderNo));
    }

    @Override
    public void notifyStoreReorderRequest(Long storeId, String orderNo, String reason) {
        sendToStore(storeId, NotifyTypeEnum.BUSINESS.getCode(), "PURCHASE_ORDER",
                "重新发起要货申请",
                String.format("采购单【%s】因异常已终止（原因：%s），请前往【我的】->【新建要货单】重新提交采购需求，可调整数量/规格/供应商", orderNo, reason));
        
        log.info("[通知] 已通知门店 {} 重新发起要货申请，原采购单: {}", storeId, orderNo);
    }

    // ==================== 管理后台便捷方法实现 ====================

    @Override
    public void sendNotice(AdminSendNoticeDTO dto) {
        if (dto.getTitle() == null || dto.getContent() == null) {
            throw new IllegalArgumentException("标题和内容不能为空");
        }
        
        // 直接使用 notifyCode（配置编码）
        String notifyCode = dto.getNotifyCode();
        
        // 如果 notifyCode 为空，默认为系统通知
        if (notifyCode == null) {
           throw new BusinessException("发送通知失败，通知编码notifyCode不能为空");
        }
        LambdaQueryWrapper<SysNoticeConfig> wrapper = new LambdaQueryWrapper<SysNoticeConfig>()
                .eq(SysNoticeConfig::getNoticeCode, notifyCode)
                .eq(SysNoticeConfig::getSysEnabled, StatusEnum.CommontStatus.ENABLED.getValue());
        SysNoticeConfig sysNoticeConfig = sysNoticeConfigMapper.selectOne(wrapper);
        if (sysNoticeConfig == null) {
            throw new BusinessException("发送通知失败，通知编码notifyCode不存在");
        }
        List<SysNotification> batch = new ArrayList<>();

        // receiverType: all-全部 / 0-门店 / 1-供应商 / 2-管理员
        if ("all".equals(dto.getReceiverType())) {
            // 发送给所有门店账号
            List<StoreAccount> stores = storeAccountMapper.selectList(
                    new LambdaQueryWrapper<StoreAccount>().eq(StoreAccount::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));
            for (StoreAccount sa : stores) {
                batch.add(buildNotification(ReceiverTypeEnum.STORE.getCode(), sa.getId(), sysNoticeConfig.getNoticeType(), notifyCode, dto.getTitle(), dto.getContent()));
            }
            // 发送给所有供应商账号
            List<SupplierAccount> suppliers = supplierAccountMapper.selectList(
                    new LambdaQueryWrapper<SupplierAccount>().eq(SupplierAccount::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));
            for (SupplierAccount sa : suppliers) {
                batch.add(buildNotification(ReceiverTypeEnum.SUPPLIER.getCode(), sa.getId(), sysNoticeConfig.getNoticeType(), notifyCode, dto.getTitle(), dto.getContent()));
            }
        } else if (ReceiverTypeEnum.STORE.getCode().equals(dto.getReceiverType()) && dto.getReceiverIds() != null) {
            // 发送给指定门店账号
            for (Long id : dto.getReceiverIds()) {
                batch.add(buildNotification(ReceiverTypeEnum.STORE.getCode(), id, sysNoticeConfig.getNoticeType(), notifyCode, dto.getTitle(), dto.getContent()));
            }
        } else if (ReceiverTypeEnum.SUPPLIER.getCode().equals(dto.getReceiverType()) && dto.getReceiverIds() != null) {
            // 发送给指定供应商账号
            for (Long id : dto.getReceiverIds()) {
                batch.add(buildNotification(ReceiverTypeEnum.SUPPLIER.getCode(), id, sysNoticeConfig.getNoticeType(), notifyCode, dto.getTitle(), dto.getContent()));
            }
        } else if (ReceiverTypeEnum.ADMIN.getCode().equals(dto.getReceiverType()) && dto.getReceiverIds() != null) {
            // 发送给指定管理员
            for (Long id : dto.getReceiverIds()) {
                batch.add(buildNotification(ReceiverTypeEnum.ADMIN.getCode(), id, sysNoticeConfig.getNoticeType(), notifyCode, dto.getTitle(), dto.getContent()));
            }
        } else {
            // 默认作为系统广播（管理员通知）
            batch.add(buildNotification(ReceiverTypeEnum.ADMIN.getCode(), 0L, sysNoticeConfig.getNoticeType(), notifyCode, dto.getTitle(), dto.getContent()));
        }

        if (!batch.isEmpty()) {
            sendBatch(batch);
            log.info("发送通知: title={}, notifyCode={}, receiverType={}, count={}", dto.getTitle(), notifyCode, dto.getReceiverType(), batch.size());
        }
    }

    /**
     * 构建通知对象
     */
    private SysNotification buildNotification(String receiverType, Long receiverId, String notifyType, String notifyCode, String title, String content) {
        SysNotification n = new SysNotification();
        n.setReceiverType(receiverType);
        n.setReceiverId(receiverId);
        n.setNotifyType(notifyType);
        n.setNotifyCode(notifyCode); // 设置通知编码（配置标识）
        n.setTitle(title);
        n.setContent(content);
        n.setIsRead(Constants.UNREAD);
        n.setPushChannel(PushChannelEnum.INTERNAL.getCode());
        return n;
    }

    @Override
    public void enrichWithReceiverInfo(List<SysNotification> notifications) {
        if (notifications == null || notifications.isEmpty()) return;

        // 收集需要查询的账号ID（按类型分组）
        List<Long> storeAccountIds = notifications.stream()
                .filter(n -> n.getReceiverType() != null && ReceiverTypeEnum.STORE.getCode().equals(n.getReceiverType()) && n.getReceiverId() != null)
                .map(SysNotification::getReceiverId).collect(Collectors.toList());
        List<Long> supplierAccountIds = notifications.stream()
                .filter(n -> n.getReceiverType() != null && ReceiverTypeEnum.SUPPLIER.getCode().equals(n.getReceiverType()) && n.getReceiverId() != null)
                .map(SysNotification::getReceiverId).collect(Collectors.toList());

        // 批量查询账号信息
        Map<Long, StoreAccount> storeAccountMap = new HashMap<>();
        if (!storeAccountIds.isEmpty()) {
            storeAccountMapper.selectBatchIds(storeAccountIds)
                    .forEach(a -> storeAccountMap.put(a.getId(), a));
        }
        Map<Long, SupplierAccount> supplierAccountMap = new HashMap<>();
        if (!supplierAccountIds.isEmpty()) {
            supplierAccountMapper.selectBatchIds(supplierAccountIds)
                    .forEach(a -> supplierAccountMap.put(a.getId(), a));
        }

        // 批量查询门店/供应商名称
        Map<Long, String> storeNameMap = new HashMap<>();
        if (!storeAccountMap.isEmpty()) {
            List<Long> storeIds = storeAccountMap.values().stream()
                    .map(StoreAccount::getStoreId).distinct().collect(Collectors.toList());
            storeMapper.selectBatchIds(storeIds)
                    .forEach(s -> storeNameMap.put(s.getId(), s.getStoreName()));
        }
        Map<Long, String> supplierNameMap = new HashMap<>();
        if (!supplierAccountMap.isEmpty()) {
            List<Long> supplierIds = supplierAccountMap.values().stream()
                    .map(SupplierAccount::getSupplierId).distinct().collect(Collectors.toList());
            supplierMapper.selectBatchIds(supplierIds)
                    .forEach(s -> supplierNameMap.put(s.getId(), s.getSupplierName()));
        }

        // 填充每条通知的接收人信息
        for (SysNotification n : notifications) {
            if (n.getReceiverType() == null) continue;
            if(ReceiverTypeEnum.ADMIN.getCode().equals(n.getReceiverType())){
                n.setReceiverName("平台管理员");
                n.setReceiverAccount("admin");
            }
            if(ReceiverTypeEnum.STORE.getCode().equals(n.getReceiverType())){
                StoreAccount account = storeAccountMap.get(n.getReceiverId());
                if (account != null) {
                    n.setReceiverAccount(account.getAccount());
                    n.setReceiverName(storeNameMap.getOrDefault(account.getStoreId(), "未知门店"));
                } else {
                    n.setReceiverName("门店账号#" + n.getReceiverId());
                }
            }
            if(ReceiverTypeEnum.SUPPLIER.getCode().equals(n.getReceiverType())){
                SupplierAccount account = supplierAccountMap.get(n.getReceiverId());
                if (account != null) {
                    n.setReceiverAccount(account.getAccount());
                    n.setReceiverName(supplierNameMap.getOrDefault(account.getSupplierId(), "未知供应商"));
                } else {
                    n.setReceiverName("供应商账号#" + n.getReceiverId());
                }
            }
        }
    }

    // ==================== 配置关联查询方法实现 ====================

    /**
     * 将通知类型编码转换为配置编码（兼容旧逻辑）
     * notifyType (枚举code: "0","1","2","3") → notifyCode (枚举name: "SYSTEM","PURCHASE_REQUEST"...)
     * 
     * 仅用于兼容旧通知数据，新逻辑应直接使用 notifyCode
     */
    private String convertToNoticeCode(String notifyType) {
        if (notifyType == null) return null;
        
        // 如果已经是枚举名称，直接返回
        try {
            NotifyTypeEnum.valueOf(notifyType);
            return notifyType;
        } catch (IllegalArgumentException e) {
            // 不是枚举名称，继续转换
        }
        
        // 根据 code 查找枚举，然后返回 name
        NotifyTypeEnum enumItem = NotifyTypeEnum.getByCode(notifyType);
        if (enumItem != null) {
            return enumItem.name(); // 返回 "SYSTEM", "PURCHASE_REQUEST" 等
        }
        
        // 未找到，返回原值
        return notifyType;
    }

    // ==================== 私有辅助方法 ====================

    /**
     * 发送通知给门店：根据门店ID查找对应账号，向每个账号各发一条
     */
    private void sendToStore(Long storeId, String notifyType, String notifyCode, String title, String content) {
        List<StoreAccount> accounts = storeAccountMapper.selectList(
                new LambdaQueryWrapper<StoreAccount>()
                        .eq(StoreAccount::getStoreId, storeId)
                        .eq(StoreAccount::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));
        if (accounts.isEmpty()) {
            log.debug("[通知] 门店 {} 无启用的账号，跳过发送", storeId);
            return;
        }
        for (StoreAccount account : accounts) {
            doSend(ReceiverTypeEnum.STORE.getCode(), account.getId(), notifyType, notifyCode, title, content);
        }
    }

    /**
     * 发送通知给供应商：根据供应商ID查找对应账号，向每个账号各发一条
     */
    private void sendToSupplier(Long supplierId, String notifyType, String notifyCode, String title, String content) {
        List<SupplierAccount> accounts = supplierAccountMapper.selectList(
                new LambdaQueryWrapper<SupplierAccount>()
                        .eq(SupplierAccount::getSupplierId, supplierId)
                        .eq(SupplierAccount::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()));
        if (accounts.isEmpty()) {
            log.debug("[通知] 供应商 {} 无启用的账号，跳过发送", supplierId);
            return;
        }
        for (SupplierAccount account : accounts) {
            doSend(ReceiverTypeEnum.SUPPLIER.getCode(), account.getId(), notifyType, notifyCode, title, content);
        }
    }

    private void sendToAdmin(String notifyType, String notifyCode, String title, String content) {
        doSend(ReceiverTypeEnum.ADMIN.getCode(), 0L, notifyType, notifyCode, title, content);
    }

    private void doSend(String receiverType, Long receiverId, String notifyType, String notifyCode, String title, String content) {
        // 检查通知配置：是否启用该类型通知 + 站内信渠道是否开启
        if (!isNotificationEnabled(notifyCode, "sys")) {
            log.debug("[通知] 类型 {} 已禁用或未配置，跳过发送", notifyCode != null ? notifyCode : notifyType);
            return;
        }

        // 检查用户级通知偏好：门店/供应商是否关闭了个人通知
        if (!isUserNotificationEnabled(receiverType, receiverId)) {
            log.debug("[通知] 用户 receiverType={}, receiverId={} 已关闭通知，跳过发送", receiverType, receiverId);
            return;
        }

        SysNotification notification = new SysNotification();
        notification.setReceiverType(receiverType);
        notification.setReceiverId(receiverId);
        notification.setNotifyType(notifyType);
        notification.setNotifyCode(notifyCode); // 设置通知编码（配置标识）
        notification.setTitle(title);
        notification.setContent(content);
        notification.setIsRead(Constants.UNREAD);
        notification.setPushChannel(PushChannelEnum.INTERNAL.getCode());
        sysNotificationMapper.insert(notification);
        log.debug("[通知] type={}, code={}, title={}, receiverType={}, receiverId={}", notifyType, notifyCode, title, receiverType, receiverId);
    }

    /**
     * 检查用户级通知偏好是否允许发送
     * @param receiverType 接收者类型：0-门店 1-供应商 2-管理员
     * @param receiverId   接收者ID
     * @return true=允许 false=用户已关闭
     */
    private boolean isUserNotificationEnabled(String receiverType, Long receiverId) {
        // 管理员通知（receiverType=2）始终发送
        if (ReceiverTypeEnum.ADMIN.getCode().equals(receiverType)) {
            return true;
        }
        // receiverId=0 表示广播，不检查用户偏好
        if (receiverId == null || receiverId == 0L) {
            return true;
        }
        if (ReceiverTypeEnum.STORE.getCode().equals(receiverType)) {
            // 门店账号
            StoreAccount account = storeAccountMapper.selectById(receiverId);
            if (account == null) return true;
            // null 或 1 表示关闭，0 表示开启
            return account.getNotificationEnabled() == null || !StatusEnum.CommontStatus.DISABLED.getValue().equals(account.getNotificationEnabled());
        } else if (ReceiverTypeEnum.SUPPLIER.getCode().equals(receiverType)) {
            // 供应商账号
            SupplierAccount account = supplierAccountMapper.selectById(receiverId);
            if (account == null) return true;
            return account.getNotificationEnabled() == null || !StatusEnum.CommontStatus.DISABLED.getValue().equals(account.getNotificationEnabled());
        }
        return true;
    }

    /**
     * 检查通知配置是否允许发送
     * @param noticeCode 通知编码（对应 sys_notice_config.notice_code）
     * @param channel    渠道: "sys"-站内信 "sms"-短信 "email"-邮件
     * @return true=允许发送 false=禁止发送
     */
    private boolean isNotificationEnabled(String noticeCode, String channel) {
        SysNoticeConfig config = sysNoticeConfigMapper.selectOne(
                new LambdaQueryWrapper<SysNoticeConfig>()
                        .eq(SysNoticeConfig::getNoticeCode, noticeCode));
        if (config == null) {
            // 未配置的通知类型默认允许发送
            return true;
        }
        // status: 0=启用, 1=禁用
        if (StatusEnum.CommontStatus.DISABLED.getValue().equals(config.getStatus())) {
            return false;
        }
        // 检查对应渠道是否开启
        return switch (channel) {
            case "sys" -> StatusEnum.CommontStatus.ENABLED.getValue().equals(config.getSysEnabled());
            case "sms" -> StatusEnum.CommontStatus.ENABLED.getValue().equals(config.getSmsEnabled());
            case "email" -> StatusEnum.CommontStatus.ENABLED.getValue().equals(config.getEmailEnabled());
            default -> true;
        };
    }
}
