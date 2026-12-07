package com.supplychain.module.purchase.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.supplychain.common.ai.AiAdoptionSupport;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.purchase.dto.ReplenishmentSuggestionStoreDTO;
import com.supplychain.module.purchase.entity.ReplenishmentSuggestion;
import com.supplychain.module.purchase.mapper.ReplenishmentSuggestionMapper;
import com.supplychain.module.purchase.service.ReplenishmentSuggestionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 门店端补货建议的读取与状态流转。
 * 采纳与失效都在要货单事务内改建议行，日志回写交给 afterCommit，
 * 与「AI 只起草、采纳由业务提交回写」同一条时序。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReplenishmentSuggestionServiceImpl implements ReplenishmentSuggestionService {

    private final ReplenishmentSuggestionMapper suggestionMapper;
    private final ProductMapper productMapper;
    private final AiAdoptionSupport aiAdoptionSupport;

    @Override
    public List<ReplenishmentSuggestionStoreDTO> listForStore(Long storeId) {
        ReplenishmentSuggestion latest = suggestionMapper.selectOne(
                new LambdaQueryWrapper<ReplenishmentSuggestion>()
                        .select(ReplenishmentSuggestion::getAsOfDate)
                        .eq(ReplenishmentSuggestion::getStoreId, storeId)
                        .orderByDesc(ReplenishmentSuggestion::getAsOfDate)
                        .last("LIMIT 1"));
        if (latest == null || latest.getAsOfDate() == null) {
            return Collections.emptyList();
        }
        List<ReplenishmentSuggestion> rows = suggestionMapper.selectList(
                new LambdaQueryWrapper<ReplenishmentSuggestion>()
                        .eq(ReplenishmentSuggestion::getStoreId, storeId)
                        .eq(ReplenishmentSuggestion::getAsOfDate, latest.getAsOfDate())
                        .gt(ReplenishmentSuggestion::getStatus, ReplenishmentSuggestion.STATUS_INSUFFICIENT)
                        // 建议量为 0 的行没有要补的货，列出来只会让门店逐行确认「这条不用管」；
                        // 管理端仍能看到它们，那里要回答的是「为什么这个商品没提醒」
                        .gt(ReplenishmentSuggestion::getSuggestedQty, BigDecimal.ZERO)
                        .orderByDesc(ReplenishmentSuggestion::getSuggestedQty));
        if (rows.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> productIds = rows.stream()
                .map(ReplenishmentSuggestion::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Product> products = productIds.isEmpty() ? Collections.emptyMap()
                : productMapper.selectBatchIds(productIds).stream()
                        .collect(Collectors.toMap(Product::getId, Function.identity()));
        return rows.stream()
                .map(row -> toDTO(row, products.get(row.getProductId())))
                .collect(Collectors.toList());
    }

    @Override
    public void adopt(Long storeId, Long operatorId, Map<Long, Long> suggestionByProduct, Long requestId) {
        if (suggestionByProduct == null || suggestionByProduct.isEmpty()) {
            return;
        }
        Set<Long> ids = new LinkedHashSet<>(suggestionByProduct.values());
        Map<Long, ReplenishmentSuggestion> rows = suggestionMapper.selectList(
                        new LambdaQueryWrapper<ReplenishmentSuggestion>()
                                .in(ReplenishmentSuggestion::getId, ids))
                .stream()
                .collect(Collectors.toMap(ReplenishmentSuggestion::getId, Function.identity()));
        for (Map.Entry<Long, Long> entry : suggestionByProduct.entrySet()) {
            ReplenishmentSuggestion row = rows.get(entry.getValue());
            // 别的门店的建议行是越权引用，直接拒绝；不存在同理，静默忽略会让人以为采纳成功
            if (row == null || !Objects.equals(row.getStoreId(), storeId)) {
                throw new BusinessException("INVALID_SUGGESTION", "补货建议不存在或不属于当前门店");
            }
            // 建议行与明细商品必须对得上：只改数量是采纳，换了商品是借用别人的建议
            if (!Objects.equals(row.getProductId(), entry.getKey())) {
                throw new BusinessException("INVALID_SUGGESTION", "补货建议与商品明细不一致");
            }
        }

        Set<Long> touchedLogs = new LinkedHashSet<>();
        for (Map.Entry<Long, Long> entry : suggestionByProduct.entrySet()) {
            ReplenishmentSuggestion row = rows.get(entry.getValue());
            if (!Integer.valueOf(ReplenishmentSuggestion.STATUS_PENDING).equals(row.getStatus())) {
                // 已采纳/已忽略的行不覆盖：重复提交同一建议时保留首次的归属
                continue;
            }
            int updated = suggestionMapper.update(null, new LambdaUpdateWrapper<ReplenishmentSuggestion>()
                    .eq(ReplenishmentSuggestion::getId, entry.getValue())
                    .eq(ReplenishmentSuggestion::getStoreId, storeId)
                    .eq(ReplenishmentSuggestion::getStatus, ReplenishmentSuggestion.STATUS_PENDING)
                    .set(ReplenishmentSuggestion::getStatus, ReplenishmentSuggestion.STATUS_ADOPTED)
                    .set(ReplenishmentSuggestion::getRequestId, requestId));
            if (updated > 0 && row.getAiTaskId() != null) {
                touchedLogs.add(row.getAiTaskId());
            }
        }
        for (Long logId : touchedLogs) {
            aiAdoptionSupport.adopt(AiTaskType.REPLENISHMENT, AiBizType.STORE_REPLENISHMENT, storeId, logId,
                    operatorId);
        }
    }

    @Override
    public void invalidateByRequest(Long storeId, Long requestId, String reason) {
        if (storeId == null || requestId == null) {
            return;
        }
        List<ReplenishmentSuggestion> adopted = suggestionMapper.selectList(
                new LambdaQueryWrapper<ReplenishmentSuggestion>()
                        .eq(ReplenishmentSuggestion::getStoreId, storeId)
                        .eq(ReplenishmentSuggestion::getRequestId, requestId)
                        .eq(ReplenishmentSuggestion::getStatus, ReplenishmentSuggestion.STATUS_ADOPTED));
        if (adopted.isEmpty()) {
            return;
        }
        int reverted = suggestionMapper.update(null, new LambdaUpdateWrapper<ReplenishmentSuggestion>()
                .eq(ReplenishmentSuggestion::getStoreId, storeId)
                .eq(ReplenishmentSuggestion::getRequestId, requestId)
                .eq(ReplenishmentSuggestion::getStatus, ReplenishmentSuggestion.STATUS_ADOPTED)
                .set(ReplenishmentSuggestion::getStatus, ReplenishmentSuggestion.STATUS_PENDING)
                .set(ReplenishmentSuggestion::getRequestId, null));
        if (reverted == 0) {
            return;
        }
        Set<Long> logIds = adopted.stream()
                .map(ReplenishmentSuggestion::getAiTaskId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        for (Long logId : logIds) {
            Long remaining = suggestionMapper.selectCount(new LambdaQueryWrapper<ReplenishmentSuggestion>()
                    .eq(ReplenishmentSuggestion::getAiTaskId, logId)
                    .eq(ReplenishmentSuggestion::getStatus, ReplenishmentSuggestion.STATUS_ADOPTED));
            // 同一批里还有别的行被采纳时整批仍是「至少一行被采纳」，不能退回
            if (remaining == null || remaining == 0) {
                aiAdoptionSupport.invalidateBatch(AiTaskType.REPLENISHMENT, AiBizType.STORE_REPLENISHMENT,
                        storeId, logId, reason);
            }
        }
        log.info("[补货建议] 要货单 {} 撤回/驳回，退回建议 {} 条", requestId, reverted);
    }

    private ReplenishmentSuggestionStoreDTO toDTO(ReplenishmentSuggestion row, Product product) {
        ReplenishmentSuggestionStoreDTO dto = new ReplenishmentSuggestionStoreDTO();
        dto.setId(row.getId());
        dto.setProductId(row.getProductId());
        if (product != null) {
            dto.setProductName(product.getProductName());
            dto.setProductCode(product.getProductCode());
            dto.setSpecification(product.getSpecification());
            dto.setUnit(product.getUnit());
        }
        dto.setSuggestedQty(row.getSuggestedQty());
        dto.setStatus(row.getStatus());
        dto.setAsOfDate(row.getAsOfDate());
        dto.setText(text(row));
        return dto;
    }

    /**
     * 门店端只出固定模板文案：待处理行给到数量为止，单位是 product_unit 的字典码，
     * 由端上换成中文标签再拼——服务端直接接上去，门店读到的就是「建议补货 121」
     */
    private String text(ReplenishmentSuggestion row) {
        int status = row.getStatus() == null ? ReplenishmentSuggestion.STATUS_INSUFFICIENT : row.getStatus();
        if (status == ReplenishmentSuggestion.STATUS_ADOPTED) {
            return "已采纳，已生成要货单";
        }
        if (status == ReplenishmentSuggestion.STATUS_IGNORED) {
            return row.getIgnoredUntil() == null ? "已忽略" : "已忽略，至 " + row.getIgnoredUntil() + " 前不再提示";
        }
        return "建议补货 " + qty(row.getSuggestedQty());
    }

    private String qty(BigDecimal value) {
        if (value == null) {
            return "0";
        }
        return value.stripTrailingZeros().toPlainString();
    }
}
