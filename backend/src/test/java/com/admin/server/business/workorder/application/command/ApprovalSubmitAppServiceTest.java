package com.admin.server.business.workorder.application.command;

import com.admin.server.business.workorder.application.dto.ApprovalCreateData;
import com.admin.server.business.workorder.application.dto.RegisterApplicantData;
import com.admin.server.business.workorder.application.port.ApprovalConfigPort;
import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.domain.event.ApprovalSubmittedEvent;
import com.admin.server.business.workorder.domain.model.ApprovalForm;
import com.admin.server.business.workorder.domain.model.ApprovalNo;
import com.admin.server.business.workorder.domain.repository.ApprovalFormRepository;
import com.admin.server.business.workorder.domain.repository.ApprovalRecordRepository;
import com.admin.server.business.workorder.domain.service.ApprovalNoGenerator;
import com.admin.server.shared.domain.event.DomainEvent;
import com.admin.server.shared.domain.event.DomainEventPublisher;
import com.admin.server.shared.domain.model.Actor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ApprovalSubmitAppService")
class ApprovalSubmitAppServiceTest {

    @Mock
    private ApprovalFormRepository formRepository;
    @Mock
    private ApprovalRecordRepository recordRepository;
    @Mock
    private ApprovalNoGenerator noGenerator;
    @Mock
    private ApprovalConfigPort approvalConfigPort;
    @Mock
    private IdentityPort identityPort;
    @Mock
    private DomainEventPublisher eventPublisher;

    @InjectMocks
    private ApprovalSubmitAppService service;

    private final Actor actor = new Actor(10L, "zhangsan", "张三", false);

    @Test
    @DisplayName("提交：落库、写流转记录并发布事件")
    void submit_persistsAndPublishes() {
        when(noGenerator.nextApproval()).thenReturn(ApprovalNo.of("AP20261206001"));
        when(formRepository.save(any(ApprovalForm.class))).thenAnswer(inv -> {
            ApprovalForm form = inv.getArgument(0);
            form.markPersisted(100L);
            return form;
        });

        Long id = service.submit(new ApprovalCreateData("GENERAL", "采购申请", "{}", 20L), actor);

        assertEquals(100L, id);
        verify(recordRepository).save(any());
        ArgumentCaptor<DomainEvent> captor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(eventPublisher).publish(captor.capture());
        ApprovalSubmittedEvent event = (ApprovalSubmittedEvent) captor.getValue();
        assertEquals(100L, event.formId());
        assertEquals(List.of(20L), event.notifyUserIds());
    }

    @Test
    @DisplayName("注册单：已有待审批单时不重复创建")
    void createRegisterForm_skipsWhenPending() {
        when(formRepository.existsSubmittedRegister(10L)).thenReturn(true);

        Long id = service.createRegisterForm(new RegisterApplicantData(10L, "u", "n", "138"));

        assertNull(id);
        verify(formRepository, never()).save(any());
        verify(eventPublisher, never()).publish(any(DomainEvent.class));
    }

    @Test
    @DisplayName("注册单：优先使用配置的审核人并保持顺序")
    void createRegisterForm_usesConfiguredAuditors() {
        when(formRepository.existsSubmittedRegister(10L)).thenReturn(false);
        when(approvalConfigPort.registerAuditorUserIds()).thenReturn(List.of(7L, 8L));
        when(identityPort.getUsers(List.of(7L, 8L))).thenReturn(Map.of(
                7L, new IdentityPort.UserInfo(7L, "a", "甲", null, true),
                8L, new IdentityPort.UserInfo(8L, "b", "乙", null, true)));
        when(noGenerator.nextRegister()).thenReturn(ApprovalNo.of("RG20261206001"));
        when(formRepository.save(any(ApprovalForm.class))).thenAnswer(inv -> {
            ApprovalForm form = inv.getArgument(0);
            form.markPersisted(200L);
            return form;
        });

        Long id = service.createRegisterForm(new RegisterApplicantData(10L, "u", "n", "138"));

        assertEquals(200L, id);
        ArgumentCaptor<DomainEvent> captor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(eventPublisher).publish(captor.capture());
        ApprovalSubmittedEvent event = (ApprovalSubmittedEvent) captor.getValue();
        assertEquals(7L, event.approverUserId());
        assertEquals(List.of(7L, 8L), event.notifyUserIds());
    }
}
