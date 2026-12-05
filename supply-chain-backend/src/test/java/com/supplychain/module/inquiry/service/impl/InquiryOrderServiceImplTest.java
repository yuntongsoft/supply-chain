package com.supplychain.module.inquiry.service.impl;

import com.supplychain.common.ai.AiAdoptionSupport;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;

/**
 * 关闭询价单之后的失效回退接线：这里的 bizType 必须与落 ai_task_log 时写的那一列同名，
 * 写错字符串不会报错，只会让这张单上的已采纳行永远留在分子里。
 *
 * @author supply-chain
 * @since 2026-12-05
 */
@ExtendWith(MockitoExtension.class)
class InquiryOrderServiceImplTest {

    private static final long INQUIRY_ID = 12L;

    @Mock
    private InquiryOrderMapper inquiryOrderMapper;
    @Mock
    private AiAdoptionSupport aiAdoptionSupport;

    @InjectMocks
    private InquiryOrderServiceImpl service;

    /**
     * 关单要退的是这张单上所有环节的采纳（走 task 为 null 的那个重载），
     * 指定环节会漏掉别处落下的草稿
     */
    @Test
    void closeMustRevertEveryAdoptedRowOnThisInquiry() {
        service.closeInquiry(INQUIRY_ID);

        ArgumentCaptor<InquiryOrder> patch = ArgumentCaptor.forClass(InquiryOrder.class);
        verify(inquiryOrderMapper).updateById(patch.capture());
        assertEquals(StatusEnum.InquiryStatus.CLOSED.getValue(), patch.getValue().getStatus());
        verify(aiAdoptionSupport).invalidate(AiBizType.INQUIRY_ORDER, INQUIRY_ID, "询价单已关闭");
    }
}
