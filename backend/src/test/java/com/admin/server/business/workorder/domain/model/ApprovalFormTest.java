package com.admin.server.business.workorder.domain.model;

import com.admin.server.business.workorder.domain.event.ApprovalArchivedEvent;
import com.admin.server.business.workorder.domain.event.ApprovalDecidedEvent;
import com.admin.server.shared.domain.event.DomainEvent;
import com.admin.server.shared.domain.exception.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("ApprovalForm 聚合根")
class ApprovalFormTest {

    private static final long APPLICANT = 10L;
    private static final long APPROVER = 20L;

    private ApprovalForm newForm() {
        return ApprovalForm.create(ApprovalNo.of("AP20261206001"), "GENERAL",
                "采购申请", "{\"amount\":100}", APPLICANT, APPROVER);
    }

    @Test
    @DisplayName("创建：初始状态为待审批")
    void create_initialStatusSubmitted() {
        ApprovalForm form = newForm();
        assertEquals(ApprovalStatus.SUBMITTED, form.getStatus());
    }

    @Test
    @DisplayName("创建：不能选择自己作为审批人")
    void create_rejectsSelfApprover() {
        DomainException ex = assertThrows(DomainException.class, () -> ApprovalForm.create(
                ApprovalNo.of("AP1"), "GENERAL", "标题", null, APPLICANT, APPLICANT));
        assertTrue(ex.getMessage().contains("不能选择自己"));
    }

    @Test
    @DisplayName("创建：未选择审批人抛 400")
    void create_rejectsMissingApprover() {
        DomainException ex = assertThrows(DomainException.class, () -> ApprovalForm.create(
                ApprovalNo.of("AP1"), "GENERAL", "标题", null, APPLICANT, null));
        assertEquals(400, ex.getCode());
    }

    @Test
    @DisplayName("审批：通过后状态为已通过并登记事件")
    void decide_approve() {
        ApprovalForm form = newForm();
        form.markPersisted(1L);

        form.decide(true, APPROVER, "同意");

        assertEquals(ApprovalStatus.APPROVED, form.getStatus());
        assertEquals("同意", form.getResultRemark());
        List<DomainEvent> events = form.pullDomainEvents();
        assertEquals(1, events.size());
        ApprovalDecidedEvent event = (ApprovalDecidedEvent) events.get(0);
        assertEquals("APPROVE", event.action());
    }

    @Test
    @DisplayName("审批：驳回后状态为已驳回")
    void decide_reject() {
        ApprovalForm form = newForm();
        form.markPersisted(1L);

        form.decide(false, APPROVER, "金额超标");

        assertEquals(ApprovalStatus.REJECTED, form.getStatus());
        assertEquals("金额超标", form.getResultRemark());
    }

    @Test
    @DisplayName("审批：已审批的单据不可重复审批")
    void decide_rejectsDuplicateDecision() {
        ApprovalForm form = newForm();
        form.markPersisted(1L);
        form.decide(true, APPROVER, "同意");

        DomainException ex = assertThrows(DomainException.class,
                () -> form.decide(false, APPROVER, "改判"));
        assertEquals(400, ex.getCode());
    }

    @Test
    @DisplayName("归档：仅审批结束的单据可归档")
    void archive_requiresDecidedStatus() {
        ApprovalForm submitted = newForm();
        submitted.markPersisted(1L);

        DomainException ex = assertThrows(DomainException.class, () -> submitted.archive(APPLICANT));
        assertEquals(400, ex.getCode());

        submitted.decide(true, APPROVER, "同意");
        submitted.archive(APPLICANT);
        assertEquals(ApprovalStatus.ARCHIVED, submitted.getStatus());

        List<DomainEvent> events = submitted.pullDomainEvents();
        assertTrue(events.stream().anyMatch(e -> e instanceof ApprovalArchivedEvent));
    }

    @Test
    @DisplayName("归档：不覆盖审批结论备注")
    void archive_keepsResultRemark() {
        ApprovalForm form = newForm();
        form.markPersisted(1L);
        form.decide(false, APPROVER, "驳回原因");

        form.archive(APPLICANT);

        assertEquals("驳回原因", form.getResultRemark());
    }
}
