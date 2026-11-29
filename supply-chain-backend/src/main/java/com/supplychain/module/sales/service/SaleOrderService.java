package com.supplychain.module.sales.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.sales.dto.SaleOrderDTO;
import com.supplychain.module.sales.vo.SaleImportResultVO;
import com.supplychain.module.sales.vo.SaleOrderQueryVO;
import com.supplychain.module.sales.vo.SaleOrderSaveVO;
import org.springframework.web.multipart.MultipartFile;

/**
 * 销售单服务：登记即出库、按外部单号导入、当期作废
 * 毛利报表只读销售明细上的成本快照，本服务负责把成本在出库时点固定下来
 *
 * @author supply-chain
 * @since 2026-11-29
 */
public interface SaleOrderService {

    /**
     * 销售单分页
     *
     * @param param 分页参数
     * @param query 查询条件，storeId 由门店端登录态覆盖
     * @return 销售单分页结果
     */
    PageResult<SaleOrderDTO> pageSales(PageParam param, SaleOrderQueryVO query);

    /**
     * 销售单详情
     *
     * @param id      销售单ID
     * @param storeId 门店ID，非空时校验归属
     * @return 销售单详情，明细带已退数量
     */
    SaleOrderDTO detail(Long id, Long storeId);

    /**
     * 登记销售单并立即出库
     *
     * @param saveVO  登记入参
     * @param storeId 门店登录态的门店ID，管理端传 null
     * @return 销售单ID
     */
    Long create(SaleOrderSaveVO saveVO, Long storeId);

    /**
     * 作废销售单：仅限当日或次日，有生效退货单时禁止作废
     *
     * @param id      销售单ID
     * @param storeId 门店登录态的门店ID，管理端传 null
     */
    void cancel(Long id, Long storeId);

    /**
     * 从 Excel 导入销售单，同一外部单号合并为一张单
     * 整批事务：行级校验失败或库存不足都会整批回滚；外部单号已存在的单跳过
     *
     * @param file Excel 文件
     * @return 导入结果
     */
    SaleImportResultVO importSales(MultipartFile file);
}
