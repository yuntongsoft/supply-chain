package com.supplychain.module.purchase.support;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiCallResult;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.module.purchase.dto.AiAbnormalDraftDTO;
import com.supplychain.module.purchase.dto.SupplierAbnormalDraftDTO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderAbnormal;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderAbnormalMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.system.dto.AiDraftDTO;
import com.supplychain.module.system.service.AiTaskLogQueryService;
import com.supplychain.module.supplier.entity.SupplierAccount;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 异常处理草稿：把一条异常工单读成「类型 + 描述 + 涉及明细数」交给模型，换回归类、处置建议与一段回复正文。
 * <p>
 * 载荷只送类型、描述与涉及明细数：联系方式字段不送，描述里的号码由脱敏层打码，称呼这类自由文本不在打码范围内；
 * 供应商端这一趟不带我方允许的处置方式清单，出参也只有回复正文。本类不写任何业务表，也不自动发送——
 * 发送仍是既有的处理与响应接口，那两处带 aiTaskId 回来才把这一行标成已采纳。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiAbnormalDraftSupport {

    private static final String READY = "READY";

    /** 回查路径本轮没有调用模型，与「调用失败」是两件事，不能共用一个码 */
    private static final String NONE = "NONE";

    private static final String CATEGORY_MARK = "异常归类";

    private static final String ADVICE_MARK = "处理建议";

    private static final String REPLY_MARK = "回复草稿";

    /** 已结案的工单没有落点，不值得为它等一次 5~30 秒的模型调用 */
    private static final List<String> OPEN_STATUSES = List.of(
            StatusEnum.AbnormalStatus.PENDING.getCode(),
            StatusEnum.AbnormalStatus.PROCESSING.getCode(),
            StatusEnum.AbnormalStatus.ESCALATED.getCode());

    /** 供应商能提交响应的只有这两种状态，等几十秒换来的是一份提交不进去的草稿 */
    private static final List<String> SUPPLIER_RESPONDABLE = List.of(
            StatusEnum.AbnormalStatus.PENDING.getCode(),
            StatusEnum.AbnormalStatus.ESCALATED.getCode());

    private final PurchaseOrderAbnormalMapper abnormalMapper;
    private final PurchaseOrderMapper purchaseOrderMapper;
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    private final AiGateway aiGateway;
    private final AiTaskLogQueryService aiTaskLogQueryService;

    /**
     * 管理端现点现生成：同步等模型，本方法不开事务，模型侧的任何失败只体现在 aiReason 上。
     */
    public AiAbnormalDraftDTO generate(Long abnormalId) {
        Context context = load(abnormalId);
        String skip = skipReason(context, OPEN_STATUSES, "该异常已结案，未调用模型");
        if (skip != null) {
            return base(context).aiReason(NONE).aiMessage(skip).build();
        }
        AiCallResult result = aiGateway.call(request(context, AiEnd.ADMIN));
        if (!result.isSuccess()) {
            return base(context).aiReason(errorCode(result)).aiMessage(result.getErrorMessage())
                    .aiTaskId(result.getAiTaskId()).build();
        }
        Map<String, String> sections = sections(result.getText());
        StatusEnum.AbnormalType category = category(sections.get(CATEGORY_MARK));
        StatusEnum.AbnormalHandleMethod method = method(sections.get(ADVICE_MARK));
        return base(context)
                .aiReason(READY)
                .aiTaskId(result.getAiTaskId())
                .model(result.getModel())
                .generatedTime(LocalDateTime.now())
                .suggestedCategory(category == null ? null : category.getCode())
                .suggestedCategoryLabel(category == null ? null : category.getLabel())
                .suggestedHandleMethod(method == null ? null : Integer.valueOf(method.getCode()))
                .suggestedHandleMethodLabel(method == null ? null : method.getLabel())
                .advice(sections.get(ADVICE_MARK))
                .replyDraft(sections.get(REPLY_MARK))
                .build();
    }

    /**
     * 重新打开处理弹窗时的回查：只读最近一条未处置的草稿，不产生新调用、不落新行，所以可以是 GET。
     * 限定管理端发起的那一行——同一条异常供应商也起草过自己的回复，两边的正文读者不同，混用等于把
     * 供应商的话当成给采购员的处理建议。
     * 文字类环节的正文落在 rationale 而不是 draft_values，读回后按同样的段标记重解析。
     */
    public AiAbnormalDraftDTO latest(Long abnormalId) {
        Context context = load(abnormalId);
        AiDraftDTO draft = aiTaskLogQueryService.latestDraft(
                AiTaskType.ABNORMAL_REPLY, AiBizType.PURCHASE_ABNORMAL, abnormalId, AiEnd.ADMIN);
        if (draft == null) {
            return base(context).aiReason(NONE).build();
        }
        Map<String, String> sections = sections(draft.getRationale());
        StatusEnum.AbnormalType category = category(sections.get(CATEGORY_MARK));
        StatusEnum.AbnormalHandleMethod method = method(sections.get(ADVICE_MARK));
        return base(context)
                .aiReason(READY)
                .aiTaskId(draft.getLogId())
                .model(draft.getModel())
                .generatedTime(draft.getGeneratedTime())
                .suggestedCategory(category == null ? null : category.getCode())
                .suggestedCategoryLabel(category == null ? null : category.getLabel())
                .suggestedHandleMethod(method == null ? null : Integer.valueOf(method.getCode()))
                .suggestedHandleMethodLabel(method == null ? null : method.getLabel())
                .advice(sections.get(ADVICE_MARK))
                .replyDraft(sections.get(REPLY_MARK))
                .build();
    }

    private Map<String, Object> payload(Context context, AiEnd end) {
        PurchaseOrderAbnormal abnormal = context.abnormal();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("abnormalKey", "ABN" + abnormal.getId());
        payload.put("abnormalType", StatusEnum.AbnormalType.getLabel(abnormal.getAbnormalType()));
        payload.put("abnormalDesc", abnormal.getDescription());
        // 真实采购单号带业务日期，对结论没有增量，却会把内部编号规则带出网——与异常号同一口径掩成 PO + 主键
        payload.put("orderKey", "PO" + abnormal.getOrderId());
        payload.put("itemCount", context.itemCount());
        if (end == AiEnd.ADMIN) {
            payload.put("abnormalTypeOptions", Arrays.stream(StatusEnum.AbnormalType.values())
                    .map(StatusEnum.AbnormalType::getLabel).toList());
            payload.put("handleMethodOptions", Arrays.stream(StatusEnum.AbnormalHandleMethod.values())
                    .map(StatusEnum.AbnormalHandleMethod::getLabel).toList());
        }
        return payload;
    }

    private AiCallRequest request(Context context, AiEnd end) {
        PurchaseOrderAbnormal abnormal = context.abnormal();
        return AiCallRequest.builder()
                .task(AiTaskType.ABNORMAL_REPLY)
                .end(end)
                .bizType(AiBizType.PURCHASE_ABNORMAL)
                .bizId(abnormal.getId())
                .storeId(abnormal.getStoreId())
                .supplierId(context.supplierId())
                .payload(payload(context, end))
                .build();
    }

    /** 描述为空就没有可用于起草的依据；状态不在可响应集合里时，一次模型调用换来的是提交不进去的草稿 */
    private String skipReason(Context context, List<String> respondable, String closedHint) {
        PurchaseOrderAbnormal abnormal = context.abnormal();
        if (abnormal.getDescription() == null || abnormal.getDescription().isBlank()) {
            return "异常描述为空，没有可用于起草的依据，请先补充描述";
        }
        return respondable.contains(abnormal.getAbnormalStatus()) ? null : closedHint;
    }

    private String errorCode(AiCallResult result) {
        return result.getErrorCode() == null ? AiErrorCode.UPSTREAM_4XX.name() : result.getErrorCode().name();
    }

    private AiAbnormalDraftDTO.AiAbnormalDraftDTOBuilder base(Context context) {
        return AiAbnormalDraftDTO.builder()
                .abnormalId(context.abnormal().getId())
                .orderId(context.abnormal().getOrderId())
                .orderNo(context.orderNo())
                .currentCategoryLabel(StatusEnum.AbnormalType.getLabel(context.abnormal().getAbnormalType()))
                .riskLevel(AiTaskType.ABNORMAL_REPLY.getRisk().name());
    }

    private Context load(Long abnormalId) {
        PurchaseOrderAbnormal abnormal = abnormalMapper.selectById(abnormalId);
        if (abnormal == null) {
            throw new BusinessException("ABNORMAL_NOT_FOUND", "异常记录不存在");
        }
        PurchaseOrder order = abnormal.getOrderId() == null ? null
                : purchaseOrderMapper.selectById(abnormal.getOrderId());
        if (order == null) {
            throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
        }
        return new Context(abnormal, order.getOrderNo(), order.getSupplierId(), itemCount(order.getId(), abnormal));
    }

    /** 门店上报的异常只涉及本店明细，整单异常才按整单计数 */
    private int itemCount(Long orderId, PurchaseOrderAbnormal abnormal) {
        LambdaQueryWrapper<PurchaseOrderItem> wrapper = new LambdaQueryWrapper<PurchaseOrderItem>()
                .eq(PurchaseOrderItem::getOrderId, orderId);
        if (abnormal.getStoreId() != null) {
            wrapper.eq(PurchaseOrderItem::getStoreId, abnormal.getStoreId());
        }
        Long counted = purchaseOrderItemMapper.selectCount(wrapper);
        return counted == null ? 0 : counted.intValue();
    }

    /**
     * 供应商端起草自己那段回复：只认本供应商的采购单，出参里没有归类与处置建议。
     * 供应商 ID 与其他供应商端查询同一口径取自会话，不经过 Controller 传参。
     */
    public SupplierAbnormalDraftDTO supplierDraft(Long abnormalId) {
        Context context = loadForSupplier(abnormalId, currentSupplierId());
        String skip = skipReason(context, SUPPLIER_RESPONDABLE,
                "该异常已进入处理中或已结案，不需要再回复，未调用模型");
        if (skip != null) {
            return SupplierAbnormalDraftDTO.builder()
                    .abnormalId(abnormalId).aiReason(NONE).aiMessage(skip).build();
        }
        AiCallResult result = aiGateway.call(request(context, AiEnd.SUPPLIER));
        if (!result.isSuccess()) {
            return SupplierAbnormalDraftDTO.builder()
                    .abnormalId(abnormalId)
                    .aiReason(errorCode(result))
                    .aiMessage(result.getErrorMessage())
                    .aiTaskId(result.getAiTaskId())
                    .build();
        }
        return SupplierAbnormalDraftDTO.builder()
                .abnormalId(abnormalId)
                .aiReason(READY)
                .aiTaskId(result.getAiTaskId())
                .replyDraft(sections(result.getText()).get(REPLY_MARK))
                .generatedTime(LocalDateTime.now())
                .build();
    }

    /** 供应商只能给自己的异常起草，归属不符时报「不存在」，与响应接口同一口径不暴露工单存在性 */
    private Context loadForSupplier(Long abnormalId, Long supplierId) {
        Context context = load(abnormalId);
        if (supplierId == null || !supplierId.equals(context.supplierId())) {
            throw new BusinessException("ABNORMAL_NOT_FOUND", "异常记录不存在");
        }
        return context;
    }

    private Long currentSupplierId() {
        Object account = StpUtil.getTokenSession().get("account");
        if (!(account instanceof SupplierAccount)) {
            throw new BusinessException("PERMISSION_DENIED", "只有供应商用户可以起草异常回复");
        }
        return ((SupplierAccount) account).getSupplierId();
    }

    /**
     * 段落标记之外的散落行不收：模型偶尔会在第一个标记前重复一句任务复述，
     * 那一句既不是建议也不是正文，拼进正文会让人看到半截提示词
     */
    private Map<String, String> sections(String text) {
        Map<String, StringBuilder> buffers = new LinkedHashMap<>();
        if (text == null || text.isBlank()) {
            return Map.of();
        }
        StringBuilder buffer = null;
        for (String raw : text.split("\\R")) {
            String line = unbulleted(raw.strip());
            String mark = markOf(line);
            if (mark != null) {
                buffer = buffers.computeIfAbsent(mark, key -> new StringBuilder());
                append(buffer, afterMark(line, mark));
                continue;
            }
            if (buffer == null) {
                continue;
            }
            append(buffer, line);
        }
        Map<String, String> out = new LinkedHashMap<>();
        buffers.forEach((mark, value) -> {
            if (value.length() > 0) {
                out.put(mark, value.toString());
            }
        });
        return out;
    }

    /** 标记与正文大多写在同一行，只吃掉标记会把整段建议丢掉 */
    private String afterMark(String line, String mark) {
        int index = line.indexOf(mark);
        String rest = index < 0 ? "" : line.substring(index + mark.length()).strip();
        while (rest.startsWith("】") || rest.startsWith("：") || rest.startsWith(":")) {
            rest = rest.substring(1).strip();
        }
        return unbulleted(rest);
    }

    /** 列表符号与标记都可能带，先去符号再认标记，否则「- 【回复草稿】…」会被当成上一段的续行 */
    private String unbulleted(String line) {
        return line.startsWith("-") || line.startsWith("•") ? line.substring(1).strip() : line;
    }

    private void append(StringBuilder buffer, String line) {
        if (line.isEmpty()) {
            return;
        }
        if (buffer.length() > 0) {
            buffer.append('\n');
        }
        buffer.append(line);
    }

    /** 同时认「【处理建议】」与「处理建议：」两种写法，模型把方括号换成别的分隔时不该整段丢掉 */
    private String markOf(String line) {
        for (String mark : List.of(CATEGORY_MARK, ADVICE_MARK, REPLY_MARK)) {
            if (line.startsWith("【" + mark + "】") || line.startsWith(mark + "：") || line.startsWith(mark + ":")) {
                return mark;
            }
        }
        return null;
    }

    /**
     * 归类必须逐字落在登记表里：把模型发明的类型显示成一个能用的编码，
     * 采购员看不出来，改错异常类型比没有建议更糟
     */
    private StatusEnum.AbnormalType category(String line) {
        if (line == null) {
            return null;
        }
        for (StatusEnum.AbnormalType type : StatusEnum.AbnormalType.values()) {
            if (line.contains(type.getLabel())) {
                return type;
            }
        }
        return null;
    }

    /**
     * 处理建议是「选一项 + 说明原因」，正文里只出现一项标签时按那一项预选；
     * 出现两项以上就不猜，让采购员按说明自己选，错预选会把不合适的处置方式一路带到结案
     */
    private StatusEnum.AbnormalHandleMethod method(String advice) {
        if (advice == null) {
            return null;
        }
        List<StatusEnum.AbnormalHandleMethod> hits = new ArrayList<>();
        for (StatusEnum.AbnormalHandleMethod method : StatusEnum.AbnormalHandleMethod.values()) {
            if (advice.contains(method.getLabel())) {
                hits.add(method);
            }
        }
        return hits.size() == 1 ? hits.get(0) : null;
    }

    private record Context(PurchaseOrderAbnormal abnormal, String orderNo, Long supplierId, int itemCount) {
    }
}
