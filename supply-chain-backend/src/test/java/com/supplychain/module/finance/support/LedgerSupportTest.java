package com.supplychain.module.finance.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.finance.dto.LedgerMoveDTO;
import com.supplychain.module.finance.entity.LedgerEntry;
import com.supplychain.module.finance.mapper.LedgerEntryMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 台账唯一写入口单元测试：幂等键拼法、金额方向由分录类型说了算、到期日只落收货行、
 * 作废只写反向行且落在当天。这四条在页面上都看不出对错，只在月底对账的差额里现形。
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@ExtendWith(MockitoExtension.class)
class LedgerSupportTest {

    private static final Long SUPPLIER_ID = 30L;
    private static final Long ORIGIN_ID = 500L;
    private static final Long ORDER_ID = 900L;
    private static final LocalDate BIZ_DATE = LocalDate.of(2026, 11, 1);
    private static final LocalDateTime EVENT_TIME = LocalDateTime.of(2026, 12, 8, 23, 10);

    @Mock
    private LedgerEntryMapper ledgerEntryMapper;
    @InjectMocks
    private LedgerSupport ledgerSupport;

    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, LedgerEntry.class));
    }

    @Test
    void zeroOrMissingAmountSkipsTheWrite() {
        assertNull(ledgerSupport.record(cmd(StatusEnum.LedgerEntryType.PURCHASE_ORDER, null)));
        assertNull(ledgerSupport.record(cmd(StatusEnum.LedgerEntryType.PURCHASE_ORDER, "0.00")));

        verifyNoInteractions(ledgerEntryMapper);
    }

    /**
     * 键的拼法与分隔符都照抄迁移 2026-12-10 第 5 节：改了这边，重跑回填就会插出第二份
     */
    @Test
    void recordBuildsTheBackfillKeyAndRoundsToTheAmountColumn() {
        ledgerSupport.record(cmd(StatusEnum.LedgerEntryType.PURCHASE_ORDER, "9.875"));

        LedgerEntry written = inserted(1).get(0);
        assertEquals("1:purchase_order_item:9001", written.getIdempotencyKey());
        assertEquals(LedgerSupport.PARTY_SUPPLIER, written.getPartyType());
        assertEquals("9.88", written.getAmount().toPlainString());
        assertEquals(SUPPLIER_ID, written.getPartyId());
        assertEquals(ORDER_ID, written.getOrderId());
    }

    /**
     * 到期日是账龄唯一的锚点：发票与付款带上自己的票据日，账龄就会把开票日当成欠款到期日
     */
    @Test
    void dueDateLandsOnlyOnReceivingRows() {
        LocalDate due = LocalDate.of(2026, 12, 31);
        LedgerMoveDTO invoice = cmd(StatusEnum.LedgerEntryType.INVOICE, "1200.00");
        invoice.setDueDate(due);

        ledgerSupport.record(receiving("1200.00", due));
        ledgerSupport.record(invoice);

        List<LedgerEntry> rows = inserted(2);
        assertEquals(due, rows.get(0).getDueDate());
        assertNull(rows.get(1).getDueDate(), "非收货行也落了到期日");
    }

    /**
     * 提交与审核只补填业务日期，不覆盖人已填的值，所以两级回落都要成立
     */
    @Test
    void bizDateFallsBackToTheEventTimeThenToToday() {
        LedgerMoveDTO dated = cmd(StatusEnum.LedgerEntryType.PURCHASE_ORDER, "100.00");
        dated.setBizDate(null);
        dated.setEventTime(EVENT_TIME);
        LedgerMoveDTO undated = cmd(StatusEnum.LedgerEntryType.PURCHASE_ORDER, "200.00");
        undated.setBizDate(null);

        ledgerSupport.record(dated);
        ledgerSupport.record(undated);

        List<LedgerEntry> rows = inserted(2);
        assertEquals(EVENT_TIME.toLocalDate(), rows.get(0).getBizDate(), "未填业务日期时没退回事件时间");
        assertEquals(EVENT_TIME, rows.get(0).getEventTime());
        assertEquals(LocalDate.now(), rows.get(1).getBizDate());
    }

    /**
     * 退供写成正数会让应付翻倍，下单写成负数会让承诺凭空消失，两种在页面上都是一个正常的数字
     */
    @Test
    void signFollowsTheEntryTypeNotTheCaller() {
        BusinessException returned = assertThrows(BusinessException.class,
                () -> ledgerSupport.record(cmd(StatusEnum.LedgerEntryType.PURCHASE_RETURN, "500.00")));
        assertEquals("LEDGER_SIGN_MISMATCH", returned.getErrorCode());

        BusinessException commitment = assertThrows(BusinessException.class,
                () -> ledgerSupport.record(cmd(StatusEnum.LedgerEntryType.PURCHASE_ORDER, "-500.00")));
        assertEquals("LEDGER_SIGN_MISMATCH", commitment.getErrorCode());

        verifyNoInteractions(ledgerEntryMapper);
    }

    /**
     * 退供作废把已冲减的应付恢复回来，金额是正数：把它列进 NEGATIVE_VALUES，恢复就变成第二笔欠款
     */
    @Test
    void returnReverseCarriesAPositiveAmount() {
        ledgerSupport.record(cmd(StatusEnum.LedgerEntryType.PURCHASE_RETURN_REVERSE, "500.00"));

        LedgerEntry written = inserted(1).get(0);
        assertEquals(StatusEnum.LedgerEntryType.PURCHASE_RETURN_REVERSE.getValue(), written.getEntryType());
        assertEquals("500.00", written.getAmount().toPlainString());
    }

    @Test
    void missingPartyOrSourceCannotBeIdempotent() {
        LedgerMoveDTO noParty = cmd(StatusEnum.LedgerEntryType.PURCHASE_ORDER, "100.00");
        noParty.setPartyId(null);
        LedgerMoveDTO noSource = cmd(StatusEnum.LedgerEntryType.PURCHASE_ORDER, "100.00");
        noSource.setSourceId(null);

        BusinessException party = assertThrows(BusinessException.class, () -> ledgerSupport.record(noParty));
        assertEquals("LEDGER_PARTY_MISSING", party.getErrorCode());

        BusinessException source = assertThrows(BusinessException.class, () -> ledgerSupport.record(noSource));
        assertEquals("LEDGER_SOURCE_MISSING", source.getErrorCode());

        verifyNoInteractions(ledgerEntryMapper);
    }

    /**
     * 重跑回填与并发重试都会撞唯一键：撞键不是失败，而是「这一笔已经在账上了」
     */
    @Test
    void duplicateKeyReusesTheRowAlreadyOnTheBook() {
        doThrow(new DuplicateKeyException("uk_idempotency"))
                .when(ledgerEntryMapper).insert(any(LedgerEntry.class));
        when(ledgerEntryMapper.selectOne(any()))
                .thenReturn(row(777L, StatusEnum.LedgerEntryType.PURCHASE_ORDER, "100.00"));

        assertEquals(777L, ledgerSupport.record(cmd(StatusEnum.LedgerEntryType.PURCHASE_ORDER, "100.00")).longValue());
    }

    /**
     * 收货与付款一旦入账只能靠反向行调整：原地改额会让「台账累计 = 实际应付」无法自证
     */
    @Test
    void onlyTheCommitmentRowMayBeRestated() {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> ledgerSupport.restateCommitment(cmd(StatusEnum.LedgerEntryType.PURCHASE_RECEIVING, "100.00")));

        assertEquals("LEDGER_RESTATE_UNSUPPORTED", exception.getErrorCode());
        verifyNoInteractions(ledgerEntryMapper);
    }

    @Test
    void restateLeavesAnUnchangedAmountAlone() {
        when(ledgerEntryMapper.selectOne(any()))
                .thenReturn(row(ORIGIN_ID, StatusEnum.LedgerEntryType.PURCHASE_ORDER, "1000.00"));

        ledgerSupport.restateCommitment(cmd(StatusEnum.LedgerEntryType.PURCHASE_ORDER, "1000.00"));

        verify(ledgerEntryMapper, never()).updateById(any(LedgerEntry.class));
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntry.class));
    }

    /**
     * 只带 id / amount / remark 才叫改金额：实体里其余非空字段会被 updateById 一起写回去，
     * 业务日期跟着动就等于改写了已交付期间
     */
    @Test
    void restateTouchesNothingButTheAmountAndTheRemark() {
        when(ledgerEntryMapper.selectOne(any()))
                .thenReturn(row(ORIGIN_ID, StatusEnum.LedgerEntryType.PURCHASE_ORDER, "1000.00"));
        LedgerMoveDTO restate = cmd(StatusEnum.LedgerEntryType.PURCHASE_ORDER, "1200.50");
        restate.setRemark("改单价重述");
        restate.setBizDate(LocalDate.of(2026, 12, 9));

        ledgerSupport.restateCommitment(restate);

        ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerEntryMapper).updateById(captor.capture());
        LedgerEntry patch = captor.getValue();
        assertEquals(ORIGIN_ID, patch.getId());
        assertEquals("1200.50", patch.getAmount().toPlainString());
        assertEquals("改单价重述", patch.getRemark());
        assertNull(patch.getEntryType());
        assertNull(patch.getBizDate(), "重述改写了业务日期");
        assertNull(patch.getIdempotencyKey());
        assertNull(patch.getPartyId());
    }

    /**
     * 明细数量或单价被清零以后，既有承诺行要跟着落到 0：留着旧金额等于账上挂着一笔没人承诺过的钱，
     * 台账页的承诺列与采购单页的小计就又对不上了
     */
    @Test
    void restateToZeroBringsTheExistingRowDown() {
        when(ledgerEntryMapper.selectOne(any()))
                .thenReturn(row(ORIGIN_ID, StatusEnum.LedgerEntryType.PURCHASE_ORDER, "1000.00"));

        ledgerSupport.restateCommitment(cmd(StatusEnum.LedgerEntryType.PURCHASE_ORDER, "0.00"));

        ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerEntryMapper).updateById(captor.capture());
        assertEquals(0, captor.getValue().getAmount().signum());
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntry.class));
    }

    /**
     * 从没入过账的承诺不落 0 金额的新行，与 record 的跳过口径一致，流水列表里不出现空行
     */
    @Test
    void restateToZeroDoesNotWriteANewRow() {
        ledgerSupport.restateCommitment(cmd(StatusEnum.LedgerEntryType.PURCHASE_ORDER, "0.00"));

        verify(ledgerEntryMapper, never()).insert(any(LedgerEntry.class));
        verify(ledgerEntryMapper, never()).updateById(any(LedgerEntry.class));
    }

    @Test
    void restateWritesTheRowWhenItWasNeverRecorded() {
        ledgerSupport.restateCommitment(cmd(StatusEnum.LedgerEntryType.PURCHASE_ORDER, "1200.50"));

        assertEquals("1:purchase_order_item:9001", inserted(1).get(0).getIdempotencyKey());
        verify(ledgerEntryMapper, never()).updateById(any(LedgerEntry.class));
    }

    @Test
    void reverseRejectsMissingAndAlreadyReversedRows() {
        BusinessException missing = assertThrows(BusinessException.class,
                () -> ledgerSupport.reverse(ORIGIN_ID, 7L, "李四", "作废"));
        assertEquals("LEDGER_ENTRY_NOT_FOUND", missing.getErrorCode());

        LedgerEntry counter = row(ORIGIN_ID, StatusEnum.LedgerEntryType.PURCHASE_ORDER_REVERSE, "-1000.00");
        counter.setReverseOf(ORIGIN_ID - 1);
        when(ledgerEntryMapper.selectById(ORIGIN_ID)).thenReturn(counter);

        BusinessException twice = assertThrows(BusinessException.class,
                () -> ledgerSupport.reverse(ORIGIN_ID, 7L, "李四", "作废"));
        assertEquals("LEDGER_ALREADY_REVERSED", twice.getErrorCode());
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntry.class));
    }

    /**
     * 折让没有对应的作废类型：要冲掉它只能再登一笔，写一条 0 额反向行会被 record 当空跳掉
     */
    @Test
    void allowanceHasNoCounterpart() {
        when(ledgerEntryMapper.selectById(ORIGIN_ID))
                .thenReturn(row(ORIGIN_ID, StatusEnum.LedgerEntryType.ALLOWANCE, "-200.00"));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> ledgerSupport.reverse(ORIGIN_ID, 7L, "李四", "作废"));
        assertEquals("LEDGER_REVERSE_UNSUPPORTED", exception.getErrorCode());
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntry.class));
    }

    /**
     * 反向行落在作废当天所属期间、不带到期日，历史期间因此保持已交付的数字
     */
    @Test
    void reverseWritesACounterRowIntoTheCurrentPeriod() {
        LedgerEntry origin = row(ORIGIN_ID, StatusEnum.LedgerEntryType.PURCHASE_RECEIVING, "1200.00");
        origin.setDueDate(LocalDate.of(2026, 12, 1));
        origin.setBizDate(BIZ_DATE);
        origin.setSourceType(LedgerSupport.SRC_RECEIVING_ITEM);
        origin.setSourceId(9101L);
        when(ledgerEntryMapper.selectById(ORIGIN_ID)).thenReturn(origin);

        ledgerSupport.reverse(ORIGIN_ID, 7L, "李四", "收货录错作废");

        LedgerEntry counter = inserted(1).get(0);
        assertEquals(StatusEnum.LedgerEntryType.PURCHASE_RECEIVING_REVERSE.getValue(), counter.getEntryType());
        assertEquals("-1200.00", counter.getAmount().toPlainString());
        assertEquals(LocalDate.now(), counter.getBizDate(), "反向行没有落在作废当天");
        assertEquals(ORIGIN_ID, counter.getReverseOf());
        assertNull(counter.getDueDate(), "反向行带上到期日会让账龄多出一个不存在的应付槽位");
        assertEquals("8:receiving_item:9101", counter.getIdempotencyKey());
        assertEquals(SUPPLIER_ID, counter.getPartyId());
        assertEquals(ORDER_ID, counter.getOrderId());
        assertEquals("李四", counter.getOperatorName());
        assertNotNull(counter.getEventTime());
    }

    /**
     * 退供行本身是负数，作废后恢复应付必须是正数：方向由被冲销那一行决定，不是由调用方决定
     */
    @Test
    void reversingAReturnRestoresThePayable() {
        when(ledgerEntryMapper.selectById(ORIGIN_ID))
                .thenReturn(row(ORIGIN_ID, StatusEnum.LedgerEntryType.PURCHASE_RETURN, "-500.00"));

        ledgerSupport.reverse(ORIGIN_ID, 7L, "李四", "退供作废");

        LedgerEntry counter = inserted(1).get(0);
        assertEquals(StatusEnum.LedgerEntryType.PURCHASE_RETURN_REVERSE.getValue(), counter.getEntryType());
        assertEquals("500.00", counter.getAmount().toPlainString());
    }

    /**
     * 结算单作废的重复点击必须回到同一条反向行，否则一笔付款被冲两次
     */
    @Test
    void reverseTwiceReturnsTheCounterRowAlreadyWritten() {
        when(ledgerEntryMapper.selectById(ORIGIN_ID))
                .thenReturn(row(ORIGIN_ID, StatusEnum.LedgerEntryType.PAYMENT, "300.00"));
        when(ledgerEntryMapper.selectOne(any()))
                .thenReturn(row(611L, StatusEnum.LedgerEntryType.BILL_REVERSE, "-300.00"));

        assertEquals(611L, ledgerSupport.reverse(ORIGIN_ID, 7L, "李四", "重复作废").longValue());
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntry.class));
    }

    @Test
    void reverseByKeyResolvesTheRowFromItsSource() {
        LedgerEntry origin = row(ORIGIN_ID, StatusEnum.LedgerEntryType.PURCHASE_ORDER, "1000.00");
        when(ledgerEntryMapper.selectOne(any())).thenReturn(origin).thenReturn(null);
        when(ledgerEntryMapper.selectById(ORIGIN_ID)).thenReturn(origin);
        when(ledgerEntryMapper.insert(any(LedgerEntry.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, LedgerEntry.class).setId(600L);
            return 1;
        });

        assertEquals(600L, ledgerSupport.reverseByKey(StatusEnum.LedgerEntryType.PURCHASE_ORDER.getValue(),
                LedgerSupport.SRC_PURCHASE_ORDER_ITEM, 9001L, 7L, "李四", "整单作废").longValue());
        assertEquals("7:purchase_order_item:9001", inserted(1).get(0).getIdempotencyKey());
    }

    @Test
    void reverseByKeyIgnoresRowsThatNeverEntered() {
        assertNull(ledgerSupport.reverseByKey(StatusEnum.LedgerEntryType.PURCHASE_RECEIVING.getValue(),
                LedgerSupport.SRC_RECEIVING_ITEM, 9101L, 7L, "李四", "收货作废"));

        verify(ledgerEntryMapper, never()).selectById(any());
        verify(ledgerEntryMapper, never()).insert(any(LedgerEntry.class));
    }

    /**
     * 整单作废逐行回冲：反向行再进这个列表就会被再冲一次，余额凭空少一倍
     */
    @Test
    void listForwardRowsSkipsTheCounterRows() {
        when(ledgerEntryMapper.selectList(any())).thenReturn(List.of());

        ledgerSupport.listForwardByOrder(ORDER_ID, StatusEnum.LedgerEntryType.PURCHASE_ORDER.getValue());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<LedgerEntry>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(ledgerEntryMapper).selectList(captor.capture());
        LambdaQueryWrapper<LedgerEntry> wrapper = captor.getValue();
        assertTrue(wrapper.getSqlSegment().contains("reverse_of IS NULL"),
                "整单作废会把反向行也捞进来: " + wrapper.getSqlSegment());
        assertTrue(wrapper.getSqlSegment().contains("order_id"), "没有按采购单收口");
        assertTrue(wrapper.getParamNameValuePairs().containsValue(ORDER_ID));
    }

    private LedgerMoveDTO cmd(StatusEnum.LedgerEntryType type, String amount) {
        return LedgerMoveDTO.builder()
                .entryType(type.getValue())
                .partyId(SUPPLIER_ID)
                .partyName("供应商甲")
                .amount(amount == null ? null : new BigDecimal(amount))
                .bizDate(BIZ_DATE)
                .orderId(ORDER_ID)
                .orderItemId(9001L)
                .sourceType(LedgerSupport.SRC_PURCHASE_ORDER_ITEM)
                .sourceId(9001L)
                .sourceNo("PO2026120001")
                .operatorId(7L)
                .build();
    }

    private LedgerMoveDTO receiving(String amount, LocalDate dueDate) {
        LedgerMoveDTO cmd = cmd(StatusEnum.LedgerEntryType.PURCHASE_RECEIVING, amount);
        cmd.setSourceType(LedgerSupport.SRC_RECEIVING_ITEM);
        cmd.setSourceId(9101L);
        cmd.setDueDate(dueDate);
        return cmd;
    }

    private LedgerEntry row(Long id, StatusEnum.LedgerEntryType type, String amount) {
        LedgerEntry entry = new LedgerEntry();
        entry.setId(id);
        entry.setPartyType(LedgerSupport.PARTY_SUPPLIER);
        entry.setPartyId(SUPPLIER_ID);
        entry.setPartyName("供应商甲");
        entry.setEntryType(type.getValue());
        entry.setAmount(new BigDecimal(amount));
        entry.setBizDate(BIZ_DATE);
        entry.setOrderId(ORDER_ID);
        entry.setSourceType(LedgerSupport.SRC_PURCHASE_ORDER_ITEM);
        entry.setSourceId(9001L);
        entry.setSourceNo("PO2026120001");
        return entry;
    }

    private List<LedgerEntry> inserted(int times) {
        ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerEntryMapper, times(times)).insert(captor.capture());
        return captor.getAllValues();
    }
}
