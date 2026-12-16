package com.supplychain.module.purchase.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.dto.PageParam;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import com.supplychain.module.purchase.mapper.PurchaseRequestMapper;
import com.supplychain.module.purchase.vo.PurchaseRequestQueryVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 后台要货列表的区间筛选要与报表「要货单量」同口径，否则统计里有数、点进列表却筛不出；
 * 不填区间时这段条件必须整段消失，不然默认列表会被隐式截断成近一段时间。
 *
 * @author supply-chain
 * @since 2026-12-16
 */
@ExtendWith(MockitoExtension.class)
class PurchaseRequestServiceImplTest {

    @Mock
    private PurchaseRequestMapper purchaseRequestMapper;

    @InjectMocks
    private PurchaseRequestServiceImpl service;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, PurchaseRequest.class));
    }

    @Test
    void rangeFilterFollowsSubmitTime() {
        givenEmptyPage();
        PurchaseRequestQueryVO queryVO = new PurchaseRequestQueryVO();
        queryVO.setStartTime(LocalDateTime.of(2026, 12, 1, 0, 0));
        queryVO.setEndTime(LocalDateTime.of(2026, 12, 10, 23, 59, 59));

        service.page(new PageParam(), queryVO);

        String where = capturedListSql();
        assertTrue(where.contains("COALESCE(submit_time, create_time) >="), where);
        assertTrue(where.contains("COALESCE(submit_time, create_time) <="), where);
    }

    @Test
    void rangeFilterStaysOutWhenNoWindowAsked() {
        givenEmptyPage();

        service.page(new PageParam(), null);

        assertFalse(capturedListSql().contains("submit_time"), capturedListSql());
    }

    private void givenEmptyPage() {
        when(purchaseRequestMapper.selectPage(any(), any())).thenReturn(new Page<PurchaseRequest>());
    }

    private String capturedListSql() {
        ArgumentCaptor<LambdaQueryWrapper<PurchaseRequest>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(purchaseRequestMapper).selectPage(any(), captor.capture());
        return captor.getValue().getSqlSegment();
    }
}
