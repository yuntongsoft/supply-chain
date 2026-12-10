package com.supplychain.module.supplier.support;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.supplychain.common.ai.AiBizType;
import com.supplychain.common.ai.AiCallRequest;
import com.supplychain.common.ai.AiCallResult;
import com.supplychain.common.ai.AiEnd;
import com.supplychain.common.ai.AiErrorCode;
import com.supplychain.common.ai.AiGateway;
import com.supplychain.common.ai.AiImageSupport;
import com.supplychain.common.ai.AiPdfSupport;
import com.supplychain.common.ai.AiTaskType;
import com.supplychain.common.ai.AiTrigger;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.util.DecimalScale;
import com.supplychain.module.dict.dto.DictItemDTO;
import com.supplychain.module.dict.service.DictService;
import com.supplychain.module.inquiry.dto.QuoteDTO;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.inquiry.entity.InquiryOrderItem;
import com.supplychain.module.inquiry.mapper.InquiryOrderItemMapper;
import com.supplychain.module.inquiry.mapper.InquiryOrderMapper;
import com.supplychain.module.inquiry.mapper.QuoteMapper;
import com.supplychain.module.product.entity.ProductSupplierBinding;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import com.supplychain.module.supplier.dto.SupplierQuoteRecognitionDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 报价识别：一家供应商的一次上传，按附件类型走两条通道。
 * 表格由 {@link QuoteSheetReader} 本地读格 + 表头别名认列，列名对不齐时另把首行送模型认一次列
 * （{@link AiTaskType#QUOTE_SHEET_MAPPING}），单价与数量的值始终不出境；
 * 图片与 PDF（{@link AiPdfSupport} 渲染成页图）走视觉模型，图片先重编码去掉 EXIF/GPS。
 * 两条通道都只解析本次询价里该供应商自己能报的明细，
 * 结果一律落到「预填 + 人工确认」，本类不写任何业务表。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiQuoteRecognitionSupport {

    /** 模型只允许回答这两列，其余键在网关按 outputFields 丢弃 */
    private static final Set<String> OUTPUT_FIELDS = Set.of("items", "unmatched");

    /** 表头映射只认列，模型多答的 unmatched/rationale 不进业务出参 */
    private static final Set<String> MAPPING_OUTPUT_FIELDS = Set.of("mappings");

    /** 首行送模型认列的列数上限：正常报价单不至于这么宽，超出部分既不送也不认 */
    private static final int MAX_HEADER_CELLS = 30;

    /** 单个表头超过 40 字一般是把说明挤进了一格，截断后关键词还在 */
    private static final int MAX_HEADER_CHARS = 40;

    private static final String CHANNEL_IMAGE = "IMAGE";

    private static final String CHANNEL_PDF = "PDF";

    private static final String CHANNEL_SHEET = "SHEET";

    /** 与图片通道同一个字节天花板：POI 读 xlsx 是把 zip 全展开，20MB 的表能吃掉几百兆堆 */
    private static final int MAX_SHEET_BYTES = 8 * 1024 * 1024;

    /** 与提交侧 @Digits 同一天花板，识别出超上限的值要当场退回手工填写 */
    private static final BigDecimal MAX_PRICE = DecimalScale.MAX_PRICE;

    private static final BigDecimal MIN_QUANTITY = new BigDecimal("0.01");

    private static final int MAX_REMARK_CHARS = 500;

    private static final String WARRANTY_DICT = "warranty_plan";

    /**
     * 表格里的质保列常写「30天」，字典标签却是「30 天质保」，这里只补天数与档位码一一对得上的写法；
     * 「一个月」「三年」不做折算——折算出来的档位供应商自己没报过，核对时无从判断
     */
    private static final Pattern PLAIN_DAYS = Pattern.compile("^(\\d{1,3})天$");

    /** 档位码写成 DAYS_30，normalize 会吃掉下划线，所以这里按 days30 匹配 */
    private static final Pattern DAYS_CODE = Pattern.compile("^days(\\d{1,3})$");

    /**
     * 「数量」这条泛别名不能把买方要的量认成供应商的可供量：提示词里同样禁止模型拿询价需求量顶替可供量，
     * 本地认列这一侧要是认了，供应商看到的就是一个来路不对却已经填好的数字
     */
    private static final String[] DEMAND_HEADERS = {"询价数量", "需求数量", "订购数量", "采购数量", "预计数量"};

    /**
     * 表格认列的别名表，行序即优先级，「单价」排在「价格」前是为了让「含税单价」不被更泛的别名抢走。
     * 别名只认列不认值，改这里不影响文件解析。
     */
    private static final String[][] COLUMN_ALIASES = {
            {"productCode", "商品编码", "产品编码", "物料编码", "商品编号", "货号", "编码", "编号", "sku", "条码", "条形码"},
            {"productName", "商品名称", "产品名称", "物料名称", "货品名称", "品名", "名称", "商品"},
            {"specification", "规格型号", "规格", "型号"},
            {"unit", "计量单位", "单位"},
            {"unitPrice", "含税单价", "未税单价", "供货单价", "参考单价", "单价", "报价", "价格"},
            {"maxSupplyQuantity", "最大供货量", "最大可供应量", "可供数量", "供货数量", "可供量", "数量"},
            {"warranty", "质保方案", "质保期", "保修期", "质保", "保修"},
            {"remark", "备注说明", "备注", "说明"},
    };

    private final InquiryOrderMapper inquiryOrderMapper;
    private final InquiryOrderItemMapper inquiryOrderItemMapper;
    private final ProductSupplierBindingMapper productSupplierBindingMapper;
    private final QuoteMapper quoteMapper;
    private final DictService dictService;
    private final AiGateway aiGateway;

    /**
     * 现点现识别：同步等模型（一次 5~30 秒），本方法不开事务、不写业务表。
     * 表格通道只在列名对不齐时才调用模型，模型侧失败只体现在 aiReason 上。
     *
     * @param declaredExt 容器改写过临时文件名时前端补带的扩展名，只用来选解析通道
     */
    public SupplierQuoteRecognitionDTO recognize(Long inquiryId, Long supplierId, MultipartFile file,
                                                 String declaredExt) {
        InquiryOrder inquiry = loadQuotable(inquiryId, supplierId);
        List<InquiryOrderItem> items = quotableItems(inquiryId, supplierId);
        if (items.isEmpty()) {
            return empty(inquiry, null, "NO_ITEMS",
                    "本次询价没有你已绑定并可报价的商品，无法识别");
        }
        byte[] bytes = readBytes(file);
        String filename = effectiveFilename(file, declaredExt);
        Warranties warranties = warranties();
        if (QuoteSheetReader.isSheet(filename)) {
            return recognizeSheet(inquiry, items, bytes, filename, supplierId, warranties);
        }
        if (AiPdfSupport.isPdf(extension(filename))) {
            return recognizePdf(inquiry, items, bytes, supplierId, warranties);
        }
        if (AiImageSupport.isDecodable(extension(filename))) {
            return recognizeImage(inquiry, items, bytes, supplierId, warranties);
        }
        throw new BusinessException("AI_QUOTE_FILE_UNSUPPORTED",
                "报价识别目前支持 xls、xlsx、csv 表格与手机拍摄的图片、PDF 报价单（JPG/PNG/PDF）");
    }

    private SupplierQuoteRecognitionDTO recognizeSheet(InquiryOrder inquiry, List<InquiryOrderItem> items,
                                                       byte[] bytes, String filename, Long supplierId,
                                                       Warranties warranties) {
        QuoteSheetReader.Table table = QuoteSheetReader.read(bytes, filename);
        if (table.isEmpty()) {
            return empty(inquiry, CHANNEL_SHEET, "NONE",
                    "表格里没有读到数据行，请确认第一行是表头、下面是报价明细");
        }
        Map<String, Integer> columns = locateColumns(table.header());
        List<String> missing = missingColumns(columns);
        Long mappingTaskId = null;
        if (!missing.isEmpty()) {
            // 别名认不出时只把列名送模型认一次，值仍由 POI 读；模型不可用时按原来的提示走
            mappingTaskId = mapHeaderColumns(inquiry, supplierId, table.header(), columns);
            missing = missingColumns(columns);
        }
        if (!missing.isEmpty()) {
            return empty(inquiry, CHANNEL_SHEET, "HEADER_UNREADABLE",
                    // 不写「改用图片识别」：没有具备视觉能力的模型时那条通道在本端根本不出现
                    "没在表头里找到" + String.join("、", missing) + "列，请把列名改成常见写法后再传一次，也可以先手工填写报价");
        }
        List<Row> rows = new ArrayList<>();
        List<SupplierQuoteRecognitionDTO.Unmatched> rejected = new ArrayList<>();
        int lineNo = 1;
        for (List<String> cells : table.rows()) {
            lineNo++;
            Row row = sheetRow(cells, columns, lineNo);
            if (row == null) {
                continue;
            }
            if (row.productName() == null && row.productCode() == null) {
                rejected.add(unmatched(row.sourceName(), "这一行没有商品名称也没有编码"));
                continue;
            }
            rows.add(row);
        }
        if (rows.isEmpty()) {
            return empty(inquiry, CHANNEL_SHEET, "NONE", rejected.isEmpty()
                    ? "表格里没有可识别的报价行"
                    : "表格里每一行都缺商品名称与编码，先把这两列填上");
        }
        return assemble(inquiry, items, rows, rejected, CHANNEL_SHEET,
                mappingTaskId == null ? "LOCAL" : "HEADER_MAPPED", mappingTaskId, warranties);
    }

    private SupplierQuoteRecognitionDTO recognizeImage(InquiryOrder inquiry, List<InquiryOrderItem> items,
                                                       byte[] bytes, Long supplierId, Warranties warranties) {
        return recognizeVision(inquiry, items, List.of(AiImageSupport.jpegDataUrl(bytes)), supplierId, warranties,
                VisionSource.IMAGE, null);
    }

    /**
     * PDF 与图片共用同一次视觉调用，差别只在页图由服务端渲染：模型收不到 PDF 本体，
     * 「没读出来」也不能让供应商去重拍，所以文案与截断说明单独给
     */
    private SupplierQuoteRecognitionDTO recognizePdf(InquiryOrder inquiry, List<InquiryOrderItem> items,
                                                     byte[] bytes, Long supplierId, Warranties warranties) {
        AiPdfSupport.Pages pages = AiPdfSupport.jpegPages(bytes);
        return recognizeVision(inquiry, items, pages.dataUrls(), supplierId, warranties, VisionSource.PDF,
                pages.truncated() ? "PDF 共 " + pages.totalPages() + " 页，只识别了前 " + pages.readPages()
                        + " 页，其余页请分开上传" : null);
    }

    private SupplierQuoteRecognitionDTO recognizeVision(InquiryOrder inquiry, List<InquiryOrderItem> items,
                                                        List<String> imageDataUrls, Long supplierId,
                                                        Warranties warranties, VisionSource source,
                                                        String truncatedNote) {
        AiCallResult result = aiGateway.call(AiCallRequest.builder()
                .task(AiTaskType.QUOTE_OCR)
                .end(AiEnd.SUPPLIER)
                .bizType(AiBizType.INQUIRY_ORDER)
                .bizId(inquiry.getId())
                .supplierId(supplierId)
                .triggerType(AiTrigger.CLICK.code())
                .payload(payload(inquiry, items))
                .userPrompt(visionPrompt(warranties, source, imageDataUrls.size()))
                .imageDataUrls(imageDataUrls)
                .outputFields(OUTPUT_FIELDS)
                .build());
        if (!result.isSuccess()) {
            // 上游细节留在 ai_task_log 里给管理员看，供应商这边只按码给一句做得到的动作
            AiErrorCode code = result.getErrorCode() == null ? AiErrorCode.UPSTREAM_4XX : result.getErrorCode();
            return empty(inquiry, source.channel(), code.name(), supplierFailureMessage(code));
        }
        List<Row> rows = modelRows(result.listValue("items"));
        List<SupplierQuoteRecognitionDTO.Unmatched> rejected = modelUnmatched(result.listValue("unmatched"),
                source.noun());
        if (rows.isEmpty() && rejected.isEmpty()) {
            return empty(inquiry, source.channel(), "NONE", source.emptyMessage());
        }
        SupplierQuoteRecognitionDTO dto = assemble(inquiry, items, rows, rejected, source.channel(), "READY",
                result.getAiTaskId(), warranties);
        dto.setAiMessage(truncatedNote);
        return dto;
    }

    /**
     * 错误码自带的那句是给管理员的处置指令（「请到系统管理-AI 模型中添加」「检查 AI_CREDENTIAL_KEY」），
     * 供应商照着做不了，反而以为是自己传错了文件。这里按「供应商下一步能做什么」归三档，
     * 码本身仍然原样放在 aiReason 里，管理端按码分组不受影响。
     */
    private static String supplierFailureMessage(AiErrorCode code) {
        return switch (code) {
            case SENSITIVE_BLOCKED, INBOUND_BLOCKED ->
                    "附件里含个人信息，系统没有把它发给模型；请手工填写，或改用不含个人信息的附件再识别";
            case NO_RATIONALE, BAD_JSON, TOKEN_LIMIT, MISSING_INPUT ->
                    "附件内容没能读成报价行，请手工填写，或换一张更清晰的再识别";
            case TIMEOUT, CONN_ERROR, UPSTREAM_5XX, RATE_LIMITED, UPSTREAM_4XX ->
                    "识别请求没有完成，请稍后重试，或先手工填写报价";
            default -> "报价识别暂不可用，请先手工填写报价";
        };
    }

    /**
     * 质保档位随用户消息给而不是写进提示词文件：档位以 warranty_plan 字典为准，
     * 写死一份就会在字典新增一档后把新写法判成认不出
     */
    private String visionPrompt(Warranties warranties, VisionSource source, int pageCount) {
        String base = "请按系统说明识别随消息附上的" + source.promptSubject()
                + (pageCount > 1 ? "（共 " + pageCount + " 页，按页顺序附上）" : "") + "，只输出一个 JSON 对象。";
        return warranties.tiers().isEmpty() ? base : base + "质保档位只允许这些码：" + warranties.tiers() + "。";
    }

    /**
     * 识别范围与提交校验同源：询价明细 ∩ 该供应商已启用的商品绑定
     */
    private List<InquiryOrderItem> quotableItems(Long inquiryId, Long supplierId) {
        List<InquiryOrderItem> inquiryItems = inquiryOrderItemMapper.selectList(
                new LambdaQueryWrapper<InquiryOrderItem>()
                        .eq(InquiryOrderItem::getInquiryId, inquiryId)
                        .orderByAsc(InquiryOrderItem::getId));
        if (inquiryItems.isEmpty()) {
            return List.of();
        }
        List<Long> productIds = inquiryItems.stream()
                .map(InquiryOrderItem::getProductId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (productIds.isEmpty()) {
            return List.of();
        }
        Set<Long> boundProductIds = productSupplierBindingMapper.selectList(
                        new LambdaQueryWrapper<ProductSupplierBinding>()
                                .in(ProductSupplierBinding::getProductId, productIds)
                                .eq(ProductSupplierBinding::getSupplierId, supplierId)
                                .eq(ProductSupplierBinding::getStatus, StatusEnum.CommontStatus.ENABLED.getValue()))
                .stream()
                .map(ProductSupplierBinding::getProductId)
                .collect(Collectors.toSet());
        return inquiryItems.stream()
                .filter(item -> boundProductIds.contains(item.getProductId()))
                .toList();
    }

    private InquiryOrder loadQuotable(Long inquiryId, Long supplierId) {
        InquiryOrder inquiry = inquiryOrderMapper.selectById(inquiryId);
        if (inquiry == null) {
            throw new BusinessException("RESOURCE_NOT_FOUND", "询价单不存在");
        }
        // 识别要 5~30 秒，先把提交一定失败的情形挡在前面，别让供应商等完才发现不能报
        if (inquiry.getDeadline() != null && LocalDateTime.now().isAfter(inquiry.getDeadline())) {
            throw new BusinessException("INQUIRY_CLOSED", "询价已截止，识别出的报价也无法提交");
        }
        QuoteDTO quote = quoteMapper.selectByInquiryAndSupplier(inquiryId, supplierId);
        if (quote != null && !StatusEnum.QuoteStatus.PENDING_QUOTE.getValue().equals(quote.getStatus())) {
            throw new BusinessException("QUOTE_ALREADY_SUBMITTED", "报价已提交，撤回后才能重新识别");
        }
        return inquiry;
    }

    private Map<String, Object> payload(InquiryOrder inquiry, List<InquiryOrderItem> items) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("inquiryKey", inquiry.getInquiryNo() == null
                ? "询价#" + inquiry.getId() : inquiry.getInquiryNo());
        List<Map<String, Object>> rows = new ArrayList<>(items.size());
        for (InquiryOrderItem item : items) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("itemKey", String.valueOf(item.getId()));
            put(row, "productCode", item.getProductCode());
            put(row, "productName", item.getProductName());
            put(row, "specification", item.getSpecification());
            put(row, "unit", item.getUnit());
            rows.add(row);
        }
        payload.put("rows", rows);
        return payload;
    }

    /**
     * 两轮匹配：先把整格等于别名的列定下来，再用包含关系补剩下的列。
     * 一轮做完会让「数量」这类短别名抢走「询价数量」，把真正该认的列挤掉。
     */
    private Map<String, Integer> locateColumns(List<String> header) {
        Map<String, Integer> columns = new LinkedHashMap<>();
        Set<Integer> taken = new LinkedHashSet<>();
        for (String[] aliases : COLUMN_ALIASES) {
            for (int pass = 0; pass < 2 && !columns.containsKey(aliases[0]); pass++) {
                for (int index = 0; index < header.size(); index++) {
                    if (taken.contains(index) || !headerHit(header.get(index), aliases, pass == 0)) {
                        continue;
                    }
                    columns.put(aliases[0], index);
                    taken.add(index);
                    break;
                }
            }
        }
        return columns;
    }

    private boolean headerHit(String cell, String[] aliases, boolean exactOnly) {
        String header = normalize(cell);
        if (header.isEmpty()) {
            return false;
        }
        if ("maxSupplyQuantity".equals(aliases[0]) && isDemandHeader(header)) {
            return false;
        }
        for (int index = 1; index < aliases.length; index++) {
            String alias = normalize(aliases[index]);
            if (exactOnly ? header.equals(alias) : header.contains(alias)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDemandHeader(String header) {
        for (String demand : DEMAND_HEADERS) {
            if (header.contains(normalize(demand))) {
                return true;
            }
        }
        return false;
    }

    /** 缺列提示只列报不了价的项：认不出规格与质保照样能报，缺单价或商品标识才填不进去 */
    private static List<String> missingColumns(Map<String, Integer> columns) {
        List<String> missing = new ArrayList<>(2);
        if (columns.get("unitPrice") == null) {
            missing.add("「单价」");
        }
        if (columns.get("productCode") == null && columns.get("productName") == null) {
            missing.add("「商品编码」或「商品名称」");
        }
        return missing;
    }

    /**
     * 表头对不齐时的兜底认列：只把首行的列名送模型一次，单价与数量的值仍由 POI 本地读，
     * 因此出境内容是 S1 的列名清单而不是报价内容。失败一律返回 null 退回原来的「改列名或手工填写」提示，
     * 表格通道不能因为 AI 关闸或模型不可用就报不了价。
     *
     * @return 认回过列时本次调用的 ai_task_log 行 ID，交提交接口回写采纳；一格都没认回时为 null
     */
    private Long mapHeaderColumns(InquiryOrder inquiry, Long supplierId, List<String> header,
                                  Map<String, Integer> columns) {
        List<String> targets = new ArrayList<>();
        for (String[] aliases : COLUMN_ALIASES) {
            if (!columns.containsKey(aliases[0])) {
                targets.add(aliases[0]);
            }
        }
        List<String> sample = new ArrayList<>();
        for (String cell : header) {
            String raw = text(cell);
            if (raw != null) {
                sample.add(StrUtil.subPre(raw, MAX_HEADER_CHARS));
            }
            if (sample.size() >= MAX_HEADER_CELLS) {
                break;
            }
        }
        if (targets.isEmpty() || sample.isEmpty()) {
            return null;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("headerSample", sample);
        payload.put("targetColumns", targets);
        AiCallResult result = aiGateway.call(AiCallRequest.builder()
                .task(AiTaskType.QUOTE_SHEET_MAPPING)
                .end(AiEnd.SUPPLIER)
                .bizType(AiBizType.INQUIRY_ORDER)
                .bizId(inquiry.getId())
                .supplierId(supplierId)
                .triggerType(AiTrigger.CLICK.code())
                .payload(payload)
                .userPrompt("请按系统说明把这些表头映射到 " + targets + "，只输出 JSON 对象。")
                .outputFields(MAPPING_OUTPUT_FIELDS)
                .build());
        if (!result.isSuccess()) {
            log.info("[报价识别] 表头映射未交付，按本地认列结果继续: inquiryId={}, code={}",
                    inquiry.getId(), result.getErrorCode());
            return null;
        }
        int applied = applyMappings(result.listValue("mappings"), header, columns);
        if (applied == 0) {
            log.info("[报价识别] 模型没认回可用列: inquiryId={}, 候选列={}", inquiry.getId(), targets);
            return null;
        }
        log.info("[报价识别] 表头映射补认 {} 列: inquiryId={}", applied, inquiry.getId());
        return result.getAiTaskId();
    }

    /**
     * 模型的映射只补本地认不出的列，且表头原文必须在首行逐字命中（归一后相等）：
     * 改写过的列名说明模型在猜，按列名猜中的位置去取单价比认不出更糟。
     * 买方需求量那一列即使模型指过来也不接，理由与 {@link #headerHit} 同一处。
     */
    private int applyMappings(Collection<?> nodes, List<String> header, Map<String, Integer> columns) {
        Set<String> known = new LinkedHashSet<>();
        for (String[] aliases : COLUMN_ALIASES) {
            known.add(aliases[0]);
        }
        Set<Integer> taken = new LinkedHashSet<>(columns.values());
        int applied = 0;
        for (Object node : nodes) {
            if (!(node instanceof Map<?, ?> map)) {
                continue;
            }
            String source = text(map.get("sourceHeader"));
            String target = text(map.get("targetColumn"));
            if (source == null || target == null || !known.contains(target) || columns.containsKey(target)) {
                continue;
            }
            String normalized = normalize(source);
            if (normalized.isEmpty() || ("maxSupplyQuantity".equals(target) && isDemandHeader(normalized))) {
                continue;
            }
            for (int index = 0; index < header.size(); index++) {
                if (!taken.contains(index) && normalized.equals(normalize(header.get(index)))) {
                    columns.put(target, index);
                    taken.add(index);
                    applied++;
                    break;
                }
            }
        }
        return applied;
    }

    private Row sheetRow(List<String> cells, Map<String, Integer> columns, int lineNo) {
        String code = textAt(cells, columns.get("productCode"));
        String name = textAt(cells, columns.get("productName"));
        String price = textAt(cells, columns.get("unitPrice"));
        String quantity = textAt(cells, columns.get("maxSupplyQuantity"));
        if (code == null && name == null && price == null && quantity == null) {
            return null;
        }
        // 未匹配行要让供应商看得见是哪一个商品，行号只在这行既没名称也没编码时兜底
        String sourceName = name != null ? name : code != null ? code : "第 " + lineNo + " 行";
        return new Row(null, sourceName, code, name,
                textAt(cells, columns.get("specification")), textAt(cells, columns.get("unit")),
                price, quantity, textAt(cells, columns.get("warranty")),
                textAt(cells, columns.get("remark")));
    }

    private List<Row> modelRows(Collection<?> nodes) {
        List<Row> rows = new ArrayList<>();
        for (Object node : nodes) {
            if (!(node instanceof Map<?, ?> map)) {
                continue;
            }
            String name = text(map.get("productName"));
            String code = text(map.get("productCode"));
            String itemKey = text(map.get("itemKey"));
            if (itemKey == null && name == null && code == null) {
                continue;
            }
            rows.add(new Row(itemKey, name != null ? name : code, code, name,
                    text(map.get("specification")), text(map.get("unit")),
                    text(map.get("unitPrice")), text(map.get("maxSupplyQuantity")),
                    text(map.get("warranty")), text(map.get("remark"))));
        }
        return rows;
    }

    /**
     * 模型写的「为什么对不上」不落出参：供应商端出参不承载模型生成的自由文本，
     * 这里只取它指认的行名，原因一律换成服务端文案
     */
    private List<SupplierQuoteRecognitionDTO.Unmatched> modelUnmatched(Collection<?> nodes, String sourceLabel) {
        List<SupplierQuoteRecognitionDTO.Unmatched> unmatched = new ArrayList<>();
        for (Object node : nodes) {
            if (!(node instanceof Map<?, ?> map)) {
                continue;
            }
            String source = text(map.get("sourceName"));
            if (source != null) {
                unmatched.add(unmatched(source, sourceLabel + "里的这一行没对上本次询价的商品"));
            }
        }
        return unmatched;
    }

    /**
     * 匹配 + 逐字段回查后拼出预填行：附件里每一行要么落到某个询价明细，要么进 unmatched。
     * 静默丢行的话，供应商看到的是「都填上了」，实际少报了几件。
     */
    private SupplierQuoteRecognitionDTO assemble(InquiryOrder inquiry, List<InquiryOrderItem> items,
                                                 List<Row> rows,
                                                 List<SupplierQuoteRecognitionDTO.Unmatched> rejected,
                                                 String channel, String reason, Long aiTaskId,
                                                 Warranties warranties) {
        ItemIndex index = ItemIndex.of(items);
        Map<Long, Row> rowByItem = new LinkedHashMap<>();
        List<SupplierQuoteRecognitionDTO.Unmatched> unmatched = new ArrayList<>(rejected);
        int strayKey = 0;
        for (Row row : rows) {
            if (row.itemKey() != null && index.knownKey(row.itemKey()) == null) {
                // 模型自己编的明细编号不能用，退回按名称匹配；匹配不上就进 unmatched
                strayKey++;
            }
            Long itemId = index.match(row);
            if (itemId == null) {
                unmatched.add(unmatched(row.sourceName(), "询价明细里没有这件商品"));
                continue;
            }
            if (rowByItem.putIfAbsent(itemId, row) != null) {
                unmatched.add(unmatched(row.sourceName(), "与上面某一行指向同一件商品，只填了先出现的那行"));
            }
        }
        if (strayKey > 0) {
            log.warn("[报价识别] 模型给出的明细编号不在本次询价内: inquiryId={}, 条数={}", inquiry.getId(), strayKey);
        }
        List<SupplierQuoteRecognitionDTO.Suggestion> suggestions = new ArrayList<>();
        for (InquiryOrderItem item : items) {
            Row row = rowByItem.get(item.getId());
            if (row != null) {
                suggestions.add(suggestion(item, row, warranties));
            }
        }
        log.info("[报价识别] channel={} inquiryId={} 预填 {} 行, 未匹配 {} 行",
                channel, inquiry.getId(), suggestions.size(), unmatched.size());
        return SupplierQuoteRecognitionDTO.builder()
                .inquiryId(inquiry.getId())
                .channel(channel)
                .aiReason(reason)
                // 一件值都没预填上时不把这次调用带进提交：否则「上传了附件但没填出任何东西」
                // 也会被记成已采纳，采纳率就退化成附件上传率
                .aiTaskId(anyPrefilled(suggestions) ? aiTaskId : null)
                .items(suggestions)
                .unmatched(unmatched)
                .build();
    }

    /** remark 与 note 只是回显，不算预填——供应商提交时不带它们 */
    private static boolean anyPrefilled(List<SupplierQuoteRecognitionDTO.Suggestion> suggestions) {
        for (SupplierQuoteRecognitionDTO.Suggestion suggestion : suggestions) {
            if (suggestion.getUnitPrice() != null || suggestion.getMaxSupplyQuantity() != null
                    || suggestion.getWarranty() != null) {
                return true;
            }
        }
        return false;
    }

    private SupplierQuoteRecognitionDTO.Suggestion suggestion(InquiryOrderItem item, Row row,
                                                              Warranties warranties) {
        List<String> notes = new ArrayList<>(3);
        BigDecimal price = decimal(row.unitPriceText());
        if (row.unitPriceText() != null && price == null) {
            notes.add("单价「" + StrUtil.subPre(row.unitPriceText(), 20) + "」读不成数字，请手工填写");
        } else if (price != null && price.compareTo(BigDecimal.ZERO) <= 0) {
            notes.add("识别到的单价不是正数，请手工填写");
            price = null;
        } else if (price != null && price.compareTo(MAX_PRICE) > 0) {
            notes.add("单价超出可填上限，请手工填写");
            price = null;
        }
        // 附件里的单价常是公式结果（8.57142857），超过列口径的位数填进输入框就提交不了，
        // 先按落库口径收敛并说明改成了多少；尾数只是补零的不算改动，不要凭空多一句提示
        if (price != null && price.stripTrailingZeros().scale() > DecimalScale.PRICE) {
            BigDecimal scaled = DecimalScale.price(price);
            notes.add("单价按可填位数取整为 " + scaled.toPlainString());
            price = scaled;
        }
        BigDecimal quantity = decimal(row.supplyQuantityText());
        if (quantity != null && quantity.stripTrailingZeros().scale() > DecimalScale.QUANTITY) {
            BigDecimal scaled = DecimalScale.quantity(quantity);
            notes.add("可供量按可填位数取整为 " + scaled.toPlainString());
            quantity = scaled;
        }
        if (quantity != null && quantity.compareTo(MIN_QUANTITY) < 0) {
            notes.add("识别到的可供量小于 0.01，请手工填写");
            quantity = null;
        }
        String warranty = null;
        if (row.warrantyText() != null) {
            warranty = warrantyCode(warranties, row.warrantyText());
            if (warranty == null) {
                notes.add("质保「" + StrUtil.subPre(row.warrantyText(), 20) + "」不在选项里，请手工选择");
            }
        }
        String remark = StrUtil.isBlank(row.remark()) ? null : StrUtil.subPre(row.remark().trim(), MAX_REMARK_CHARS);
        return SupplierQuoteRecognitionDTO.Suggestion.builder()
                .inquiryItemId(item.getId())
                .productId(item.getProductId())
                .productCode(item.getProductCode())
                .productName(item.getProductName())
                .specification(item.getSpecification())
                .unit(item.getUnit())
                .unitPrice(price)
                .maxSupplyQuantity(quantity)
                .warranty(warranty)
                .remark(remark)
                .note(notes.isEmpty() ? null : String.join("；", notes))
                .build();
    }

    /**
     * 质保档位取自字典而不是写死七项：写死之后字典新增一档就会把新写法判成认不出
     */
    private Warranties warranties() {
        Map<String, String> aliases = new LinkedHashMap<>();
        Map<String, String> days = new LinkedHashMap<>();
        List<String> tiers = new ArrayList<>();
        List<DictItemDTO> items;
        try {
            items = dictService.getItems(WARRANTY_DICT);
        } catch (Exception e) {
            log.warn("[报价识别] 质保字典读不到，本次不预填质保列: {}", e.getMessage());
            return new Warranties(aliases, days, "");
        }
        for (DictItemDTO item : items) {
            if (item == null || StrUtil.isBlank(item.getItemValue())) {
                continue;
            }
            String code = item.getItemValue().trim();
            String label = StrUtil.blankToDefault(item.getItemLabel(), code);
            aliases.putIfAbsent(normalize(code), code);
            aliases.putIfAbsent(normalize(item.getItemCode()), code);
            aliases.putIfAbsent(normalize(label), code);
            Matcher day = DAYS_CODE.matcher(normalize(code));
            if (day.matches()) {
                days.putIfAbsent(day.group(1), code);
            }
            tiers.add(code + "（" + label + "）");
        }
        return new Warranties(aliases, days, String.join("、", tiers));
    }

    /** 先按别名表精确命中，再退到「30天」这类纯天数写法 */
    private static String warrantyCode(Warranties warranties, String raw) {
        String normalized = normalize(raw);
        String hit = warranties.aliases().get(normalized);
        if (hit != null) {
            return hit;
        }
        Matcher plain = PLAIN_DAYS.matcher(normalized);
        return plain.matches() ? warranties.days().get(plain.group(1)) : null;
    }

    private SupplierQuoteRecognitionDTO empty(InquiryOrder inquiry, String channel, String reason, String message) {
        return SupplierQuoteRecognitionDTO.builder()
                .inquiryId(inquiry.getId())
                .channel(channel)
                .aiReason(reason)
                .aiMessage(message)
                .items(List.of())
                .unmatched(List.of())
                .build();
    }

    private byte[] readBytes(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("AI_QUOTE_FILE_EMPTY", "请先选择报价附件");
        }
        if (file.getSize() > MAX_SHEET_BYTES) {
            throw new BusinessException("AI_QUOTE_FILE_TOO_LARGE", "报价附件不能超过 8MB");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new BusinessException("AI_QUOTE_FILE_UNREADABLE", "报价附件读不出来，请重新选择文件");
        }
    }

    private static String textAt(List<String> cells, Integer index) {
        if (index == null || index >= cells.size()) {
            return null;
        }
        return text(cells.get(index));
    }

    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        String raw = String.valueOf(value).trim();
        return raw.isEmpty() ? null : raw;
    }

    /**
     * 金额文本先切掉计价单位再剔符号：「1.20元/斤」是 1.20，「面议」不是，
     * 剔不成数字就按没识别到处理，不能填 0 冒充供应商报过的价
     */
    private static BigDecimal decimal(String raw) {
        String text = text(raw);
        if (text == null) {
            return null;
        }
        int unit = text.indexOf('/');
        String cleaned = (unit > 0 ? text.substring(0, unit) : text).replaceAll("[,，\\s￥¥$元]", "");
        if (cleaned.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(cleaned);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 归一到可比对形态：全角折半角，只留数字、字母与汉字。
     * 表头「规格型号」、附件里的「土豆 500g」与询价侧的「土豆500G」要落到同一个键上
     */
    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            if (c >= 0xFF01 && c <= 0xFF5E) {
                c = (char) (c - 0xFEE0);
            }
            if (Character.isLetterOrDigit(c)) {
                out.append(Character.toLowerCase(c));
            }
        }
        return out.toString();
    }

    private static String extension(String filename) {
        return StrUtil.subAfter(StrUtil.nullToEmpty(filename), ".", true).toLowerCase(Locale.ROOT);
    }

    /**
     * 通道判定用的文件名：H5 传的是 blob 地址、原始名没有扩展名，小程序偶尔把临时文件改成无扩展的散列名。
     * 依次用「上传的原始名 → 前端声明的扩展名 → Content-Type」补，补错也只是走错解析器，
     * 既不会把表格内容当图片发出去，也不会把图片交给 POI。
     */
    private static String effectiveFilename(MultipartFile file, String declaredExt) {
        String name = StrUtil.nullToEmpty(file.getOriginalFilename());
        if (StrUtil.isNotBlank(extension(name))) {
            return name;
        }
        String ext = extension("x." + StrUtil.nullToEmpty(declaredExt));
        if (ext.isEmpty()) {
            ext = mimeExtension(file.getContentType());
        }
        return ext.isEmpty() ? name : "attachment." + ext;
    }

    private static String mimeExtension(String contentType) {
        String type = StrUtil.nullToEmpty(contentType).toLowerCase(Locale.ROOT);
        if (type.contains("spreadsheet")) {
            return "xlsx";
        }
        if (type.contains("ms-excel")) {
            return "xls";
        }
        if (type.contains("csv")) {
            return "csv";
        }
        if (type.contains("png")) {
            return "png";
        }
        if (type.contains("jpeg") || type.contains("jpg")) {
            return "jpg";
        }
        if (type.contains("pdf")) {
            return "pdf";
        }
        return "";
    }

    private static SupplierQuoteRecognitionDTO.Unmatched unmatched(String sourceName, String reason) {
        return SupplierQuoteRecognitionDTO.Unmatched.builder()
                .sourceName(StrUtil.subPre(sourceName, 100))
                .reason(reason)
                .build();
    }

    private static void put(Map<String, Object> row, String key, String value) {
        if (StrUtil.isNotBlank(value)) {
            row.put(key, value.trim());
        }
    }

    /** 一条附件行的中间形态：数值先留原文本，越界与读不成数字都要能回显原文 */
    private record Row(String itemKey, String sourceName, String productCode, String productName,
                       String specification, String unit, String unitPriceText, String supplyQuantityText,
                       String warrantyText, String remark) {
    }

    /**
     * 视觉通道的两种来源：一次调用完全相同，但供应商看到的说法不能一样——
     * 对 PDF 说「重拍」既没有对象也指错了路
     */
    private record VisionSource(String channel, String promptSubject, String noun, String emptyMessage) {

        private static final VisionSource IMAGE = new VisionSource(CHANNEL_IMAGE, "报价图片", "图片",
                "图片里没读出报价行，请拍近一点、让表格文字清楚后再传");

        private static final VisionSource PDF = new VisionSource(CHANNEL_PDF, "报价 PDF 的页图", "PDF 页面",
                "PDF 页面里没读出报价行，请确认页面是可读的表格后再传");
    }

    /** 别名表用来判附件写的是哪一档，天数表兜「30天」这类写法，档位串用来说给模型听 */
    private record Warranties(Map<String, String> aliases, Map<String, String> days, String tiers) {
    }

    /**
     * 询价明细的反向索引：编码唯一命中最可信；同名不同规格的行要靠名称+规格那一档分开，
     * 只按名称命中多行时不算匹配，宁可让供应商手填也不要填错商品
     */
    private record ItemIndex(Map<String, Long> byCode, Map<String, List<Long>> byName,
                             Map<String, Long> byNameSpec, Map<String, Long> byKey) {

        static ItemIndex of(List<InquiryOrderItem> items) {
            Map<String, Long> byCode = new LinkedHashMap<>();
            Map<String, List<Long>> byName = new LinkedHashMap<>();
            Map<String, Long> byNameSpec = new LinkedHashMap<>();
            Map<String, Long> byKey = new LinkedHashMap<>();
            for (InquiryOrderItem item : items) {
                byKey.put(String.valueOf(item.getId()), item.getId());
                String code = normalize(item.getProductCode());
                if (!code.isEmpty()) {
                    byCode.putIfAbsent(code, item.getId());
                }
                String name = normalize(item.getProductName());
                if (name.isEmpty()) {
                    continue;
                }
                byName.computeIfAbsent(name, key -> new ArrayList<>()).add(item.getId());
                byNameSpec.putIfAbsent(name + normalize(item.getSpecification()), item.getId());
            }
            return new ItemIndex(byCode, byName, byNameSpec, byKey);
        }

        Long match(Row row) {
            Long byKey = knownKey(row.itemKey());
            if (byKey != null) {
                return byKey;
            }
            String code = normalize(row.productCode());
            if (!code.isEmpty()) {
                Long hit = byCode.get(code);
                if (hit != null) {
                    return hit;
                }
            }
            String name = normalize(row.productName());
            if (name.isEmpty()) {
                return null;
            }
            List<Long> sameName = byName.get(name);
            if (sameName != null && sameName.size() == 1) {
                return sameName.get(0);
            }
            return sameName == null ? null : byNameSpec.get(name + normalize(row.specification()));
        }

        Long knownKey(String itemKey) {
            String key = text(itemKey);
            return key == null ? null : byKey.get(key);
        }
    }
}
