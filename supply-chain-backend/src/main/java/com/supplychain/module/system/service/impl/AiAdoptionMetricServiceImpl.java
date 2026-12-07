package com.supplychain.module.system.service.impl;

import com.supplychain.common.ai.AdoptionEvidence;
import com.supplychain.common.ai.AdoptionEvidenceProbe;
import com.supplychain.common.ai.AdoptionExemptions;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiTaskLedger;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.config.AiProperties;
import com.supplychain.module.system.dto.AiAdoptionMetricDTO;
import com.supplychain.module.system.entity.AiTaskLog;
import com.supplychain.module.system.mapper.AiTaskLogMapper;
import com.supplychain.module.system.service.AiAdoptionMetricService;
import com.supplychain.module.system.vo.AiAdoptionMetricQueryVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 采纳效果与安全审计统计。分母一律按 plan §7：未处置的行不进分母，没有既成事实可比的环节报「不适用」
 * 而不是 0%——把「还没人看」和「看了但没用」混成一个数字，指标就只剩安慰作用了。
 * <p>
 * 本类不认识任何业务表：各环节「人最终填的数落在哪」由 {@link AdoptionEvidenceProbe} 自己回答。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiAdoptionMetricServiceImpl implements AiAdoptionMetricService {

    /** 一个环节最多回查这么多条已采纳记录：这是给人看的视图，不是离线数仓 */
    private static final int SAMPLE_LIMIT = 200;

    /** 原因分布最多列几行：环节 × 原因的笛卡尔积在长区间里能铺开上百行，页面读不完 */
    private static final int REASON_ROWS = 20;

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final AiTaskLogMapper aiTaskLogMapper;
    private final List<AdoptionEvidenceProbe> probes;
    private final AiProperties aiProperties;

    @Override
    public AiAdoptionMetricDTO metrics(AiAdoptionMetricQueryVO query) {
        AiAuditWindow.Resolved window = AiAuditWindow.resolve(query.getStartTime(), query.getEndTime());
        Map<String, Counts> byTask = statusByTask(window);
        Map<AiTaskType, AdoptionEvidenceProbe> probeByTask = probeByTask();

        List<AiAdoptionMetricDTO.TaskEffect> tasks = new ArrayList<>(AiTaskType.values().length + 1);
        long total = 0L;
        for (AiTaskType type : AiTaskType.values()) {
            Counts counts = byTask.getOrDefault(type.getCode(), Counts.EMPTY);
            total += counts.sum();
            tasks.add(effectOf(type, counts, probeByTask.get(type), window));
        }
        Counts retired = retiredTaskCounts(byTask);
        if (retired != null) {
            total += retired.sum();
            tasks.add(retiredEffect(retired));
        }

        List<Reason> reasons = reasonRows(window);
        // 安全合计按全部原因算，再截断列出最占条数的几项
        AiAdoptionMetricDTO.Security security = security(reasons);
        // 「没跑成的原因」只列真正没交付出去的行：状态 1 的两类都交付过结果——依据未过复核的已在下方
        // 数据安全里单列，采纳后退回是撤销不是失败，混进来会让同一批记录在两块各数一次
        List<AiAdoptionMetricDTO.ReasonCount> reasonCounts = reasons.stream()
                .filter(reason -> reason.status() == AiTaskLedger.STATUS_FAILED)
                .map(this::reasonCount)
                .toList();
        String reasonNote = null;
        if (reasonCounts.size() > REASON_ROWS) {
            reasonNote = "原因组合多于 " + REASON_ROWS + " 项，只列出条数最多的 " + REASON_ROWS
                    + " 项；上方的拦截合计按全部统计";
            reasonCounts = new ArrayList<>(reasonCounts.subList(0, REASON_ROWS));
        }

        return AiAdoptionMetricDTO.builder()
                .startTime(window.start())
                .endTime(window.end())
                .windowNote(window.note())
                .totalRows(total)
                .tasks(tasks)
                .reasons(reasonCounts)
                .reasonNote(reasonNote)
                .security(security)
                .chained(chainedStat(window))
                .retentionDays(aiProperties.getLogRetentionDays())
                .retentionNote(retentionNote())
                .build();
    }

    private AiAdoptionMetricDTO.TaskEffect effectOf(AiTaskType type, Counts counts,
                                                    AdoptionEvidenceProbe probe,
                                                    AiAuditWindow.Resolved window) {
        long generated = counts.generated();
        long adopted = counts.adopted();
        long ignored = counts.ignored();
        long pending = counts.untouched();
        Long failed = counts.failed();
        Long insufficient = null;
        String countNote = null;
        Raw evidence;

        if (probe == null) {
            return AiAdoptionMetricDTO.TaskEffect.builder()
                    .taskType(type.getCode())
                    .taskLabel(type.getLabel())
                    .generated(generated)
                    .adopted(adopted)
                    .ignored(ignored)
                    .pending(pending)
                    .failed(failed)
                    .comparable(false)
                    .notApplicableReason(AdoptionExemptions.reasonOf(type))
                    .build();
        }

        evidence = evidence(probe, adopted, window);
        AdoptionEvidenceProbe.Volume volume = probe.windowVolume(window.start(), window.end());
        if (volume != null) {
            // 批量草稿的一行日志代表一批建议，整行的列要一起换成建议条数，
            // 混一列日志行数进去，这一行就没有一个数字能对着另一个读
            generated = volume.generated();
            adopted = volume.adopted();
            ignored = volume.ignored();
            pending = volume.pending();
            insufficient = volume.insufficient();
            failed = null;
            countNote = "本行条数按建议条数计，一次生成会产出多条；未完成的批次只出现在下方的原因分布里";
        }

        return AiAdoptionMetricDTO.TaskEffect.builder()
                .taskType(type.getCode())
                .taskLabel(type.getLabel())
                .generated(generated)
                .adopted(adopted)
                .ignored(ignored)
                .pending(pending)
                .failed(failed)
                .insufficient(insufficient)
                .countNote(countNote)
                .comparable(true)
                .asAdvised(evidence.matched())
                .differed(evidence.differed())
                .noActualRecord(evidence.noFact())
                .adoptionRate(adoptionRate(evidence, adopted, ignored))
                .modifyRate(rate(evidence.differed(), evidence.matched() + evidence.differed()))
                .diffNote(evidence.detail())
                .sampleNote(evidence.sampleNote())
                .build();
    }

    /**
     * 已采纳行交给探针逐条回查。取数失败按「无可比对」计而不是抛：
     * 单据被删、明细读不回都是日常状态，一个环节坏了不能让整页指标消失。
     */
    private Raw evidence(AdoptionEvidenceProbe probe, long adoptedRows, AiAuditWindow.Resolved window) {
        List<AiTaskLog> sample = aiTaskLogMapper.selectAdoptedSample(
                probe.task().getCode(), window.start(), window.end(), SAMPLE_LIMIT);
        int matched = 0;
        int differed = 0;
        int noFact = 0;
        int batches = 0;
        String widest = null;
        int widestCount = 0;
        for (AiTaskLog row : sample) {
            AdoptionEvidence one;
            try {
                one = probe.loadDraftVsActual(row);
            } catch (RuntimeException e) {
                log.warn("[AI采纳效果] {} 回查既成事实失败: {}", probe.task().getCode(), e.getMessage());
                noFact++;
                continue;
            }
            matched += one.matched();
            differed += one.differed();
            noFact += one.noFact();
            if (one.differed() > 0) {
                batches++;
                if (one.differed() > widestCount) {
                    widestCount = one.differed();
                    widest = one.detail();
                }
            }
        }
        // 一次生成时直接用探针那句「其中几条改了什么」，字段名只有领域模块知道；
        // 分散在几次生成时那句已经对不上总数，换成不带字段的说法
        String detail = differed == 0 ? null
                : batches == 1 && widest != null ? widest
                : "共 " + differed + " 条与建议不同" + (batches > 1 ? "，分布在 " + batches + " 次生成里" : "");
        String sampleNote = adoptedRows > sample.size()
                ? "已采纳记录多于 " + SAMPLE_LIMIT + " 条，只回查了最近 " + SAMPLE_LIMIT + " 条" : null;
        return new Raw(matched, differed, noFact, detail, sampleNote);
    }

    /**
     * 采纳率的分母只算「处置过且回查得到既成事实」的草稿：无可比对那一档既不进分子也不进分母，
     * 否则单据被删、明细读不回这些日常状态会把采纳率压成「建议没人用」。
     * 已采纳多于回查样本时不给百分比——分子只覆盖样本、分母是整个区间，报出来就是一个被系统性低估的数。
     */
    private BigDecimal adoptionRate(Raw evidence, long adopted, long ignored) {
        if (evidence.sampleNote() != null) {
            return null;
        }
        return rate(evidence.matched(), adopted + ignored - evidence.noFact());
    }

    /** 已处置 = 已采纳 + 已忽略；待处置与被拦下的行都不在分母里 */
    private BigDecimal rate(int part, long whole) {
        if (whole <= 0) {
            return null;
        }
        return BigDecimal.valueOf(part).multiply(HUNDRED)
                .divide(BigDecimal.valueOf(whole), 1, RoundingMode.HALF_UP);
    }

    private Map<String, Counts> statusByTask(AiAuditWindow.Resolved window) {
        Map<String, Counts> byTask = new LinkedHashMap<>();
        for (Map<String, Object> row : aiTaskLogMapper.countTaskStatus(window.start(), window.end())) {
            String taskType = (String) row.get("taskType");
            if (taskType == null) {
                continue;
            }
            byTask.computeIfAbsent(taskType, key -> new Counts())
                    .add(intOf(row.get("status"), -1), longOf(row.get("total")));
        }
        return byTask;
    }

    /** 环节下线后账本里仍留着它的历史行，不并成一行的话表格合计就会小于区间总数 */
    private Counts retiredTaskCounts(Map<String, Counts> byTask) {
        Counts retired = null;
        for (Map.Entry<String, Counts> entry : byTask.entrySet()) {
            if (AiTaskType.of(entry.getKey()) != null) {
                continue;
            }
            if (retired == null) {
                retired = new Counts();
            }
            retired.addAll(entry.getValue());
        }
        return retired;
    }

    private AiAdoptionMetricDTO.TaskEffect retiredEffect(Counts counts) {
        return AiAdoptionMetricDTO.TaskEffect.builder()
                .taskLabel("已下线环节")
                .generated(counts.generated())
                .adopted(counts.adopted())
                .ignored(counts.ignored())
                .pending(counts.untouched())
                .failed(counts.failed())
                .comparable(false)
                .notApplicableReason("这一环节已不在当前版本里，只留了历史条数")
                .build();
    }

    private List<Reason> reasonRows(AiAuditWindow.Resolved window) {
        List<Reason> rows = new ArrayList<>();
        for (Map<String, Object> row : aiTaskLogMapper.countReasonByTask(window.start(), window.end())) {
            rows.add(new Reason((String) row.get("taskType"), (String) row.get("errorCode"),
                    intOf(row.get("status"), -1), longOf(row.get("total"))));
        }
        return rows;
    }

    private AiAdoptionMetricDTO.ReasonCount reasonCount(Reason reason) {
        AiTaskType type = AiTaskType.of(reason.taskType());
        return AiAdoptionMetricDTO.ReasonCount.builder()
                .taskType(reason.taskType())
                .taskLabel(type == null ? "已下线环节" : type.getLabel())
                .errorCode(reason.errorCode())
                .reasonLabel(reasonLabel(reason.errorCode()))
                .count(reason.count())
                .build();
    }

    private AiAdoptionMetricDTO.Security security(List<Reason> rows) {
        return AiAdoptionMetricDTO.Security.builder()
                .outboundBlocked(sumByCode(rows, AiErrorCode.SENSITIVE_BLOCKED))
                .inboundBlocked(sumByCode(rows, AiErrorCode.INBOUND_BLOCKED))
                .rationaleUnverified(sumByCode(rows, AiErrorCode.TEXT_UNVERIFIED))
                .build();
    }

    private long sumByCode(List<Reason> rows, AiErrorCode code) {
        return rows.stream().filter(row -> code.name().equals(row.errorCode()))
                .mapToLong(Reason::count).sum();
    }

    private String reasonLabel(String code) {
        if (code == null || code.isBlank()) {
            return "未记录原因";
        }
        for (AiErrorCode value : AiErrorCode.values()) {
            if (value.name().equals(code)) {
                return value.getMessage();
            }
        }
        // 码改过名之后的历史行：这一列是读给管理员的，原码在调用记录列表里能看到，不摆在这里
        return "早于当前版本的原因";
    }

    private AiAdoptionMetricDTO.Chained chainedStat(AiAuditWindow.Resolved window) {
        Counts counts = new Counts();
        LocalDateTime oldestUnrun = null;
        for (Map<String, Object> row : aiTaskLogMapper.countChainedStatus(window.start(), window.end())) {
            int status = intOf(row.get("status"), -1);
            counts.add(status, longOf(row.get("total")));
            if (status == AiTaskLedger.STATUS_PENDING) {
                LocalDateTime time = timeOf(row.get("earliest"));
                if (time != null && (oldestUnrun == null || time.isBefore(oldestUnrun))) {
                    oldestUnrun = time;
                }
            }
        }
        long sum = counts.sum();
        String note;
        if (counts.unrun() > 0) {
            note = "还有 " + counts.unrun() + " 条串联任务没跑完，最早的一条产生于 "
                    + (oldestUnrun == null ? "更早" : oldestUnrun.format(TIME_FORMAT))
                    + "。调度只负责投递，模型慢或队列满时这一条会留到下一轮";
        } else if (sum == 0) {
            note = "所选区间内没有上游串联产生的记录";
        } else {
            note = "串联产生的 " + sum + " 条都已跑完";
        }
        return AiAdoptionMetricDTO.Chained.builder()
                .pending(counts.unrun())
                .generated(counts.untouched())
                .adopted(counts.adopted())
                .ignored(counts.ignored())
                .failed(counts.failed())
                .oldestPendingTime(oldestUnrun)
                .note(note)
                .build();
    }

    private String retentionNote() {
        return "调用记录按 " + aiProperties.getLogRetentionDays()
                + " 天保留，已采纳的记录同样到期清理；清理只删调用记录，不动业务单据，也不动补货建议本身";
    }

    private Map<AiTaskType, AdoptionEvidenceProbe> probeByTask() {
        Map<AiTaskType, AdoptionEvidenceProbe> map = new EnumMap<>(AiTaskType.class);
        for (AdoptionEvidenceProbe probe : probes) {
            map.putIfAbsent(probe.task(), probe);
        }
        return map;
    }

    private static int intOf(Object value, int fallback) {
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private static long longOf(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    /** 聚合列的时间类型随驱动与版本而变，读不出就当没有，不能让一句说明毁掉整页 */
    private static LocalDateTime timeOf(Object value) {
        if (value instanceof LocalDateTime time) {
            return time;
        }
        return value instanceof Timestamp timestamp ? timestamp.toLocalDateTime() : null;
    }

    /** 原因分组的一行原始计数：带上状态是因为同一个原因码既出现在失败行，也出现在「已生成但依据被换掉」的行 */
    private record Reason(String taskType, String errorCode, int status, long count) {
    }

    /** 一个环节全部已采纳样本的三态汇总 */
    private record Raw(int matched, int differed, int noFact, String detail, String sampleNote) {
    }

    /** 一个环节按状态累加的计数桶，供环节行与串联行共用 */
    private static final class Counts {

        private static final Counts EMPTY = new Counts();

        private long unrun;
        private long untouched;
        private long adopted;
        private long ignored;
        private long failed;

        /** 认不出的状态并入「未成功」：页面只有这五档，另开一桶就等于让各列加起来对不上区间总数 */
        void add(int status, long total) {
            switch (status) {
                case AiTaskLedger.STATUS_PENDING -> unrun += total;
                case AiTaskLedger.STATUS_GENERATED -> untouched += total;
                case AiTaskLedger.STATUS_ADOPTED -> adopted += total;
                case AiTaskLedger.STATUS_IGNORED -> ignored += total;
                default -> failed += total;
            }
        }

        void addAll(Counts other) {
            unrun += other.unrun;
            untouched += other.untouched;
            adopted += other.adopted;
            ignored += other.ignored;
            failed += other.failed;
        }

        /** 出参的「生成」= 真的产出过草稿的行，含已采纳与已忽略，不含还没跑与失败跳过的 */
        long generated() {
            return untouched + adopted + ignored;
        }

        long unrun() {
            return unrun;
        }

        /** 已生成但还没被人处置 */
        long untouched() {
            return untouched;
        }

        long adopted() {
            return adopted;
        }

        long ignored() {
            return ignored;
        }

        long failed() {
            return failed;
        }

        long sum() {
            return unrun + untouched + adopted + ignored + failed;
        }
    }
}
