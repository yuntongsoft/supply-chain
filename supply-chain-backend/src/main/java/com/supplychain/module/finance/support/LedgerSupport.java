package com.supplychain.module.finance.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.module.finance.dto.LedgerMoveDTO;
import com.supplychain.module.finance.entity.LedgerEntry;
import com.supplychain.module.finance.mapper.LedgerEntryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 往来台账唯一写入口：定方向、归金额、拼幂等键、写行
 * 业务代码不得绕过本类直接写 ledger_entry，否则「分录类型 = 金额方向」「重跑不重复插」
 * 这两条会在对账时一起失效
 *
 * @author supply-chain
 * @since 2026-12-10
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LedgerSupport {

    /** 本期只有供应商方向；客户方向接入应收时再扩，不提前开第二张表 */
    public static final String PARTY_SUPPLIER = "supplier";

    /** 来源单据类型字面量，与迁移 2026-12-10 第 5 节回填的 source_type 逐字一致，改了这边等于改了幂等键 */
    public static final String SRC_PURCHASE_ORDER_ITEM = "purchase_order_item";
    public static final String SRC_RECEIVING_ITEM = "receiving_item";
    public static final String SRC_OUTBOUND_ITEM = "wms_outbound_item";
    public static final String SRC_ABNORMAL = "purchase_order_abnormal";
    public static final String SRC_BILL_ITEM = "finance_bill_item";

    /**
     * 「还有余额」的判定档：金额列只有 2 位，半分以下只能是舍入噪声，不能当成欠款。
     * 未付筛选、超付计数与 LedgerEntryMapper.xml 的 HAVING 阈值都取这一个值
     */
    public static final BigDecimal OPEN_UNIT = new BigDecimal("0.005");

    private final LedgerEntryMapper ledgerEntryMapper;

    /**
     * 写一条正向分录
     *
     * @param cmd 分录参数，amount 带符号
     * @return 台账行ID；金额为空或 0 时跳过并返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public Long record(LedgerMoveDTO cmd) {
        BigDecimal amount = DecimalScale.amount(cmd.getAmount());
        if (amount == null || amount.signum() == 0) {
            return null;
        }
        LedgerEntry entity = toEntity(cmd, amount);
        try {
            ledgerEntryMapper.insert(entity);
            return entity.getId();
        } catch (DuplicateKeyException e) {
            // 同一来源行重复写入（重跑回填或并发重试）：返回既有行，不产生第二笔
            LedgerEntry existing = findByKey(entity.getIdempotencyKey());
            log.info("往来台账幂等命中 {}, 复用行 {}", entity.getIdempotencyKey(),
                    existing == null ? "已消失" : existing.getId());
            return existing == null ? null : existing.getId();
        }
    }

    /**
     * 重述下单承诺金额：采购单预编辑改价后，承诺必须跟明细小计一致，否则台账页与采购单页会给出两个总额。
     * 只认承诺分录——收货、付款这类结算分录一旦入账就只能用反向行调整，
     * 原地改额会让「台账累计 = 实际应付」在对账时无法自证；承诺行不参与应付发生额，
     * 且幂等键不变，一单一行仍然成立。
     * 已存在的承诺行可以重述到 0（明细数量或单价被清零），此时该行留着旧金额就是凭空多出一笔承诺；
     * 补写路径仍然跳过 0 金额，与 record 一致，不在账上留一条空行
     *
     * @param cmd 分录参数，来源行定位既有承诺行，找不到时按新值补写
     */
    @Transactional(rollbackFor = Exception.class)
    public void restateCommitment(LedgerMoveDTO cmd) {
        if (!StatusEnum.LedgerEntryType.PURCHASE_ORDER.getValue().equals(cmd.getEntryType())) {
            throw new BusinessException("LEDGER_RESTATE_UNSUPPORTED", "只有下单承诺可以重述金额，结算分录请走作废");
        }
        BigDecimal amount = DecimalScale.amount(cmd.getAmount());
        if (amount == null) {
            return;
        }
        LedgerEntry existing = findByKey(idempotencyKey(cmd.getEntryType(), cmd.getSourceType(), cmd.getSourceId()));
        if (existing == null) {
            record(cmd);
            return;
        }
        if (existing.getAmount().compareTo(amount) == 0) {
            return;
        }
        LedgerEntry update = new LedgerEntry();
        update.setId(existing.getId());
        update.setAmount(amount);
        update.setRemark(nullToEmpty(cmd.getRemark()));
        ledgerEntryMapper.updateById(update);
    }

    /**
     * 作废回冲：按原行金额取反写一条反向行，反向行落在作废当天所属期间，
     * 不改写也不删除被冲销的原行，历史期间因此保持已交付的数字
     *
     * @param originId     被冲销的台账行ID
     * @param operatorId   作废操作人ID
     * @param operatorName 作废操作人名称
     * @param remark       冲销说明
     * @return 反向行ID；原行已冲销过时返回既有反向行ID
     */
    @Transactional(rollbackFor = Exception.class)
    public Long reverse(Long originId, Long operatorId, String operatorName, String remark) {
        LedgerEntry origin = ledgerEntryMapper.selectById(originId);
        if (origin == null) {
            throw new BusinessException("LEDGER_ENTRY_NOT_FOUND", "要冲销的台账行不存在，ID: " + originId);
        }
        if (origin.getReverseOf() != null) {
            throw new BusinessException("LEDGER_ALREADY_REVERSED", "反向行不能再次冲销，ID: " + originId);
        }
        String reverseType = StatusEnum.LedgerEntryType.reverseOf(origin.getEntryType());
        if (reverseType == null) {
            throw new BusinessException("LEDGER_REVERSE_UNSUPPORTED",
                    String.format("分录[%s]没有对应的作废类型", StatusEnum.LedgerEntryType.getLabel(origin.getEntryType())));
        }
        String key = idempotencyKey(reverseType, origin.getSourceType(), origin.getSourceId());
        LedgerEntry existing = findByKey(key);
        if (existing != null) {
            return existing.getId();
        }

        LedgerEntry entity = new LedgerEntry();
        entity.setPartyType(origin.getPartyType());
        entity.setPartyId(origin.getPartyId());
        entity.setPartyName(origin.getPartyName());
        entity.setEntryType(reverseType);
        entity.setAmount(DecimalScale.amount(origin.getAmount().negate()));
        entity.setBizDate(LocalDate.now());
        entity.setOrderId(origin.getOrderId());
        entity.setOrderItemId(origin.getOrderItemId());
        entity.setProductId(origin.getProductId());
        entity.setSourceType(origin.getSourceType());
        entity.setSourceId(origin.getSourceId());
        entity.setSourceNo(origin.getSourceNo());
        entity.setReverseOf(originId);
        entity.setEventTime(LocalDateTime.now());
        entity.setOperatorId(operatorId);
        entity.setOperatorName(nullToEmpty(operatorName));
        entity.setRemark(nullToEmpty(remark));
        entity.setIdempotencyKey(key);
        try {
            ledgerEntryMapper.insert(entity);
            return entity.getId();
        } catch (DuplicateKeyException e) {
            LedgerEntry raced = findByKey(key);
            return raced == null ? null : raced.getId();
        }
    }

    /**
     * 按来源行冲销：作废方只持有自己那张单据的行，不必先查台账再按ID冲
     *
     * @param entryType    被冲销的正向分录类型
     * @param sourceType   来源单据类型
     * @param sourceId     来源单据行ID
     * @param operatorId   作废操作人ID
     * @param operatorName 作废操作人名称
     * @param remark       冲销说明
     * @return 反向行ID；该来源行从未入账时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public Long reverseByKey(String entryType, String sourceType, Long sourceId,
                             Long operatorId, String operatorName, String remark) {
        LedgerEntry origin = findByKey(entryType, sourceType, sourceId);
        return origin == null ? null : reverse(origin.getId(), operatorId, operatorName, remark);
    }

    /**
     * 按幂等键取行，用于作废前判重与回填结果核对
     *
     * @param entryType  分录类型
     * @param sourceType 来源单据类型
     * @param sourceId   来源单据行ID
     * @return 台账行，不存在时返回 null
     */
    public LedgerEntry findByKey(String entryType, String sourceType, Long sourceId) {
        return findByKey(idempotencyKey(entryType, sourceType, sourceId));
    }

    /**
     * 取某张采购单某一类正向分录，作废整单时据此逐行回冲
     *
     * @param orderId   采购单ID
     * @param entryType 分录类型
     * @return 正向行列表，反向行不在其中
     */
    public List<LedgerEntry> listForwardByOrder(Long orderId, String entryType) {
        return ledgerEntryMapper.selectList(new LambdaQueryWrapper<LedgerEntry>()
                .eq(LedgerEntry::getOrderId, orderId)
                .eq(LedgerEntry::getEntryType, entryType)
                .isNull(LedgerEntry::getReverseOf)
                .orderByAsc(LedgerEntry::getId));
    }

    private LedgerEntry findByKey(String key) {
        return ledgerEntryMapper.selectOne(new LambdaQueryWrapper<LedgerEntry>()
                .eq(LedgerEntry::getIdempotencyKey, key)
                .last("LIMIT 1"));
    }

    /**
     * 分录方向由类型决定而不是由调用方决定：退供写成正数会让应付翻倍，
     * 这类错误在页面上看不出来，只在月底对账时表现为差额
     */
    private void checkSign(String entryType, BigDecimal amount) {
        boolean negative = StatusEnum.LedgerEntryType.NEGATIVE_VALUES.contains(entryType);
        if (negative == amount.signum() > 0) {
            throw new BusinessException("LEDGER_SIGN_MISMATCH",
                    String.format("分录[%s]的金额方向应为%s，实际传入 %s",
                            StatusEnum.LedgerEntryType.getLabel(entryType),
                            negative ? "负数" : "正数", amount.toPlainString()));
        }
    }

    private LedgerEntry toEntity(LedgerMoveDTO cmd, BigDecimal amount) {
        if (cmd.getPartyId() == null) {
            throw new BusinessException("LEDGER_PARTY_MISSING", "往来台账缺少供应商");
        }
        if (cmd.getSourceType() == null || cmd.getSourceId() == null) {
            throw new BusinessException("LEDGER_SOURCE_MISSING",
                    "往来台账缺少来源单据，无法保证同一来源只入账一次");
        }
        checkSign(cmd.getEntryType(), amount);
        LocalDateTime eventTime = cmd.getEventTime() != null ? cmd.getEventTime() : LocalDateTime.now();
        LocalDate bizDate = cmd.getBizDate() != null ? cmd.getBizDate() : eventTime.toLocalDate();

        LedgerEntry entity = new LedgerEntry();
        entity.setPartyType(PARTY_SUPPLIER);
        entity.setPartyId(cmd.getPartyId());
        entity.setPartyName(nullToEmpty(cmd.getPartyName()));
        entity.setEntryType(cmd.getEntryType());
        entity.setAmount(amount);
        entity.setBizDate(bizDate);
        // 到期日只属于收货分录：其他类型即使调用方传了也丢弃，避免账龄把发票日当成到期日
        entity.setDueDate(StatusEnum.LedgerEntryType.PURCHASE_RECEIVING.getValue().equals(cmd.getEntryType())
                ? cmd.getDueDate() : null);
        entity.setOrderId(cmd.getOrderId());
        entity.setOrderItemId(cmd.getOrderItemId());
        entity.setProductId(cmd.getProductId());
        entity.setSourceType(cmd.getSourceType());
        entity.setSourceId(cmd.getSourceId());
        entity.setSourceNo(nullToEmpty(cmd.getSourceNo()));
        entity.setEventTime(eventTime);
        entity.setOperatorId(cmd.getOperatorId());
        entity.setOperatorName(nullToEmpty(cmd.getOperatorName()));
        entity.setRemark(nullToEmpty(cmd.getRemark()));
        entity.setIdempotencyKey(idempotencyKey(cmd.getEntryType(), cmd.getSourceType(), cmd.getSourceId()));
        return entity;
    }

    /**
     * 幂等键与迁移脚本 2026-12-10 第 5 节的回填键同一套拼法，改了这里就必须重跑回填核对
     */
    private String idempotencyKey(String entryType, String sourceType, Long sourceId) {
        return entryType + ":" + sourceType + ":" + sourceId;
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
