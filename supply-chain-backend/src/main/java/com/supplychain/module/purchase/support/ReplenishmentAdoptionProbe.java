package com.supplychain.module.purchase.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.supplychain.common.ai.AdoptionEvidence;
import com.supplychain.common.ai.AdoptionEvidenceProbe;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.module.purchase.entity.PurchaseRequestItem;
import com.supplychain.module.purchase.entity.ReplenishmentSuggestion;
import com.supplychain.module.purchase.mapper.PurchaseRequestItemMapper;
import com.supplychain.module.purchase.mapper.ReplenishmentSuggestionMapper;
import com.supplychain.module.system.entity.AiTaskLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 补货建议的采纳效果探针：一行日志代表某门店当日整批建议，所以这里按建议行计数，
 * 「改没过建议」看的是门店最终提交的要货数量，而不是模型给的那段依据。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Component
@RequiredArgsConstructor
public class ReplenishmentAdoptionProbe implements AdoptionEvidenceProbe {

    private final ReplenishmentSuggestionMapper suggestionMapper;
    private final PurchaseRequestItemMapper requestItemMapper;

    @Override
    public AiTaskType task() {
        return AiTaskType.REPLENISHMENT;
    }

    @Override
    public AdoptionEvidence loadDraftVsActual(AiTaskLog row) {
        if (row == null || row.getId() == null) {
            return AdoptionEvidence.withoutFact();
        }
        List<ReplenishmentSuggestion> adopted = suggestionMapper.selectList(
                new LambdaQueryWrapper<ReplenishmentSuggestion>()
                        .eq(ReplenishmentSuggestion::getAiTaskId, row.getId())
                        .eq(ReplenishmentSuggestion::getStatus, ReplenishmentSuggestion.STATUS_ADOPTED));
        if (adopted.isEmpty()) {
            // 整批没有一行被采纳，说明采纳回写来自别的批次或建议行已被重算覆盖
            return AdoptionEvidence.withoutFact();
        }
        Map<String, BigDecimal> filled = filledQuantity(adopted);
        int matched = 0;
        int differed = 0;
        int missing = 0;
        for (ReplenishmentSuggestion suggestion : adopted) {
            BigDecimal actual = suggestion.getRequestId() == null ? null
                    : filled.get(suggestion.getRequestId() + ":" + suggestion.getProductId());
            if (actual == null || suggestion.getSuggestedQty() == null) {
                // 要货明细里找不到对应商品，或该行本来就没给出建议量，都不能算「改过」
                missing++;
                continue;
            }
            if (actual.compareTo(suggestion.getSuggestedQty()) == 0) {
                matched++;
            } else {
                differed++;
            }
        }
        String detail = differed == 0 ? null : "其中 " + differed + " 条改过要货数量";
        return AdoptionEvidence.ofLines(matched, differed, missing, detail);
    }

    /**
     * 一次取回本批涉及要货单的明细数量：按「哪张单的哪个商品」归并，
     * 同商品被拆成多行时合计才是门店真正要的量。
     */
    private Map<String, BigDecimal> filledQuantity(List<ReplenishmentSuggestion> rows) {
        List<Long> requestIds = rows.stream().map(ReplenishmentSuggestion::getRequestId)
                .filter(Objects::nonNull).distinct().toList();
        if (requestIds.isEmpty()) {
            return Map.of();
        }
        Map<String, BigDecimal> quantity = new LinkedHashMap<>();
        for (PurchaseRequestItem item : requestItemMapper.selectList(new LambdaQueryWrapper<PurchaseRequestItem>()
                .in(PurchaseRequestItem::getRequestId, requestIds))) {
            BigDecimal value = item.getQuantity() == null ? BigDecimal.ZERO : item.getQuantity();
            quantity.merge(item.getRequestId() + ":" + item.getProductId(), value, BigDecimal::add);
        }
        return quantity;
    }

    @Override
    public Volume windowVolume(LocalDateTime start, LocalDateTime end) {
        // 分桶计数下推到 SQL：区间最长 90 天，建议表按天逐店逐商品落行，
        // 把整段行的 status 捞进 Java 再数，打开一次指标页就要搬几十万次行
        List<Map<String, Object>> buckets = suggestionMapper.selectMaps(
                new QueryWrapper<ReplenishmentSuggestion>()
                        .select("status", "COUNT(*) AS total")
                        .between("create_time", start, end)
                        .groupBy("status"));
        long pending = 0;
        long adopted = 0;
        long ignored = 0;
        long insufficient = 0;
        for (Map<String, Object> bucket : buckets) {
            // 状态列读不出就并进「数据不足」：这一档本来就不算生成，宁可少报也不能让整页指标抛错
            int status = bucket.get("status") instanceof Number number ? number.intValue()
                    : ReplenishmentSuggestion.STATUS_INSUFFICIENT;
            long total = bucket.get("total") instanceof Number number ? number.longValue() : 0L;
            switch (status) {
                case ReplenishmentSuggestion.STATUS_PENDING -> pending += total;
                case ReplenishmentSuggestion.STATUS_ADOPTED -> adopted += total;
                case ReplenishmentSuggestion.STATUS_IGNORED -> ignored += total;
                default -> insufficient += total;
            }
        }
        return new Volume(pending + adopted + ignored, adopted, ignored, pending, insufficient);
    }
}
