package com.supplychain.module.purchase.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.ai.AiDraftPipeline;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.entity.ProductCategory;
import com.supplychain.module.product.mapper.ProductCategoryMapper;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.purchase.dto.ReplenishmentPolicyDTO;
import com.supplychain.module.purchase.dto.ReplenishmentSuggestionAdminDTO;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import com.supplychain.module.purchase.entity.ReplenishmentPolicy;
import com.supplychain.module.purchase.entity.ReplenishmentSuggestion;
import com.supplychain.module.purchase.mapper.PurchaseRequestMapper;
import com.supplychain.module.purchase.mapper.ReplenishmentPolicyMapper;
import com.supplychain.module.purchase.mapper.ReplenishmentSuggestionMapper;
import com.supplychain.module.purchase.service.ReplenishmentAdminService;
import com.supplychain.module.purchase.support.ReplenishmentDemandSupport;
import com.supplychain.module.purchase.support.ReplenishmentPolicySupport;
import com.supplychain.module.purchase.vo.ReplenishmentPolicySaveVO;
import com.supplychain.module.purchase.vo.ReplenishmentQueryVO;
import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.mapper.StoreMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 管理端补货建议的查询与维护。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReplenishmentAdminServiceImpl implements ReplenishmentAdminService {

    /** 关键词命中的门店/商品 ID 上限：模糊词可能召回很多行，超出部分按单号再筛 */
    private static final int KEYWORD_ID_LIMIT = 1000;

    /** 导出没有分页也不走查询插件，不封顶就是一次全表载入内存 */
    private static final int EXPORT_MAX_ROWS = 5000;

    /** 不可变集合拒绝 null 键，而还没生成要货单的建议行 requestStatus 就是空：本类两处取用都要先判空 */
    private static final Map<String, String> REQUEST_STATUS_LABELS = Map.of(
            "0", "待审核",
            "1", "已通过",
            "2", "已驳回",
            "3", "已撤回");

    /** 要货单已被撤回或驳回，采纳就不再是既成事实 */
    private static final Set<String> INVALID_REQUEST_STATUS = Set.of("2", "3");

    private final ReplenishmentSuggestionMapper suggestionMapper;
    private final ReplenishmentPolicyMapper policyMapper;
    private final ProductMapper productMapper;
    private final ProductCategoryMapper categoryMapper;
    private final StoreMapper storeMapper;
    private final PurchaseRequestMapper purchaseRequestMapper;
    private final ReplenishmentPolicySupport policySupport;
    /** 模型依据的下发判定与生成侧同源：都经 AiDraftPipeline 读闸，不在这里再写一遍开关口径 */
    private final AiDraftPipeline draftPipeline;

    @Override
    public PageResult<ReplenishmentSuggestionAdminDTO> page(PageParam param, ReplenishmentQueryVO query) {
        Page<ReplenishmentSuggestion> page = new Page<>(param.getPageNum(), param.getPageSize());
        Page<ReplenishmentSuggestion> result = suggestionMapper.selectPage(page, buildWrapper(query));
        return PageResult.of(toDTOs(result.getRecords()), result.getTotal(),
                param.getPageNum(), param.getPageSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void ignore(Long id) {
        ReplenishmentSuggestion row = id == null ? null : suggestionMapper.selectById(id);
        if (row == null) {
            throw new BusinessException("SUGGESTION_NOT_FOUND", "补货建议不存在或已删除");
        }
        if (!Integer.valueOf(ReplenishmentSuggestion.STATUS_PENDING).equals(row.getStatus())) {
            throw new BusinessException("SUGGESTION_NOT_PENDING", "仅待处理的建议可以忽略");
        }
        // 冷却天数取该门店商品的生效策略；不能直接写死 7 天，否则分类/商品级策略被忽略
        LocalDate until = LocalDate.now().plusDays(cooldownDays(row));
        int updated = suggestionMapper.update(null, new LambdaUpdateWrapper<ReplenishmentSuggestion>()
                .eq(ReplenishmentSuggestion::getId, id)
                .eq(ReplenishmentSuggestion::getStatus, ReplenishmentSuggestion.STATUS_PENDING)
                .set(ReplenishmentSuggestion::getStatus, ReplenishmentSuggestion.STATUS_IGNORED)
                .set(ReplenishmentSuggestion::getIgnoreTime, LocalDateTime.now())
                .set(ReplenishmentSuggestion::getIgnoredUntil, until));
        if (updated == 0) {
            throw new BusinessException("SUGGESTION_STATUS_CHANGED", "建议状态已变更，请刷新后重试");
        }
        log.info("[补货建议] 管理端忽略建议: id={}, store={}, product={}, until={}",
                id, row.getStoreId(), row.getProductId(), until);
    }

    @Override
    public List<ReplenishmentPolicyDTO> listPolicies() {
        List<ReplenishmentPolicy> rows = policyMapper.selectList(new LambdaQueryWrapper<ReplenishmentPolicy>()
                .orderByAsc(ReplenishmentPolicy::getScopeType)
                .orderByAsc(ReplenishmentPolicy::getScopeId));
        Map<String, String> names = resolveScopeNames(rows);
        List<ReplenishmentPolicyDTO> result = new ArrayList<>(rows.size());
        for (ReplenishmentPolicy row : rows) {
            ReplenishmentPolicyDTO dto = new ReplenishmentPolicyDTO();
            dto.setId(row.getId());
            dto.setScopeType(row.getScopeType());
            dto.setScopeId(row.getScopeId());
            dto.setScopeName(row.getScopeType() == null || row.getScopeType() == 0
                    ? "全部商品"
                    : names.getOrDefault(scopeKey(row.getScopeType(), row.getScopeId()),
                    "范围 #" + row.getScopeId()));
            dto.setLookbackDays(row.getLookbackDays());
            dto.setReviewDays(row.getReviewDays());
            dto.setServiceLevel(row.getServiceLevel());
            dto.setMinOrderQty(row.getMinOrderQty());
            dto.setIgnoreCooldownDays(row.getIgnoreCooldownDays());
            dto.setEnabled(row.getEnabled());
            dto.setRemark(row.getRemark());
            dto.setUpdateTime(row.getUpdateTime());
            result.add(dto);
        }
        return result;
    }

    /** 按范围类型批量取名，避免逐行回查；范围对象被逻辑删除时名称缺失，由调用方给兜底文案 */
    private Map<String, String> resolveScopeNames(List<ReplenishmentPolicy> rows) {
        Function<Integer, Set<Long>> idsOf = scopeType -> rows.stream()
                .filter(row -> Objects.equals(row.getScopeType(), scopeType))
                .map(ReplenishmentPolicy::getScopeId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, String> names = new LinkedHashMap<>();
        Set<Long> storeIds = idsOf.apply(1);
        if (!storeIds.isEmpty()) {
            for (Store store : storeMapper.selectBatchIds(storeIds)) {
                names.put(scopeKey(1, store.getId()), store.getStoreName());
            }
        }
        Set<Long> categoryIds = idsOf.apply(2);
        if (!categoryIds.isEmpty()) {
            for (ProductCategory category : categoryMapper.selectBatchIds(categoryIds)) {
                names.put(scopeKey(2, category.getId()), category.getCategoryName());
            }
        }
        Set<Long> productIds = idsOf.apply(3);
        if (!productIds.isEmpty()) {
            for (Product product : productMapper.selectBatchIds(productIds)) {
                names.put(scopeKey(3, product.getId()), product.getProductName());
            }
        }
        return names;
    }

    private String scopeKey(Integer scopeType, Long scopeId) {
        return scopeType + ":" + scopeId;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long savePolicy(ReplenishmentPolicySaveVO vo) {
        int scopeType = vo.getScopeType();
        Long scopeId = scopeType == 0 ? 0L : vo.getScopeId();
        if (scopeType != 0) {
            if (scopeId == null || scopeId <= 0) {
                throw new BusinessException("INVALID_POLICY", "请选择策略生效的范围对象");
            }
            verifyScopeTarget(scopeType, scopeId);
        }
        // 引擎只按这两档取 Z 系数，存 92 会让列表显示一个不改变算量的百分比
        BigDecimal level = vo.getServiceLevel();
        if (ReplenishmentDemandSupport.SERVICE_LEVEL_90.compareTo(level) != 0
                && ReplenishmentDemandSupport.SERVICE_LEVEL_95.compareTo(level) != 0) {
            throw new BusinessException("INVALID_POLICY", "服务水平只支持 90% 与 95% 两档");
        }
        Long duplicate = policyMapper.selectCount(new LambdaQueryWrapper<ReplenishmentPolicy>()
                .eq(ReplenishmentPolicy::getScopeType, scopeType)
                .eq(ReplenishmentPolicy::getScopeId, scopeId)
                .ne(vo.getId() != null, ReplenishmentPolicy::getId, vo.getId()));
        if (duplicate != null && duplicate > 0) {
            throw new BusinessException("POLICY_DUPLICATED", "该范围已有策略，请直接编辑原策略");
        }

        if (vo.getId() == null) {
            ReplenishmentPolicy policy = new ReplenishmentPolicy();
            fill(policy, vo, scopeType, scopeId);
            policyMapper.insert(policy);
            return policy.getId();
        }
        if (policyMapper.selectById(vo.getId()) == null) {
            throw new BusinessException("POLICY_NOT_FOUND", "策略不存在或已删除");
        }
        // 显式 set：minOrderQty 与 remark 允许清空，updateById 会跳过 null 保留旧值
        int updated = policyMapper.update(null, new LambdaUpdateWrapper<ReplenishmentPolicy>()
                .eq(ReplenishmentPolicy::getId, vo.getId())
                .set(ReplenishmentPolicy::getScopeType, scopeType)
                .set(ReplenishmentPolicy::getScopeId, scopeId)
                .set(ReplenishmentPolicy::getLookbackDays, vo.getLookbackDays())
                .set(ReplenishmentPolicy::getReviewDays, vo.getReviewDays())
                .set(ReplenishmentPolicy::getServiceLevel, vo.getServiceLevel())
                .set(ReplenishmentPolicy::getMinOrderQty, vo.getMinOrderQty())
                .set(ReplenishmentPolicy::getIgnoreCooldownDays, vo.getIgnoreCooldownDays())
                .set(ReplenishmentPolicy::getEnabled, vo.getEnabled())
                .set(ReplenishmentPolicy::getRemark, vo.getRemark()));
        if (updated == 0) {
            throw new BusinessException("POLICY_NOT_FOUND", "策略不存在或已删除");
        }
        return vo.getId();
    }

    @Override
    public void export(ReplenishmentQueryVO query, OutputStream outputStream) {
        List<ReplenishmentSuggestion> fetched = suggestionMapper.selectList(
                buildWrapper(query).last("LIMIT " + (EXPORT_MAX_ROWS + 1)));
        boolean truncated = fetched.size() > EXPORT_MAX_ROWS;
        List<ReplenishmentSuggestionAdminDTO> rows = toDTOs(
                truncated ? fetched.subList(0, EXPORT_MAX_ROWS) : fetched);
        String[] headers = {"基准日", "门店", "商品编码", "商品名称", "规格", "单位", "日均需求",
                "日需求标准差", "供货周期(天)", "可用库存", "待到货", "期间收货", "期间破损",
                "安全库存", "建议补货量", "状态", "忽略至", "关联要货单", "要货单状态", "AI依据"};
        int[] widths = {12, 18, 16, 22, 18, 8, 12, 14, 12, 12, 12, 12, 12, 12, 14, 20, 12, 22, 12, 40};

        try (SXSSFWorkbook workbook = new SXSSFWorkbook(100)) {
            Sheet sheet = workbook.createSheet("补货建议");
            CellStyle headerStyle = headerStyle(workbook);
            Row header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
                header.getCell(i).setCellStyle(headerStyle);
                sheet.setColumnWidth(i, widths[i] * 256);
            }
            int index = 1;
            for (ReplenishmentSuggestionAdminDTO row : rows) {
                Row line = sheet.createRow(index++);
                int col = 0;
                line.createCell(col++).setCellValue(row.getAsOfDate() == null ? "" : row.getAsOfDate().toString());
                line.createCell(col++).setCellValue(text(row.getStoreName()));
                line.createCell(col++).setCellValue(text(row.getProductCode()));
                line.createCell(col++).setCellValue(text(row.getProductName()));
                line.createCell(col++).setCellValue(text(row.getSpecification()));
                line.createCell(col++).setCellValue(text(row.getUnit()));
                col = number(line, col, row.getAvgDailyQty());
                col = number(line, col, row.getDailyStddev());
                line.createCell(col++).setCellValue(row.getLeadDays() == null ? "" : String.valueOf(row.getLeadDays()));
                col = number(line, col, row.getAvailableQty());
                col = number(line, col, row.getPendingRecvQty());
                col = number(line, col, row.getReceivedQty());
                col = number(line, col, row.getDamagedQty());
                col = number(line, col, row.getSafetyQty());
                col = number(line, col, row.getSuggestedQty());
                line.createCell(col++).setCellValue(statusText(row));
                line.createCell(col++).setCellValue(row.getIgnoredUntil() == null ? "" : row.getIgnoredUntil().toString());
                line.createCell(col++).setCellValue(text(row.getRequestNo()));
                line.createCell(col++).setCellValue(row.getRequestStatus() == null ? ""
                        : text(REQUEST_STATUS_LABELS.get(row.getRequestStatus())));
                line.createCell(col).setCellValue(text(row.getReason()));
            }
            if (truncated) {
                // 截断要写在文件里：只给一个行数偏少的 xlsx，读的人会以为拿到的就是全量
                Row note = sheet.createRow(index);
                note.createCell(0).setCellValue("仅导出最近 " + EXPORT_MAX_ROWS
                        + " 行，请缩小日期范围或按门店筛选后重新导出");
            }
            workbook.write(outputStream);
        } catch (IOException e) {
            throw new BusinessException("EXPORT_FAILED", "导出补货建议失败");
        }
    }

    private LambdaQueryWrapper<ReplenishmentSuggestion> buildWrapper(ReplenishmentQueryVO query) {
        ReplenishmentQueryVO condition = query == null ? new ReplenishmentQueryVO() : query;
        LambdaQueryWrapper<ReplenishmentSuggestion> wrapper = new LambdaQueryWrapper<ReplenishmentSuggestion>()
                .eq(condition.getStoreId() != null, ReplenishmentSuggestion::getStoreId, condition.getStoreId())
                .eq(condition.getStatus() != null, ReplenishmentSuggestion::getStatus, condition.getStatus())
                .ge(condition.getStartDate() != null, ReplenishmentSuggestion::getAsOfDate, condition.getStartDate())
                .le(condition.getEndDate() != null, ReplenishmentSuggestion::getAsOfDate, condition.getEndDate());
        applyKeyword(wrapper, condition.getKeyword());
        return wrapper.orderByDesc(ReplenishmentSuggestion::getAsOfDate)
                .orderByDesc(ReplenishmentSuggestion::getSuggestedQty)
                .orderByDesc(ReplenishmentSuggestion::getId);
    }

    private void applyKeyword(LambdaQueryWrapper<ReplenishmentSuggestion> wrapper, String rawKeyword) {
        String keyword = rawKeyword == null ? null : rawKeyword.trim();
        if (keyword == null || keyword.isEmpty()) {
            return;
        }
        List<Long> storeIds = storeMapper.selectList(new LambdaQueryWrapper<Store>()
                        .select(Store::getId)
                        .like(Store::getStoreName, keyword)
                        .last("LIMIT " + KEYWORD_ID_LIMIT))
                .stream().map(Store::getId).toList();
        List<Long> productIds = productMapper.selectList(new LambdaQueryWrapper<Product>()
                        .select(Product::getId)
                        .and(w -> w.like(Product::getProductCode, keyword).or().like(Product::getProductName, keyword))
                        .last("LIMIT " + KEYWORD_ID_LIMIT))
                .stream().map(Product::getId).toList();
        if (storeIds.isEmpty() && productIds.isEmpty()) {
            wrapper.apply("1 = 0");
            return;
        }
        wrapper.and(w -> {
            if (!productIds.isEmpty()) {
                w.in(ReplenishmentSuggestion::getProductId, productIds);
            }
            if (!storeIds.isEmpty()) {
                if (!productIds.isEmpty()) {
                    w.or();
                }
                w.in(ReplenishmentSuggestion::getStoreId, storeIds);
            }
        });
    }

    private List<ReplenishmentSuggestionAdminDTO> toDTOs(List<ReplenishmentSuggestion> rows) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        // 关闸后已存依据只在出参屏蔽，库里的字节不动：AI 已经关了，列表与导出里不该再出现模型结论
        boolean shipReason = draftPipeline.enabled(AiTaskType.REPLENISHMENT);
        Set<Long> storeIds = rows.stream().map(ReplenishmentSuggestion::getStoreId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Store> stores = storeIds.isEmpty() ? Collections.emptyMap()
                : storeMapper.selectBatchIds(storeIds).stream()
                        .collect(Collectors.toMap(Store::getId, Function.identity()));
        Set<Long> productIds = rows.stream().map(ReplenishmentSuggestion::getProductId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Product> products = productIds.isEmpty() ? Collections.emptyMap()
                : productMapper.selectBatchIds(productIds).stream()
                        .collect(Collectors.toMap(Product::getId, Function.identity()));
        Set<Long> requestIds = rows.stream().map(ReplenishmentSuggestion::getRequestId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, PurchaseRequest> requests = requestIds.isEmpty() ? Collections.emptyMap()
                : purchaseRequestMapper.selectBatchIds(requestIds).stream()
                        .collect(Collectors.toMap(PurchaseRequest::getId, Function.identity()));

        List<ReplenishmentSuggestionAdminDTO> result = new ArrayList<>(rows.size());
        for (ReplenishmentSuggestion row : rows) {
            ReplenishmentSuggestionAdminDTO dto = new ReplenishmentSuggestionAdminDTO();
            dto.setId(row.getId());
            dto.setAsOfDate(row.getAsOfDate());
            dto.setStoreId(row.getStoreId());
            Store store = stores.get(row.getStoreId());
            dto.setStoreName(store == null ? null : store.getStoreName());
            dto.setProductId(row.getProductId());
            Product product = products.get(row.getProductId());
            if (product != null) {
                dto.setProductCode(product.getProductCode());
                dto.setProductName(product.getProductName());
                dto.setSpecification(product.getSpecification());
                dto.setUnit(product.getUnit());
            }
            dto.setAvgDailyQty(row.getAvgDailyQty());
            dto.setDailyStddev(row.getDailyStddev());
            dto.setLeadDays(row.getLeadDays());
            dto.setAvailableQty(row.getAvailableQty());
            dto.setPendingRecvQty(row.getPendingRecvQty());
            dto.setReceivedQty(row.getReceivedQty());
            dto.setDamagedQty(row.getDamagedQty());
            dto.setSafetyQty(row.getSafetyQty());
            dto.setSuggestedQty(row.getSuggestedQty());
            dto.setStatus(row.getStatus());
            dto.setStatusHint(statusHint(row));
            dto.setIgnoreTime(row.getIgnoreTime());
            dto.setIgnoredUntil(row.getIgnoredUntil());
            dto.setReason(shipReason ? row.getReason() : null);
            dto.setRequestId(row.getRequestId());
            PurchaseRequest request = requests.get(row.getRequestId());
            if (request != null) {
                dto.setRequestNo(request.getRequestNo());
                dto.setRequestStatus(request.getStatus());
            }
            result.add(dto);
        }
        return result;
    }

    private int cooldownDays(ReplenishmentSuggestion row) {
        List<ReplenishmentPolicy> policies;
        try {
            policies = policyMapper.selectList(new LambdaQueryWrapper<ReplenishmentPolicy>()
                    .eq(ReplenishmentPolicy::getEnabled, 1));
        } catch (Exception e) {
            // 策略表读不到时按默认参数处理，忽略动作本身不能被它挡住
            log.warn("[补货建议] 读取策略失败，忽略冷却按默认值: {}", e.toString());
            policies = List.of();
        }
        Long categoryId = null;
        if (row.getProductId() != null) {
            Product product = productMapper.selectById(row.getProductId());
            categoryId = product == null ? null : product.getCategoryId();
        }
        return policySupport.resolve(policies, row.getStoreId(), row.getProductId(), categoryId)
                .ignoreCooldownDays();
    }

    private void verifyScopeTarget(int scopeType, Long scopeId) {
        boolean exists = switch (scopeType) {
            case 1 -> storeMapper.selectById(scopeId) != null;
            case 2 -> categoryMapper.selectById(scopeId) != null;
            case 3 -> productMapper.selectById(scopeId) != null;
            default -> false;
        };
        if (!exists) {
            throw new BusinessException("INVALID_POLICY", "策略范围对象不存在或已删除");
        }
    }

    private void fill(ReplenishmentPolicy policy, ReplenishmentPolicySaveVO vo, int scopeType, Long scopeId) {
        policy.setScopeType(scopeType);
        policy.setScopeId(scopeId);
        policy.setLookbackDays(vo.getLookbackDays());
        policy.setReviewDays(vo.getReviewDays());
        policy.setServiceLevel(vo.getServiceLevel());
        policy.setMinOrderQty(vo.getMinOrderQty());
        policy.setIgnoreCooldownDays(vo.getIgnoreCooldownDays());
        policy.setEnabled(vo.getEnabled());
        policy.setRemark(vo.getRemark());
    }

    /** 状态列要回答「为什么看不到」与「它还会提醒吗」，不能只给一个状态码 */
    private String statusText(ReplenishmentSuggestionAdminDTO row) {
        int status = row.getStatus() == null ? ReplenishmentSuggestion.STATUS_INSUFFICIENT : row.getStatus();
        return switch (status) {
            case ReplenishmentSuggestion.STATUS_ADOPTED -> {
                String base = row.getRequestNo() == null ? "已采纳" : "已采纳（" + row.getRequestNo() + "）";
                yield row.getRequestStatus() != null && INVALID_REQUEST_STATUS.contains(row.getRequestStatus())
                        ? base + " 已失效" : base;
            }
            case ReplenishmentSuggestion.STATUS_IGNORED ->
                    row.getIgnoredUntil() == null ? "已忽略" : "已忽略至 " + row.getIgnoredUntil();
            case ReplenishmentSuggestion.STATUS_PENDING -> "待处理";
            default -> row.getStatusHint() == null ? "数据不足" : "数据不足（" + row.getStatusHint() + "）";
        };
    }

    /**
     * leadDays 为空只可能是供货周期取不到（绑定没填且无历史收货样本），
     * 有值时算不出建议就只剩销售天数不够这一条原因。
     */
    private String statusHint(ReplenishmentSuggestion row) {
        if (!Integer.valueOf(ReplenishmentSuggestion.STATUS_INSUFFICIENT).equals(row.getStatus())) {
            return null;
        }
        return row.getLeadDays() == null
                ? "缺供货周期：给商品绑定供应商并填供货周期，或等有历史收货记录"
                : "首次销售不足 " + ReplenishmentDemandSupport.MIN_HISTORY_DAYS + " 天，算不出日均需求";
    }

    private CellStyle headerStyle(SXSSFWorkbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return style;
    }

    private static int number(Row line, int col, BigDecimal value) {
        if (value != null) {
            line.createCell(col).setCellValue(value.doubleValue());
        } else {
            line.createCell(col).setCellValue("");
        }
        return col + 1;
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
