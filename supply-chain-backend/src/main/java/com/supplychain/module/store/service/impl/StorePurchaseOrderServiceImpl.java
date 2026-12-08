package com.supplychain.module.store.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.enums.StatusEnum;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.store.dto.StorePurchaseOrderDTO;
import com.supplychain.module.store.dto.StorePurchaseOrderStatisticsDTO;
import com.supplychain.module.purchase.entity.PurchaseOrder;
import com.supplychain.module.purchase.entity.PurchaseOrderFulfillment;
import com.supplychain.module.purchase.entity.PurchaseOrderItem;
import com.supplychain.module.purchase.mapper.PurchaseOrderFulfillmentMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderItemMapper;
import com.supplychain.module.purchase.mapper.PurchaseOrderMapper;
import com.supplychain.module.store.entity.ReceivingRecord;
import com.supplychain.module.store.mapper.ReceivingRecordMapper;
import com.supplychain.module.store.service.StorePurchaseOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 门店采购单 Service 实现
 *
 * @author supply-chain
 * @since 2026-06-19
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StorePurchaseOrderServiceImpl implements StorePurchaseOrderService {

    /** 采购单 Mapper，含门店采购单联表分页与统计的自定义 SQL */
    private final PurchaseOrderMapper purchaseOrderMapper;
    /** 采购单明细 Mapper，按订单与门店读取明细 */
    private final PurchaseOrderItemMapper purchaseOrderItemMapper;
    /** 履约记录 Mapper，回填配货/发货节点时间与门店物流信息 */
    private final PurchaseOrderFulfillmentMapper purchaseOrderFulfillmentMapper;
    /** 收货记录 Mapper，回填门店收货时间 */
    private final ReceivingRecordMapper receivingRecordMapper;

    /**
     * 分页查询指定门店的采购单，先查总数再按偏移量联表取明细，
     * 并补充商品摘要、明细条数与门店维度的显示状态。
     *
     * @param storeId 门店 ID
     * @param param 分页参数
     * @param status 采购单状态过滤，为空时不过滤
     * @param keyword 采购单号或商品名称等模糊关键词
     * @return 门店采购单分页结果
     */
    @Override
    public PageResult<StorePurchaseOrderDTO> getOrderList(Long storeId, PageParam param, String status, String keyword) {
        log.info("[门店采购单列表] 查询门店ID: {}, 页码: {}, 每页数量: {}, 状态: {}, 关键词: {}", 
                storeId, param.getPageNum(), param.getPageSize(), status, keyword);
        
        // 先查询总数（去重后）
        long total = purchaseOrderMapper.selectStoreOrderCount(storeId, status, keyword);
        
        if (total == 0) {
            return PageResult.of(new ArrayList<>(), 0L, param.getPageNum(), param.getPageSize());
        }
        
        // 计算偏移量（手动分页）
        long offset = (param.getPageNum() - 1) * param.getPageSize();
        
        // 使用XML Mapper联表查询，一次性获取采购单和明细（不使用Page对象，避免MyBatis-Plus分页插件干扰）
        List<StorePurchaseOrderDTO> records = purchaseOrderMapper.selectStoreOrderPage(
                storeId, offset, param.getPageSize(), status, keyword);
        
        if (records.isEmpty()) {
            return PageResult.of(new ArrayList<>(), total, param.getPageNum(), param.getPageSize());
        }
        
        List<StorePurchaseOrderDTO> dtoList = records.stream()
            .peek(this::processOrderDTO)
            .collect(Collectors.toList());
        
        return PageResult.of(dtoList, total, param.getPageNum(), param.getPageSize());
    }

    /**
     * 查询采购单详情，通过明细中的门店归属校验访问权限，仅返回该门店自己的明细
     *
     * @param orderId 采购单 ID
     * @param storeId 当前门店 ID
     * @return 采购单详情，含明细列表
     */
    @Override
    public StorePurchaseOrderDTO getOrderDetail(Long orderId, Long storeId) {
        log.info("[采购单详情] 查询订单ID: {}, 门店ID: {}", orderId, storeId);
        
        PurchaseOrder order = purchaseOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
        }
        // 列表 SQL 已排除未生效与已终止的单据，详情按同口径处理，否则知道单号就能读出总部还没批的采购内容
        if (StatusEnum.PurchaseOrderStatus.isInactive(order.getStatus())) {
            throw new BusinessException("ORDER_NOT_FOUND", "采购单不存在");
        }
        
        // 查询该门店的采购单明细（权限校验）
        List<PurchaseOrderItem> items = purchaseOrderItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getOrderId, orderId)
                        .eq(PurchaseOrderItem::getStoreId, storeId));
        
        if (items.isEmpty()) {
            throw new BusinessException("NO_PERMISSION", "无权查看此采购单");
        }
        
        // 转换为DTO
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        StorePurchaseOrderDTO dto = new StorePurchaseOrderDTO();
        dto.setId(order.getId());
        dto.setOrderNo(order.getOrderNo());
        dto.setSupplierId(order.getSupplierId());
        dto.setSupplierName(order.getSupplierName());
        dto.setTotalAmount(order.getTotalAmount());
        dto.setStatus(order.getStatus()); // 只返回status编码值
        dto.setCreateTime(order.getCreateTime() != null ? 
                order.getCreateTime().format(formatter) : "");
        dto.setUpdateTime(order.getUpdateTime() != null ?
                order.getUpdateTime().format(formatter) : "");
        dto.setDeliveryMode(order.getDeliveryMode());
        dto.setRemark(order.getRemark());

        // 回填配货/发货节点与本门店物流、收货时间
        List<PurchaseOrderFulfillment> fulfillments = purchaseOrderFulfillmentMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderFulfillment>()
                        .eq(PurchaseOrderFulfillment::getOrderId, orderId));
        LocalDateTime pickTime = fulfillments.stream()
                .filter(f -> StatusEnum.StageStatus.PICKED.getValue().equals(f.getStage()))
                .map(f -> f.getCreateTime() != null ? f.getCreateTime() : f.getUpdateTime())
                .filter(Objects::nonNull)
                .max(LocalDateTime::compareTo)
                .orElse(null);
        PurchaseOrderFulfillment shipped = fulfillments.stream()
                .filter(f -> StatusEnum.StageStatus.SHIPPED.getValue().equals(f.getStage()))
                .filter(f -> Objects.equals(f.getStoreId(), storeId))
                .findFirst()
                .orElse(null);
        LocalDateTime shipTime = shipped == null ? null
                : (shipped.getDeliveryTime() != null ? shipped.getDeliveryTime() : shipped.getCreateTime());
        if (shipped != null) {
            dto.setLogisticsNo(shipped.getTrackingNo());
            dto.setLogisticsCompany(shipped.getCourierCompany());
        }
        LocalDateTime receiveTime = receivingRecordMapper.selectList(
                        new LambdaQueryWrapper<ReceivingRecord>()
                                .eq(ReceivingRecord::getOrderId, orderId)
                                .eq(ReceivingRecord::getStoreId, storeId))
                .stream()
                .map(ReceivingRecord::getReceivingTime)
                .filter(Objects::nonNull)
                .max(LocalDateTime::compareTo)
                .orElse(null);
        dto.setPickTime(pickTime != null ? pickTime.format(formatter) : "");
        dto.setShipTime(shipTime != null ? shipTime.format(formatter) : "");
        dto.setReceiveTime(receiveTime != null ? receiveTime.format(formatter) : "");
        
        // 转换明细
        List<StorePurchaseOrderDTO.ItemDTO> itemDTOList = items.stream().map(item -> {
            StorePurchaseOrderDTO.ItemDTO itemDto = new StorePurchaseOrderDTO.ItemDTO();
            itemDto.setProductId(item.getProductId());
            itemDto.setProductName(item.getProductName());
            itemDto.setProductCode(item.getProductCode());
            itemDto.setSpecification(item.getSpecification());
            itemDto.setUnit(item.getUnit());
            itemDto.setQuantity(item.getQuantity());
            itemDto.setUnitPrice(item.getUnitPrice());
            itemDto.setSubtotal(item.getSubtotal());
            itemDto.setPickingStatus(item.getPickingStatus());
            return itemDto;
        }).collect(Collectors.toList());
        dto.setItems(itemDTOList);
        
        // 使用公共方法处理
        processOrderDTO(dto);
        
        return dto;
    }

    /**
     * 统计门店采购单的进行中、已完成、异常数量及各自占比（百分比整数）
     *
     * @param storeId 门店 ID，为空时返回全零统计
     * @return 门店采购单统计结果
     */
    @Override
    public StorePurchaseOrderStatisticsDTO getStatistics(Long storeId) {
        log.info("[门店采购单统计] 查询门店ID: {}", storeId);

        // 如果门店ID为空，返回空统计
        if (storeId == null) {
            return createEmptyStatistics();
        }

        // 使用XML SQL一次性统计，避免N+1查询
        List<Map<String, Object>> statsList = purchaseOrderMapper.selectStoreOrderStatistics(storeId);
        Map<String, Object> stats = statsList.isEmpty() ? Map.of() : statsList.get(0);
        
        long inProgress = stats.containsKey("inProgress") ? ((Number) stats.get("inProgress")).longValue() : 0L;
        long completed = stats.containsKey("completed") ? ((Number) stats.get("completed")).longValue() : 0L;
        long exception = stats.containsKey("exception") ? ((Number) stats.get("exception")).longValue() : 0L;
        long total = stats.containsKey("total") ? ((Number) stats.get("total")).longValue() : 0L;
        
        // 计算百分比
        int inProgressPercent = total > 0 ? (int) (inProgress * 100 / total) : 0;
        int completedPercent = total > 0 ? (int) (completed * 100 / total) : 0;
        int exceptionPercent = total > 0 ? (int) (exception * 100 / total) : 0;

        log.info("[门店采购单统计] 查询完成: 进行中={}, 已完成={}, 异常={}, 总数={}", inProgress, completed, exception, total);

        return StorePurchaseOrderStatisticsDTO.builder()
                .inProgress(inProgress)
                .inProgressPercent(inProgressPercent)
                .completed(completed)
                .completedPercent(completedPercent)
                .exception(exception)
                .exceptionPercent(exceptionPercent)
                .total(total)
                .build();
    }

    /**
     * 处理订单DTO：设置商品摘要、itemCount和状态转换
     */
    private void processOrderDTO(StorePurchaseOrderDTO dto) {
        if (dto.getItems() == null || dto.getItems().isEmpty()) {
            return;
        }
        
        dto.setItemCount(dto.getItems().size());
        
        // 生成商品摘要（截取前3个商品）
        String productSummary = dto.getItems().stream()
                .map(StorePurchaseOrderDTO.ItemDTO::getProductName)
                .distinct()
                .limit(3)
                .collect(Collectors.joining("、"));
        if (dto.getItems().size() > 3) {
            productSummary += " 等";
        }
        dto.setProductSummary(productSummary);
        
        // 状态转换：当采购单状态是"部分收货"或"部分异常"时，根据门店明细状态转换
        convertOrderStatus(dto);
    }

    /**
     * 状态转换：根据门店明细状态确定显示状态
     */
    private void convertOrderStatus(StorePurchaseOrderDTO dto) {
        String status = dto.getStatus();
        
        // 只有部分收货或部分异常状态才需要转换
        if (!StatusEnum.PurchaseOrderStatus.PARTIALLY_RECEIVED.getValue().equals(status) &&
            !StatusEnum.PurchaseOrderStatus.PARTIALLY_ABNORMAL.getValue().equals(status)) {
            return;
        }
        
        // 检查该门店的明细状态
        boolean hasException = dto.getItems().stream()
                .anyMatch(item -> StatusEnum.ReceivingStatus.EXCEPTION.getValue().equals(item.getPickingStatus()));
        
        boolean allReceived = dto.getItems().stream()
                .allMatch(item -> StatusEnum.ReceivingStatus.RECEIVED.getValue().equals(item.getPickingStatus()) ||
                                 StatusEnum.ReceivingStatus.PARTIALLY_RECEIVED.getValue().equals(item.getPickingStatus()) ||
                                 StatusEnum.ReceivingStatus.EXCEPTION.getValue().equals(item.getPickingStatus()));
        
        if (hasException) {
            // 有异常，显示异常状态
            dto.setStatus(StatusEnum.PurchaseOrderStatus.ABNORMAL.getValue());
        } else if (allReceived) {
            // 全部收货完成，显示已完结
            dto.setStatus(StatusEnum.PurchaseOrderStatus.RECEIVED.getValue());
        } else {
            // 还有未收货的，显示门店待收货
            dto.setStatus(StatusEnum.PurchaseOrderStatus.STORE_PENDING_RECEIVE.getValue());
        }
    }

    /**
     * 创建空统计结果
     */
    private StorePurchaseOrderStatisticsDTO createEmptyStatistics() {
        return StorePurchaseOrderStatisticsDTO.builder()
                .inProgress(0L)
                .inProgressPercent(0)
                .completed(0L)
                .completedPercent(0)
                .exception(0L)
                .exceptionPercent(0)
                .total(0L)
                .build();
    }
}
