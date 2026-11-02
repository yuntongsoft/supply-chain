package com.supplychain.module.dashboard.service.impl;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.dashboard.dto.*;
import com.supplychain.module.inquiry.entity.InquiryOrder;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseRequest;
import com.supplychain.module.dashboard.mapper.DashboardMapper;
import com.supplychain.module.dashboard.service.DashboardService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 首页看板 Service 实现
 * 提供首页统计卡片、待处理事项、趋势数据、分类统计等功能
 *
 * @author supply-chain
 * @since 2026-06-02
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DashboardServiceImpl implements DashboardService {

    /** 看板统计查询 Mapper */
    private final DashboardMapper dashboardMapper;

    // 常量定义 - 避免魔法数字
    /** 待处理事项中待审核要货单的最大返回条数 */
    private static final int PENDING_REQUEST_LIMIT = 3;
    /** 待处理事项中询价单的最大返回条数 */
    private static final int INQUIRING_ORDER_LIMIT = 2;
    /** 待处理事项中待履约采购单的最大返回条数 */
    private static final int PENDING_ORDER_LIMIT = 2;
    /** 采购趋势统计的天数（近 7 天） */
    private static final int TREND_DAYS = 7;

    // 日期格式化器 - 线程安全且可复用
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("MM-dd");
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** 商品分类图表配色（按顺序循环取用，十六进制色值） */
    private static final String[] CATEGORY_COLORS = {"#1a365d", "#2c5282", "#3a6da0", "#5a8dc0", "#7ab0e0", "#9ac5f0"};

    /**
     * 获取首页看板统计数据，汇总统计卡片、待处理事项、采购趋势和商品分类四部分
     * 任一部分查询异常时整体降级为空数据结构，保证首页仍可正常展示
     *
     * @return 首页看板统计数据
     */
    @Override
    public DashboardDTO getStatistics() {
        log.info("开始获取首页看板统计数据");
        try {
            DashboardDTO dto = DashboardDTO.builder()
                    .cards(buildStatCards())
                    .pendingList(buildPendingList())
                    .trendData(buildTrendData())
                    .categoryData(buildCategoryData())
                    .build();
            return dto;
        } catch (Exception e) {
            log.error("获取首页看板统计数据失败，返回空数据", e);
            return buildEmptyDashboardDTO();
        }
    }

    /**
     * 构建空数据的 DTO（降级处理）
     * 当数据查询失败时，返回空数据结构，避免前端页面报错
     *
     * @return 空的首页看板 DTO
     */
    private DashboardDTO buildEmptyDashboardDTO() {
        return DashboardDTO.builder()
                .cards(new ArrayList<>())
                .pendingList(new ArrayList<>())
                .trendData(DashboardTrendDataDTO.builder()
                        .dates(new ArrayList<>())
                        .amounts(new ArrayList<>())
                        .quantities(new ArrayList<>())
                        .build())
                .categoryData(new ArrayList<>())
                .build();
    }

    /**
     * 构建统计卡片数据
     * 查询各业务模块的待处理单据数量，包括：
     * - 待审核要货单
     * - 询价中单据
     * - 待履约采购单
     * - 异常单据
     *
     * @return 统计卡片列表，查询失败时返回默认卡片
     */
    private List<DashboardStatCardDTO> buildStatCards() {
        log.info("开始构建统计卡片数据");
        List<DashboardStatCardDTO> cards = new ArrayList<>();

        try {
            // 1. 待审核要货单（状态：0-待审核）
            Long pendingReview = dashboardMapper.countPendingRequests(
                    StatusEnum.AuditStatus.PENDING_AUDIT.getValue());
            log.info("待审核要货单数量: {}", pendingReview);
            cards.add(createStatCard("待审核要货单", pendingReview.intValue(), "#2c5282",
                    pendingReview > 0 ? "较昨日+" + pendingReview : "与昨日持平"));

            // 2. 询价中（状态：0-待报价，1-已报价）
            List<String> inquiringStatuses = Arrays.asList(
                    StatusEnum.InquiryStatus.PENDING_QUOTE.getValue(),
                    StatusEnum.InquiryStatus.QUOTED.getValue());
            Long inquiring = dashboardMapper.countInquiringOrders(inquiringStatuses);
            log.info("询价中单据数量: {}", inquiring);
            cards.add(createStatCard("询价中", inquiring.intValue(), "#2b6cb0", "今日新增" + inquiring));

            // 3. 待履约采购单（状态：0-待配送，1-待配货，2-配货完成，3-已发货，4-门店待收货）
            List<String> fulfillmentStatuses = Arrays.asList(
                    StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue(),
                    StatusEnum.PurchaseOrderStatus.PICKING.getValue(),
                    StatusEnum.PurchaseOrderStatus.PICKED.getValue(),
                    StatusEnum.PurchaseOrderStatus.SHIPPED.getValue(),
                    StatusEnum.PurchaseOrderStatus.STORE_PENDING_RECEIVE.getValue());
            Long pendingFulfillment = dashboardMapper.countOrdersByStatuses(fulfillmentStatuses);
            log.info("待履约采购单数量: {}", pendingFulfillment);
            String fulfillmentFooter = pendingFulfillment > 0 ?
                    String.format("待配送、待配货等共%d单", pendingFulfillment) : "暂无待履约订单";
            cards.add(createStatCard("待履约采购单", pendingFulfillment.intValue(), "#3a6da0", fulfillmentFooter));

            // 4. 异常单据（状态：6-履约异常）
            Long abnormal = dashboardMapper.countOrdersByStatuses(
                    Collections.singletonList(StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue()));
            log.info("异常单据数量: {}", abnormal);
            cards.add(createStatCard("异常单据", abnormal.intValue(), "#e53e3e",
                    abnormal > 0 ? "需及时处理" : "无异常单据"));

        } catch (Exception e) {
            log.error("构建统计卡片数据失败", e);
            // 返回默认卡片保证页面不报错
            cards.add(createStatCard("待审核要货单", 0, "#2c5282", "数据加载失败"));
            cards.add(createStatCard("询价中", 0, "#2b6cb0", "数据加载失败"));
            cards.add(createStatCard("待履约采购单", 0, "#3a6da0", "数据加载失败"));
            cards.add(createStatCard("异常单据", 0, "#e53e3e", "数据加载失败"));
        }

        log.info("统计卡片数据构建完成，共 {} 个卡片", cards.size());
        return cards;
    }

    /**
     * 创建统计卡片 DTO
     *
     * @param label  卡片标签（如“待审核要货单”）
     * @param value  卡片数值
     * @param color  卡片颜色（十六进制格式，如 #2c5282）
     * @param footer 卡片底部提示文本
     * @return 统计卡片 DTO
     */
    private DashboardStatCardDTO createStatCard(String label, int value, String color, String footer) {
        return DashboardStatCardDTO.builder()
                .label(label)
                .value(value)
                .color(color)
                .footer(footer)
                .build();
    }

    /**
     * 构建待处理事项列表
     * 查询最近需要处理的要货单、询价单、采购单等
     * 限制返回数量：要货单最多3条，询价单最多2条，采购单最多2条
     *
     * @return 待处理事项列表，查询失败时返回空列表
     */
    private List<DashboardPendingItemDTO> buildPendingList() {
        log.info("开始构建待处理事项列表");
        List<DashboardPendingItemDTO> pendingList = new ArrayList<>();

        try {
            // 1. 待审核的要货单，最多取3条
            List<PurchaseRequest> pendingRequests = dashboardMapper.listPendingRequests(
                    StatusEnum.AuditStatus.PENDING_AUDIT.getValue(), PENDING_REQUEST_LIMIT);
            log.info("查询到待审核要货单数量: {}", pendingRequests.size());
            for (PurchaseRequest pr : pendingRequests) {
                String createTime = pr.getCreateTime() != null ?
                        pr.getCreateTime().format(DATE_TIME_FORMATTER) : "";

                pendingList.add(DashboardPendingItemDTO.builder()
                        .businessId(pr.getId())
                        .businessType("purchase_request")
                        .type("要货审核")
                        .code(pr.getRequestNo())
                        .content(pr.getStoreName()+" - "+StatusEnum.AuditStatus.getLabel(pr.getStatus()) )
                        .time(createTime)
                        .status(StatusEnum.AuditStatus.getLabel(pr.getStatus()))
                        .build());
            }


            // 2. 报价中的询价单，最多取2条
            List<String> inquiringStatuses = Arrays.asList(
                    StatusEnum.InquiryStatus.PENDING_QUOTE.getValue(),
                    StatusEnum.InquiryStatus.QUOTED.getValue());
            List<InquiryOrder> pendingInquiries = dashboardMapper.listInquiringOrders(inquiringStatuses, INQUIRING_ORDER_LIMIT);
            log.info("查询到报价中询价单数量: {}", pendingInquiries.size());
            for (InquiryOrder iq : pendingInquiries) {
                String createTime = iq.getCreateTime() != null ?
                        iq.getCreateTime().format(DATE_TIME_FORMATTER) : "";

                pendingList.add(DashboardPendingItemDTO.builder()
                        .businessId(iq.getId())
                        .businessType("inquiry_order")
                        .type("询价管理")
                        .code(iq.getInquiryNo())
                        .content("供应商询价"+" - "+StatusEnum.InquiryStatus.getLabel(iq.getStatus()) )
                        .time(createTime)
                        .status(StatusEnum.InquiryStatus.getLabel(iq.getStatus()))
                        .build());
            }

            // 3. 待履约的采购单，最多取2条
            List<String> fulfillmentStatuses = Arrays.asList(
                    StatusEnum.PurchaseOrderStatus.PENDING_DELIVERY.getValue(),
                    StatusEnum.PurchaseOrderStatus.PICKING.getValue(),
                    StatusEnum.PurchaseOrderStatus.PICKED.getValue());
            List<PurchaseOrder> pendingOrders = dashboardMapper.listPendingFulfillmentOrders(fulfillmentStatuses, PENDING_ORDER_LIMIT);
            log.info("查询到待履约采购单数量: {}", pendingOrders.size());
            for (PurchaseOrder po : pendingOrders) {
                String statusLabel = StatusEnum.PurchaseOrderStatus.getLabel(po.getStatus());
                String createTime = po.getCreateTime() != null ?
                        po.getCreateTime().format(DATE_TIME_FORMATTER) : "";

                pendingList.add(DashboardPendingItemDTO.builder()
                        .businessId(po.getId())
                        .businessType("purchase_order")
                        .type("采购履约")
                        .code(po.getOrderNo())
                        .content(po.getSupplierName() + " - " + statusLabel)
                        .time(createTime)
                        .status(statusLabel)
                        .build());
            }

        } catch (Exception e) {
            log.error("构建待处理事项列表失败", e);
        }

        log.info("待处理事项列表构建完成，共 {} 条事项", pendingList.size());
        return pendingList;
    }

    /**
     * 构建近7天采购趋势数据
     * 统计最近7天的采购金额和数量趋势
     * 使用 XML Mapper 一次性查询所有数据，避免循环查询
     *
     * @return 趋势数据 DTO，包含日期、金额、数量三个数组
     */
    private DashboardTrendDataDTO buildTrendData() {
        log.info("开始构建近{}天采购趋势数据", TREND_DAYS);

        try {
            // 生成近7天的日期列表
            List<String> dates = generateDateRange(TREND_DAYS);

            // 初始化数据，使用 Long 避免金额溢出风险
            Map<String, Long> amountMap = new LinkedHashMap<>();
            Map<String, Integer> quantityMap = new LinkedHashMap<>();
            for (String date : dates) {
                amountMap.put(date, 0L);
                quantityMap.put(date, 0);
            }

            // 一次性查询近7天的统计数据
            List<Map<String, Object>> trendData = dashboardMapper.getTrendDataLast7Days();
            log.info("查询到近{}天有数据的日期数量: {}", TREND_DAYS, trendData.size());

            // 填充实际数据
            for (Map<String, Object> data : trendData) {
                String date = (String) data.get("date");
                if (date != null && amountMap.containsKey(date)) {
                    // SUM 结果的 Java 类型随驱动和精度变化，先取 Number 再转 long
                    Number amountNum = (Number) data.get("amount");
                    Long amount = amountNum != null ? amountNum.longValue() : 0L;

                    Number quantityNum = (Number) data.get("quantity");
                    Integer quantity = quantityNum != null ? quantityNum.intValue() : 0;

                    amountMap.put(date, amount);
                    quantityMap.put(date, quantity);
                    log.debug("日期: {}, 采购单数量: {}, 总金额: {}", date, quantity, amount);
                }
            }

            // 按日期顺序提取数据
            List<Integer> amounts = new ArrayList<>();
            List<Integer> quantities = new ArrayList<>();
            for (String date : dates) {
                amounts.add(amountMap.get(date).intValue());
                quantities.add(quantityMap.get(date));
            }

            log.info("近{}天采购趋势数据构建完成，金额范围: {} - {}, 数量范围: {} - {}",
                    TREND_DAYS,
                    amounts.stream().min(Integer::compareTo).orElse(0),
                    amounts.stream().max(Integer::compareTo).orElse(0),
                    quantities.stream().min(Integer::compareTo).orElse(0),
                    quantities.stream().max(Integer::compareTo).orElse(0));

            return DashboardTrendDataDTO.builder()
                    .dates(dates)
                    .amounts(amounts)
                    .quantities(quantities)
                    .build();

        } catch (Exception e) {
            log.error("构建采购趋势数据失败", e);
            return DashboardTrendDataDTO.builder()
                    .dates(new ArrayList<>())
                    .amounts(new ArrayList<>())
                    .quantities(new ArrayList<>())
                    .build();
        }
    }

    /**
     * 生成日期范围列表
     * 从今天往前推指定天数，生成格式化后的日期字符串列表
     *
     * @param days 天数（如 7 表示近7天）
     * @return 日期字符串列表，格式为 MM-dd
     */
    private List<String> generateDateRange(int days) {
        List<String> dates = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (int i = days - 1; i >= 0; i--) {
            dates.add(today.minusDays(i).format(DATE_FORMATTER));
        }
        return dates;
    }

    /**
     * 构建商品分类统计数据
     * 统计各分类下的商品数量
     * 统计查询走 XML Mapper 的 JOIN，避免逐单查询
     *
     * @return 商品分类统计列表，查询失败时返回空列表
     */
    private List<DashboardCategoryItemDTO> buildCategoryData() {
        log.info("开始构建商品分类统计数据");
        List<DashboardCategoryItemDTO> categoryData = new ArrayList<>();

        try {
            // 一次性查询所有分类及商品数量
            List<Map<String, Object>> categoryStats = dashboardMapper.getCategoryStatistics();
            if (categoryStats.isEmpty()) {
                log.warn("没有找到任何商品分类数据，返回空列表");
                return categoryData;
            }

            // 为不同分类分配颜色
            int idx = 0;
            for (Map<String, Object> stat : categoryStats) {
                String name = (String) stat.get("categoryName");
                Number count = (Number) stat.get("productCount");

                if (name != null && count != null) {
                    categoryData.add(createCategoryItem(
                            name,
                            count.intValue(),
                            CATEGORY_COLORS[idx % CATEGORY_COLORS.length])
                    );
                    idx++;
                }
            }

        } catch (Exception e) {
            log.error("构建商品分类统计数据失败", e);
        }
        return categoryData;
    }

    /**
     * 创建商品分类统计项 DTO
     *
     * @param name  分类名称
     * @param value 商品数量
     * @param color 图表颜色（十六进制格式，如 #1a365d）
     * @return 商品分类统计项 DTO
     */
    private DashboardCategoryItemDTO createCategoryItem(String name, int value, String color) {
        return DashboardCategoryItemDTO.builder()
                .name(name)
                .value(value)
                .itemStyle(DashboardCategoryItemDTO.CategoryItemStyleDTO.builder()
                        .color(color)
                        .build())
                .build();
    }
}