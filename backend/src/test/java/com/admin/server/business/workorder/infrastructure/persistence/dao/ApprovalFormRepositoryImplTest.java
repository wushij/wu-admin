package com.admin.server.business.workorder.infrastructure.persistence.dao;

import com.admin.server.business.workorder.domain.model.ApprovalForm;
import com.admin.server.business.workorder.domain.model.ApprovalNo;
import com.admin.server.business.workorder.domain.model.ApprovalStatus;
import com.admin.server.business.workorder.infrastructure.persistence.converter.ApprovalPersistenceConverter;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.ApprovalFormMapper;
import com.admin.server.business.workorder.infrastructure.persistence.po.ApprovalFormPO;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.testsupport.MybatisLambdaTestBase;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ApprovalFormRepositoryImpl 状态条件更新与并发冲突")
class ApprovalFormRepositoryImplTest extends MybatisLambdaTestBase {

    @Mock
    private ApprovalFormMapper approvalFormMapper;

    private ApprovalFormRepositoryImpl repository;

    @BeforeEach
    void setUp() {
        repository = new ApprovalFormRepositoryImpl(approvalFormMapper, new ApprovalPersistenceConverter());
    }

    @Test
    @DisplayName("并发审批状态已被他人更改且记录仍存在时抛出 409")
    @SuppressWarnings("unchecked")
    void save_throws409WhenConcurrentStatusConflict() {
        ApprovalForm form = ApprovalForm.restore(10L, ApprovalNo.of("AP20261206001"), "GENERAL",
                "采购审批", "内容", ApprovalStatus.SUBMITTED, 1L, 2L, null, null, null);
        form.decide(true, 2L, "同意");

        when(approvalFormMapper.update(any(ApprovalFormPO.class), any(LambdaUpdateWrapper.class))).thenReturn(0);
        ApprovalFormPO existingInDb = new ApprovalFormPO();
        existingInDb.setId(10L);
        existingInDb.setStatus("REJECTED");
        when(approvalFormMapper.selectById(10L)).thenReturn(existingInDb);

        DomainException ex = assertThrows(DomainException.class, () -> repository.save(form));
        assertEquals(409, ex.getCode());
    }

    @Test
    @DisplayName("状态条件更新成功时刷新 persistedStatus")
    @SuppressWarnings("unchecked")
    void save_refreshesPersistedStatusOnSuccess() {
        ApprovalForm form = ApprovalForm.restore(10L, ApprovalNo.of("AP20261206001"), "GENERAL",
                "采购审批", "内容", ApprovalStatus.SUBMITTED, 1L, 2L, null, null, null);
        form.decide(true, 2L, "同意");

        when(approvalFormMapper.update(any(ApprovalFormPO.class), any(LambdaUpdateWrapper.class))).thenReturn(1);

        repository.save(form);

        verify(approvalFormMapper).update(any(ApprovalFormPO.class), any(LambdaUpdateWrapper.class));
        assertEquals(ApprovalStatus.APPROVED, form.getPersistedStatus());
    }

    @Test
    @DisplayName("记录已被删除且更新返回 0 时抛出 404")
    @SuppressWarnings("unchecked")
    void save_throws404WhenDeleted() {
        ApprovalForm form = ApprovalForm.restore(10L, ApprovalNo.of("AP20261206001"), "GENERAL",
                "采购审批", "内容", ApprovalStatus.SUBMITTED, 1L, 2L, null, null, null);
        form.decide(false, 2L, "驳回");

        when(approvalFormMapper.update(any(ApprovalFormPO.class), any(LambdaUpdateWrapper.class))).thenReturn(0);
        when(approvalFormMapper.selectById(10L)).thenReturn(null);

        DomainException ex = assertThrows(DomainException.class, () -> repository.save(form));
        assertEquals(404, ex.getCode());
    }
}
