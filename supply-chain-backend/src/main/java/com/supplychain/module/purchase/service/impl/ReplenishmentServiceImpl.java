package com.supplychain.module.purchase.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiCallResult;
import com.supplychain.common.ai.AiDraftPipeline;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiTaskDispatcher;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.ai.AiTrigger;
import com.supplychain.common.util.DistributedLock;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.purchase.dto.ReplenishmentGenerateResultDTO;
import com.supplychain.module.purchase.entity.ReplenishmentPolicy;
import com.supplychain.module.purchase.entity.ReplenishmentSuggestion;
import com.supplychain.module.purchase.mapper.ReplenishmentDataMapper;
import com.supplychain.module.purchase.mapper.ReplenishmentPolicyMapper;
import com.supplychain.module.purchase.mapper.ReplenishmentSuggestionMapper;
import com.supplychain.module.purchase.service.ReplenishmentService;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport.Input;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport.Received;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport.Result;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport.StoreProductKey;
import com.supplychain.module.purchase.support.ReplenishmentPolicySupport;
import com.supplychain.module.purchase.support.ReplenishmentPolicySupport.EffectivePolicy;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 补货建议生成：规则行在锁内一次算完并落库，模型依据按门店异步补写。
 * <p>
 * 锁只护住「算与落库」，模型调用在事务提交后投进 aiTaskExecutor——一次生成覆盖全部门店，
 * 每家 5~30 秒，同步等结果会让「生成建议」按钮挂上几分钟；定时任务更不能在调度线程内直接调用模型，
 * 否则过期询价与逾期检查会被一起拖住。
 * <p>
 * 关闸只停模型依据，不停规则行（§6.9）；冷却期内的门店商品直接跳过，且不动同日已采纳/已忽略的行。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReplenishmentServiceImpl implements ReplenishmentService {

    private static final String LOCK_KEY = "generateReplenishment";

    /** 与 replenishment_suggestion.reason 列宽一致，超长在入参侧截断，不让 STRICT_TRANS_TABLES 把整行拦掉 */
    private static final int REASON_MAX = 500;

    private static final String ITEMS = "items";

    /** 提示词禁止出现金额与成本口径；模型仍写出来时丢掉这一行依据，规则量照常交付 */
    private static final String[] SENSITIVE_REASON_WORDS = {"金额", "进价", "成本", "毛利"};

    private final ReplenishmentDataMapper dataMapper;
    private final ReplenishmentPolicyMapper policyMapper;
    private final ReplenishmentSuggestionMapper suggestionMapper;
    private final StoreMapper storeMapper;
    private final ProductMapper productMapper;
    private final ProductSupplierBindingMapper bindingMapper;
    private final ReplenishmentDemandSupport demandSupport;
    private final ReplenishmentPolicySupport policySupport;
    private final AiDraftPipeline draftPipeline;
    private final AiTaskDispatcher dispatcher;
    private final AiGateway gateway;
    private final DistributedLock distributedLock;
    private final TransactionTemplate transactionTemplate;

    @Override
    public ReplenishmentGenerateResultDTO generate() {
        return distributedLock.executeWithLock(LOCK_KEY, "补货建议正在生成，请稍后再试",
                () -> run(AiTrigger.CLICK));
    }

    /**
     * 每日 02:20 生成，避开 02:00 的逾期订单检查；多实例只有一个能拿到锁。
     */
    @Scheduled(cron = "0 20 2 * * ?")
    public void generateDaily() {
        boolean executed = distributedLock.tryExecuteWithLock(LOCK_KEY, () -> run(AiTrigger.SCHEDULED));
        if (!executed) {
            log.warn("[补货建议] 其他实例正在生成，跳过本次调度");
        }
    }

    private ReplenishmentGenerateResultDTO run(AiTrigger trigger) {
        LocalDate asOf = LocalDate.now();
        boolean gateOpen = draftPipeline.enabled(AiTaskType.REPLENISHMENT);
        List<ReplenishmentPolicy> policies = enabledPolicies();
        int maxLookback = maxLookback(policies);

        List<Store> stores = storeMapper.selectList(new LambdaQueryWrapper<Store>()
                .eq(Store::getStatus, "0"));
        Map<Long, Store> storeById = stores.stream()
                .collect(Collectors.toMap(Store::getId, store -> store, (left, right) -> left));
        if (storeById.isEmpty()) {
            return summary(asOf, 0, 0, 0, 0, 0, !gateOpen);
        }

        LocalDate windowStart = asOf.minusDays(maxLookback - 1L);
        Map<StoreProductKey, Map<LocalDate, BigDecimal>> dailyNet =
                demandSupport.dailyNet(dataMapper.selectDailyNetQty(windowStart.atStartOfDay(),
                        asOf.plusDays(1).atStartOfDay()));
        if (dailyNet.isEmpty()) {
            return summary(asOf, 0, 0, 0, 0, 0, !gateOpen);
        }

        Map<StoreProductKey, BigDecimal> available = demandSupport.availableQty(dataMapper.selectAvailableQty());
        Map<StoreProductKey, BigDecimal> pending = demandSupport.pendingReceipts(dataMapper.selectOpenOrderReceipts());
        Map<StoreProductKey, Received> received = demandSupport.received(dataMapper.selectReceivedRows(windowStart.atStartOfDay()));
        Map<StoreProductKey, LocalDate> firstSale = demandSupport.firstSaleDates(dataMapper.selectFirstSaleDates());
        Map<StoreProductKey, List<Long>> leadSamples = demandSupport.leadSamples(dataMapper.selectLeadTimeSamples());

        Set<StoreProductKey> cooling = policySupport.coolingDown(suggestionMapper.selectList(
                new LambdaQueryWrapper<ReplenishmentSuggestion>()
                        .select(ReplenishmentSuggestion::getStoreId, ReplenishmentSuggestion::getProductId,
                                ReplenishmentSuggestion::getIgnoredUntil)
                        .eq(ReplenishmentSuggestion::getStatus, ReplenishmentSuggestion.STATUS_IGNORED)
                        .gt(ReplenishmentSuggestion::getIgnoredUntil, asOf)), asOf);
        Map<StoreProductKey, ReplenishmentSuggestion> existing = suggestionMapper.selectList(
                        new LambdaQueryWrapper<ReplenishmentSuggestion>()
                                .eq(ReplenishmentSuggestion::getAsOfDate, asOf))
                .stream()
                .collect(Collectors.toMap(key -> new StoreProductKey(key.getStoreId(), key.getProductId()),
                        row -> row, (left, right) -> left));

        Map<Long, Product> products = products(dailyNet.keySet().stream().map(StoreProductKey::productId)
                .distinct().toList());
        Map<Long, List<ProductSupplierBinding>> bindings = bindings(products.keySet());

        List<PlannedRow> plans = new ArrayList<>();
        int coolingSkipped = 0;
        int settledRows = 0;
        List<StoreProductKey> keys = dailyNet.keySet().stream()
                .sorted(Comparator.comparing(StoreProductKey::storeId).thenComparing(StoreProductKey::productId))
                .toList();
        for (StoreProductKey key : keys) {
            Store store = storeById.get(key.storeId());
            Product product = products.get(key.productId());
            if (store == null || product == null || "1".equals(product.getStatus())) {
                continue;
            }
            if (cooling.contains(key)) {
                coolingSkipped++;
                continue;
            }
            ReplenishmentSuggestion today = existing.get(key);
            // 同日已采纳/已忽略的行不被重新生成覆盖：采纳挂在真实要货单上，改回待处理会让门店重复建单
            if (today != null && today.getStatus() != null
                    && today.getStatus() != ReplenishmentSuggestion.STATUS_INSUFFICIENT
                    && today.getStatus() != ReplenishmentSuggestion.STATUS_PENDING) {
                settledRows++;
                continue;
            }
            EffectivePolicy policy = policySupport.resolve(policies, key.storeId(), key.productId(),
                    product.getCategoryId());
            Received period = received.getOrDefault(key, new Received(BigDecimal.ZERO, BigDecimal.ZERO));
            Result result = demandSupport.calculate(Input.builder()
                    .asOfDate(asOf)
                    .lookbackDays(policy.lookbackDays())
                    .reviewDays(policy.reviewDays())
                    .serviceLevel(policy.serviceLevel())
                    .minOrderQty(policy.minOrderQty())
                    .dailyNetQty(dailyNet.get(key))
                    .firstSaleDate(firstSale.get(key))
                    .availableQty(available.getOrDefault(key, BigDecimal.ZERO))
                    .pendingRecvQty(pending.getOrDefault(key, BigDecimal.ZERO))
                    .receivedQty(period.qualified())
                    .damagedQty(period.damaged())
                    .leadDays(demandSupport.resolveLeadDays(bindings.get(key.productId()), leadSamples.get(key)))
                    .build());
            plans.add(new PlannedRow(key, product, result, today, policy.lookbackDays()));
        }

        List<Enrichable> enrichable = new ArrayList<>();
        List<AiBatch> batches = new ArrayList<>();
        int[] saved = {0};
        transactionTemplate.executeWithoutResult(status -> {
            for (PlannedRow plan : plans) {
                Long rowId = save(plan, asOf);
                if (rowId == null) {
                    continue;
                }
                saved[0]++;
                if (plan.result().getStatus() == ReplenishmentSuggestion.STATUS_PENDING
                        && plan.result().getSuggestedQty() != null
                        && plan.result().getSuggestedQty().signum() > 0) {
                    enrichable.add(Enrichable.of(rowId, plan));
                }
            }
            if (gateOpen) {
                createBatchLogs(enrichable, storeById, trigger, batches);
            }
        });

        for (AiBatch batch : batches) {
            if (!dispatcher.submit(() -> enrich(batch, trigger))) {
                draftPipeline.skipOutbox(batch.logId(), AiErrorCode.QUEUE_BUSY, "AI 队列已满，本次未生成依据，可稍后重新生成");
            }
        }
        log.info("[补货建议] 生成完成: asOf={}, trigger={}, saved={}, enrichable={}, batches={}, coolingSkipped={}, settled={}",
                asOf, trigger, saved[0], enrichable.size(), batches.size(), coolingSkipped, settledRows);
        return summary(asOf, saved[0], enrichable.size(), coolingSkipped, settledRows,
                batches.size(), !gateOpen);
    }

    /**
     * 同日覆盖只更新计算列并清掉上一轮依据；已采纳/已忽略的行在上游已被排除，这里再按状态条件更新兜一次。
     *
     * @return 行 ID，条件更新未命中（状态被并发改走）时为 null
     */
    private Long save(PlannedRow plan, LocalDate asOf) {
        Result result = plan.result();
        if (plan.existing() == null) {
            ReplenishmentSuggestion row = new ReplenishmentSuggestion();
            row.setAsOfDate(asOf);
            row.setStoreId(plan.key().storeId());
            row.setProductId(plan.key().productId());
            row.setAvgDailyQty(result.getAvgDailyQty());
            row.setDailyStddev(result.getDailyStddev());
            row.setLeadDays(result.getLeadDays());
            row.setAvailableQty(result.getAvailableQty());
            row.setPendingRecvQty(result.getPendingRecvQty());
            row.setReceivedQty(result.getReceivedQty());
            row.setDamagedQty(result.getDamagedQty());
            row.setSafetyQty(result.getSafetyQty());
            row.setSuggestedQty(result.getSuggestedQty());
            row.setStatus(result.getStatus());
            suggestionMapper.insert(row);
            return row.getId();
        }
        LambdaUpdateWrapper<ReplenishmentSuggestion> update = new LambdaUpdateWrapper<ReplenishmentSuggestion>()
                .eq(ReplenishmentSuggestion::getId, plan.existing().getId())
                .in(ReplenishmentSuggestion::getStatus, ReplenishmentSuggestion.STATUS_INSUFFICIENT,
                        ReplenishmentSuggestion.STATUS_PENDING)
                .set(ReplenishmentSuggestion::getAvgDailyQty, result.getAvgDailyQty())
                .set(ReplenishmentSuggestion::getDailyStddev, result.getDailyStddev())
                .set(ReplenishmentSuggestion::getLeadDays, result.getLeadDays())
                .set(ReplenishmentSuggestion::getAvailableQty, result.getAvailableQty())
                .set(ReplenishmentSuggestion::getPendingRecvQty, result.getPendingRecvQty())
                .set(ReplenishmentSuggestion::getReceivedQty, result.getReceivedQty())
                .set(ReplenishmentSuggestion::getDamagedQty, result.getDamagedQty())
                .set(ReplenishmentSuggestion::getSafetyQty, result.getSafetyQty())
                .set(ReplenishmentSuggestion::getSuggestedQty, result.getSuggestedQty())
                .set(ReplenishmentSuggestion::getStatus, result.getStatus())
                // 上一轮依据属于上一批日志，不先清掉就会在关闸或本轮失败时继续显示旧结论
                .set(ReplenishmentSuggestion::getReason, null)
                .set(ReplenishmentSuggestion::getAiTaskId, null);
        return suggestionMapper.update(null, update) > 0 ? plan.existing().getId() : null;
    }

    /**
     * 一家门店一行任务日志，同一批建议共用它的 ID；模型按 storeCode + productCode 回填每一行的依据。
     */
    private void createBatchLogs(List<Enrichable> enrichable, Map<Long, Store> storeById,
                                 AiTrigger trigger, List<AiBatch> batches) {
        Map<Long, List<Enrichable>> byStore = enrichable.stream()
                .collect(Collectors.groupingBy(Enrichable::storeId, LinkedHashMap::new, Collectors.toList()));
        for (Map.Entry<Long, List<Enrichable>> entry : byStore.entrySet()) {
            Store store = storeById.get(entry.getKey());
            String storeCode = store == null ? null : text(store.getStoreCode());
            if (storeCode == null) {
                log.warn("[补货建议] 门店 {} 缺少门店代号，跳过 AI 依据生成", entry.getKey());
                continue;
            }
            Long logId = draftPipeline.createOutbox(AiTaskType.REPLENISHMENT, AiEnd.ADMIN,
                    AiBizType.STORE_REPLENISHMENT, entry.getKey(), entry.getKey(), trigger.code());
            if (logId == null) {
                continue;
            }
            for (Enrichable row : entry.getValue()) {
                suggestionMapper.update(null, new LambdaUpdateWrapper<ReplenishmentSuggestion>()
                        .eq(ReplenishmentSuggestion::getId, row.id())
                        .eq(ReplenishmentSuggestion::getStatus, ReplenishmentSuggestion.STATUS_PENDING)
                        .set(ReplenishmentSuggestion::getAiTaskId, logId));
            }
            // 每行按各自生效策略的回溯天数算，整批只送一个数时取上限：按门店级策略读会把商品级策略的
            // 更长窗口报短，模型写出的「近 X 天」就对不上任何一行
            int lookback = entry.getValue().stream().mapToInt(Enrichable::lookbackDays)
                    .max().orElse(ReplenishmentPolicySupport.DEFAULT_LOOKBACK_DAYS);
            batches.add(new AiBatch(logId, entry.getKey(), storeCode, lookback, entry.getValue()));
        }
    }

    private void enrich(AiBatch batch, AiTrigger trigger) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("storeCode", batch.storeCode());
        payload.put("lookbackDays", batch.lookbackDays());
        List<Map<String, Object>> rows = new ArrayList<>(batch.rows().size());
        for (Enrichable row : batch.rows()) {
            Map<String, Object> item = new LinkedHashMap<>();
            put(item, "productCode", row.productCode());
            put(item, "productName", row.productName());
            put(item, "specification", row.specification());
            put(item, "unit", row.unit());
            put(item, "netDemandQty", row.netDemandQty());
            put(item, "avgDailyQty", row.avgDailyQty());
            put(item, "availableQty", row.availableQty());
            put(item, "pendingRecvQty", row.pendingRecvQty());
            put(item, "leadDays", row.leadDays());
            put(item, "safetyQty", row.safetyQty());
            put(item, "suggestedQty", row.suggestedQty());
            rows.add(item);
        }
        payload.put("rows", rows);

        AiCallResult result = gateway.call(AiCallRequest.builder()
                .task(AiTaskType.REPLENISHMENT)
                .end(AiEnd.ADMIN)
                .bizType(AiBizType.STORE_REPLENISHMENT)
                .bizId(batch.storeId())
                .storeId(batch.storeId())
                .triggerType(trigger.code())
                .payload(payload)
                .outputFields(Set.of(ITEMS))
                .pendingLogId(batch.logId())
                .build());
        if (!result.isSuccess()) {
            log.info("[补货建议] 门店 {} 的 AI 依据未生成: {}", batch.storeCode(), result.getErrorMessage());
            return;
        }
        applyReasons(batch, result);
    }

    private void applyReasons(AiBatch batch, AiCallResult result) {
        Object raw = result.getValues() == null ? null : result.getValues().get(ITEMS);
        if (!(raw instanceof Collection<?> items)) {
            log.warn("[补货建议] 门店 {} 的模型回复缺少 items，规则量照常使用", batch.storeCode());
            return;
        }
        Map<String, String> reasons = new LinkedHashMap<>();
        for (Object element : items) {
            if (!(element instanceof Map<?, ?> item)) {
                continue;
            }
            String storeCode = text(item.get("storeCode"));
            if (storeCode != null && !storeCode.equals(batch.storeCode())) {
                log.warn("[补货建议] 模型带回的门店代号 {} 不属于本批 {}", storeCode, batch.storeCode());
                continue;
            }
            String productCode = text(item.get("productCode"));
            String reason = text(item.get("reason"));
            if (productCode == null || reason == null || containsSensitive(reason)) {
                continue;
            }
            reasons.putIfAbsent(productCode, truncate(reason, REASON_MAX));
        }
        int updated = 0;
        for (Enrichable row : batch.rows()) {
            String reason = reasons.get(row.productCode());
            if (reason == null) {
                continue;
            }
            // 只写仍是本批待处理的行：期间被门店采纳/忽略或重新生成到新批次时，旧依据不得覆盖新状态
            updated += suggestionMapper.update(null, new LambdaUpdateWrapper<ReplenishmentSuggestion>()
                    .eq(ReplenishmentSuggestion::getId, row.id())
                    .eq(ReplenishmentSuggestion::getStatus, ReplenishmentSuggestion.STATUS_PENDING)
                    .eq(ReplenishmentSuggestion::getAiTaskId, batch.logId())
                    .set(ReplenishmentSuggestion::getReason, reason));
        }
        log.info("[补货建议] 门店 {} 的依据回填 {} 条", batch.storeCode(), updated);
    }

    private List<ReplenishmentPolicy> enabledPolicies() {
        try {
            return policyMapper.selectList(new LambdaQueryWrapper<ReplenishmentPolicy>()
                    .eq(ReplenishmentPolicy::getEnabled, 1));
        } catch (Exception e) {
            // 表未迁移时不阻断规则建议：全部按默认参数计算
            log.warn("[补货建议] 读取策略失败，按默认参数生成: {}", e.toString());
            return List.of();
        }
    }

    private int maxLookback(List<ReplenishmentPolicy> policies) {
        int max = ReplenishmentPolicySupport.DEFAULT_LOOKBACK_DAYS;
        for (ReplenishmentPolicy policy : policies) {
            Integer lookback = policy.getLookbackDays();
            if (lookback != null && lookback > max) {
                max = lookback;
            }
        }
        return max;
    }

    private Map<Long, Product> products(List<Long> productIds) {
        if (productIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return productMapper.selectBatchIds(productIds).stream()
                .collect(Collectors.toMap(Product::getId, product -> product, (left, right) -> left));
    }

    private Map<Long, List<ProductSupplierBinding>> bindings(Set<Long> productIds) {
        if (productIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, List<ProductSupplierBinding>> result = new LinkedHashMap<>();
        for (ProductSupplierBinding binding : bindingMapper.selectList(
                new LambdaQueryWrapper<ProductSupplierBinding>()
                        .in(ProductSupplierBinding::getProductId, productIds)
                        .eq(ProductSupplierBinding::getStatus, "0"))) {
            result.computeIfAbsent(binding.getProductId(), id -> new ArrayList<>()).add(binding);
        }
        return result;
    }

    private ReplenishmentGenerateResultDTO summary(LocalDate asOf, int suggestionCount, int pendingCount,
                                                   int coolingSkipped, int settledRows, int aiTaskCount,
                                                   boolean aiDisabled) {
        return ReplenishmentGenerateResultDTO.builder()
                .asOfDate(asOf)
                .suggestionCount(suggestionCount)
                .pendingCount(pendingCount)
                .coolingSkipped(coolingSkipped)
                .settledRows(settledRows)
                .aiTaskCount(aiTaskCount)
                .aiDisabled(aiDisabled)
                .build();
    }

    private static boolean containsSensitive(String reason) {
        for (String word : SENSITIVE_REASON_WORDS) {
            if (reason.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private static void put(Map<String, Object> target, String key, Object value) {
        if (value != null) {
            target.put(key, value);
        }
    }

    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }

    /** lookbackDays 是这一行按生效策略算出的回溯天数，整批只送一个数时要用它取上限 */
    private record PlannedRow(StoreProductKey key, Product product, Result result,
                              ReplenishmentSuggestion existing, int lookbackDays) {
    }

    private record Enrichable(Long id, Long storeId, String productCode, String productName,
                              String specification, String unit, BigDecimal netDemandQty,
                              BigDecimal avgDailyQty, BigDecimal availableQty, BigDecimal pendingRecvQty,
                              Integer leadDays, BigDecimal safetyQty, BigDecimal suggestedQty,
                              int lookbackDays) {

        private static Enrichable of(Long id, PlannedRow plan) {
            Result result = plan.result();
            return new Enrichable(id, plan.key().storeId(), plan.product().getProductCode(),
                    plan.product().getProductName(), plan.product().getSpecification(),
                    plan.product().getUnit(), result.getNetDemandQty(), result.getAvgDailyQty(),
                    result.getAvailableQty(), result.getPendingRecvQty(), result.getLeadDays(),
                    result.getSafetyQty(), result.getSuggestedQty(), plan.lookbackDays());
        }
    }

    private record AiBatch(Long logId, Long storeId, String storeCode, int lookbackDays,
                           List<Enrichable> rows) {
    }
}
