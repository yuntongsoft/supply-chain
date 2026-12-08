package com.supplychain.module.system.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.constant.Constants;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.enums.ReceiverTypeEnum;
import com.supplychain.module.store.mapper.StoreAccountMapper;
import com.supplychain.module.store.mapper.StoreMapper;
import com.supplychain.module.supplier.mapper.SupplierAccountMapper;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import com.supplychain.module.system.entity.SysNotification;
import com.supplychain.module.system.mapper.SysNotificationMapper;
import com.supplychain.module.system.mapper.SysNoticeConfigMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 未读角标与消息列表的未读点必须同一口径：角标一旦与列表脱钩，门店按数字点进去
 * 对不上条数，就再不会信首页的任何计数。
 *
 * @author supply-chain
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
class SysNotificationServiceImplTest {

    private static final Long RECEIVER_ID = 7L;

    @Mock
    private SysNotificationMapper sysNotificationMapper;

    @Mock
    private SysNoticeConfigMapper sysNoticeConfigMapper;

    @Mock
    private StoreAccountMapper storeAccountMapper;

    @Mock
    private SupplierAccountMapper supplierAccountMapper;

    @Mock
    private StoreMapper storeMapper;

    @Mock
    private SupplierMapper supplierMapper;

    private SysNotificationServiceImpl service;

    /**
     * 脱离 MyBatis-Plus 容器时 lambda 列缓存不会装填，
     * 解析 is_read 这类列名会直接抛「can not find lambda cache」
     */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, SysNotification.class));
    }

    @BeforeEach
    void setUp() {
        service = new SysNotificationServiceImpl(sysNotificationMapper, sysNoticeConfigMapper,
                storeAccountMapper, supplierAccountMapper, storeMapper, supplierMapper);
    }

    /**
     * 角标数就是列表里的未读条数：两侧都要带接收人、接收者类型与未读标记三个条件，
     * 少掉 is_read 会把已读历史一并算进角标。
     */
    @Test
    void unreadCountSharesThePredicateWithUnreadOnlyList() {
        when(sysNotificationMapper.selectCount(any())).thenReturn(3L);
        assertEquals(3L, service.countUnread(ReceiverTypeEnum.STORE.getCode(), RECEIVER_ID));

        LambdaQueryWrapper<SysNotification> counted = captureCountWrapper();
        String countSql = counted.getSqlSegment();
        List<Object> countParams = List.copyOf(counted.getParamNameValuePairs().values());
        assertTrue(countParams.contains(Constants.UNREAD), "计数没带未读标记: " + countSql);

        when(sysNotificationMapper.selectPage(any(), any())).thenReturn(new Page<SysNotification>());
        service.page(new PageParam(), ReceiverTypeEnum.STORE.getCode(), RECEIVER_ID, null, true, null, null);
        LambdaQueryWrapper<SysNotification> listed = captureListWrapper();
        String listSql = listed.getSqlSegment();

        for (String column : List.of("receiver_type", "receiver_id", "is_read")) {
            assertTrue(countSql.contains(column), "计数缺少 " + column + ": " + countSql);
            assertTrue(listSql.contains(column), "列表缺少 " + column + ": " + listSql);
        }
        assertTrue(listed.getParamNameValuePairs().values().contains(Constants.UNREAD),
                "列表没按未读筛: " + listSql);
    }

    @SuppressWarnings("unchecked")
    private LambdaQueryWrapper<SysNotification> captureCountWrapper() {
        ArgumentCaptor<LambdaQueryWrapper<SysNotification>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(sysNotificationMapper).selectCount(captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private LambdaQueryWrapper<SysNotification> captureListWrapper() {
        ArgumentCaptor<LambdaQueryWrapper<SysNotification>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(sysNotificationMapper).selectPage(any(), captor.capture());
        return captor.getValue();
    }
}
