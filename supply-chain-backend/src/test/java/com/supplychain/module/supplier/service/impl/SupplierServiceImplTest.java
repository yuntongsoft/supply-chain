package com.supplychain.module.supplier.service.impl;

import com.supplychain.common.enums.StatusEnum;
import com.supplychain.module.supplier.entity.Supplier;
import com.supplychain.module.supplier.mapper.SupplierAccountMapper;
import com.supplychain.module.supplier.mapper.SupplierMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 入驻时刻只在第一次审核通过时写下：报表的「新增入驻」按它归期，
 * 驳回后重新通过不该把上个月的入驻挪进本期，驳回本身也不该留下入驻时刻。
 *
 * @author LiuShengDong
 * @since 2026-12-16
 */
@ExtendWith(MockitoExtension.class)
class SupplierServiceImplTest {

    private static final long SUPPLIER_ID = 3L;

    @Mock
    private SupplierMapper supplierMapper;
    @Mock
    private SupplierAccountMapper supplierAccountMapper;

    @InjectMocks
    private SupplierServiceImpl service;

    @Test
    void firstApprovalStampsOnboardTime() {
        givenSupplier(null);

        service.audit(SUPPLIER_ID, StatusEnum.AuditStatus.APPROVED.getValue());

        assertNotNull(capturedUpdate().getAuditTime());
    }

    /** 已有入驻时刻时不再写：updateById 只更新非空字段，这里必须以 null 提交才不会覆盖 */
    @Test
    void reApprovalKeepsTheFirstOnboardTime() {
        givenSupplier(LocalDateTime.of(2026, 11, 20, 9, 30));

        service.audit(SUPPLIER_ID, StatusEnum.AuditStatus.APPROVED.getValue());

        assertNull(capturedUpdate().getAuditTime());
    }

    @Test
    void rejectionLeavesOnboardTimeEmpty() {
        givenSupplier(null);
        when(supplierAccountMapper.selectList(any())).thenReturn(List.of());

        service.audit(SUPPLIER_ID, StatusEnum.AuditStatus.REJECTED.getValue());

        Supplier update = capturedUpdate();
        assertNull(update.getAuditTime());
        assertEquals(StatusEnum.CommontStatus.DISABLED.getValue(), update.getStatus());
    }

    private void givenSupplier(LocalDateTime auditTime) {
        Supplier existing = new Supplier();
        existing.setId(SUPPLIER_ID);
        existing.setAuditStatus(StatusEnum.AuditStatus.PENDING_AUDIT.getValue());
        existing.setAuditTime(auditTime);
        when(supplierMapper.selectById(SUPPLIER_ID)).thenReturn(existing);
    }

    private Supplier capturedUpdate() {
        ArgumentCaptor<Supplier> captor = ArgumentCaptor.forClass(Supplier.class);
        verify(supplierMapper).updateById(captor.capture());
        return captor.getValue();
    }
}
