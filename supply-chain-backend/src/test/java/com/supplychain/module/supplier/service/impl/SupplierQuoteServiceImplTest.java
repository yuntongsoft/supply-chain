package com.supplychain.module.supplier.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.supplychain.common.ai.AiAdoptionSupport;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.supplier.vo.SupplierQuoteSubmitVO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 报价提交/撤回之后的 AI 回写接线：这两步在锁与事务之外，
 * 一旦挪进事务里，「回滚了的报价」就会留下一条已采纳记录，采纳率再也对不上账。
 * 只 mock 锁、事务模板与回写三处，提交本身的校验不在本文件范围内。
 *
 * @author supply-chain
 * @since 2026-12-05
 */
@ExtendWith(MockitoExtension.class)
class SupplierQuoteServiceImplTest {

    private static final long INQUIRY_ID = 12L;
    private static final long SUPPLIER_ID = 7L;
    private static final long AI_TASK_ID = 91L;
    private static final long OPERATOR_ID = 8L;

    /** 报价识别的两种草稿行：图片与 PDF 记 quote_ocr，表格经模型认表头记 quote_sheet_mapping */
    private static final Set<AiTaskType> RECOGNITION_TASKS =
            Set.of(AiTaskType.QUOTE_OCR, AiTaskType.QUOTE_SHEET_MAPPING);

    @Mock
    private DistributedLock distributedLock;
    @Mock
    private TransactionTemplate transactionTemplate;
    @Mock
    private AiAdoptionSupport aiAdoptionSupport;

    @InjectMocks
    private SupplierQuoteServiceImpl service;

    @Test
    void submitMustAdoptAgainstTheInquiryWithTheSubmittedTaskId() {
        SupplierQuoteSubmitVO vo = new SupplierQuoteSubmitVO();
        vo.setInquiryId(INQUIRY_ID);
        vo.setAiTaskId(AI_TASK_ID);

        withLogin(() -> service.submit(vo, SUPPLIER_ID));

        verify(aiAdoptionSupport).adopt(RECOGNITION_TASKS, AiBizType.INQUIRY_ORDER,
                INQUIRY_ID, AI_TASK_ID, OPERATOR_ID);
    }

    /**
     * 锁内事务抛错时提交没有发生，此时回写就等于把一条没落库的报价标成已采纳
     */
    @Test
    void submitMustNotAdoptWhenTheLockedTransactionFailed() {
        SupplierQuoteSubmitVO vo = new SupplierQuoteSubmitVO();
        vo.setInquiryId(INQUIRY_ID);
        vo.setAiTaskId(AI_TASK_ID);
        givenLockRunsBody();
        doThrow(new BusinessException("INQUIRY_CLOSED", "询价单已关闭"))
                .when(transactionTemplate).executeWithoutResult(any());

        assertThrows(BusinessException.class, () -> service.submit(vo, SUPPLIER_ID));

        verifyNoInteractions(aiAdoptionSupport);
    }

    /**
     * 撤回只退这一家供应商自己的识别草稿：supplierId 少传一个参数，
     * 就会把同单其他供应商已采纳的草稿一起退回
     */
    @Test
    void withdrawMustRevertOnlyThisSuppliersDraft() {
        service.withdraw(INQUIRY_ID, SUPPLIER_ID);

        verify(aiAdoptionSupport).invalidate(RECOGNITION_TASKS, AiBizType.INQUIRY_ORDER,
                INQUIRY_ID, SUPPLIER_ID, "供应商已撤回报价");
    }

    @Test
    void withdrawMustNotRevertWhenTheLockedTransactionFailed() {
        givenLockRunsBody();
        doThrow(new BusinessException("QUOTE_NOT_FOUND", "未找到报价记录"))
                .when(transactionTemplate).executeWithoutResult(any());

        assertThrows(BusinessException.class, () -> service.withdraw(INQUIRY_ID, SUPPLIER_ID));

        verifyNoInteractions(aiAdoptionSupport);
    }

    private void givenLockRunsBody() {
        doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(2)).run();
            return null;
        }).when(distributedLock).executeWithLock(anyString(), anyString(), any(Runnable.class));
    }

    private void withLogin(Runnable action) {
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::isLogin).thenReturn(true);
            stpUtil.when(StpUtil::getLoginIdAsLong).thenReturn(OPERATOR_ID);
            action.run();
        }
    }
}
