package com.supplychain.module.purchase.service;

import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.purchase.dto.ReplenishmentPolicyDTO;
import com.supplychain.module.purchase.dto.ReplenishmentSuggestionAdminDTO;
import com.supplychain.module.purchase.vo.ReplenishmentPolicySaveVO;
import com.supplychain.module.purchase.vo.ReplenishmentQueryVO;

import java.io.OutputStream;
import java.util.List;

/**
 * 管理端补货建议的查询、忽略与策略维护。这里只读建议行或改建议自身状态，
 * 不代建要货单，也不改库存——采纳仍由门店在建要货单时完成。
 *
 * @author supply-chain
 * @since 2026-12-07
 */
public interface ReplenishmentAdminService {

    /**
     * 全部门店的建议行分页，带模型依据与关联要货单当前状态
     */
    PageResult<ReplenishmentSuggestionAdminDTO> page(PageParam param, ReplenishmentQueryVO query);

    /**
     * 忽略单行：写入 ignored_until 进入冷却，不批量、不碰库存与要货单
     */
    void ignore(Long id);

    List<ReplenishmentPolicyDTO> listPolicies();

    /**
     * 新增或编辑策略，同一范围只允许一条
     *
     * @return 策略 ID
     */
    Long savePolicy(ReplenishmentPolicySaveVO vo);

    /**
     * 按当前筛选条件导出 xlsx
     */
    void export(ReplenishmentQueryVO query, OutputStream outputStream);
}
