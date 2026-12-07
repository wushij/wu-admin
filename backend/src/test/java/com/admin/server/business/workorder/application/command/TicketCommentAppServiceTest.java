package com.admin.server.business.workorder.application.command;

import com.admin.server.business.workorder.application.dto.AttachmentUploadData;
import com.admin.server.business.workorder.application.port.AttachmentStoragePort;
import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.business.workorder.application.visibility.TicketVisibilityRules;
import com.admin.server.business.workorder.domain.model.Ticket;
import com.admin.server.business.workorder.domain.model.TicketAttachment;
import com.admin.server.business.workorder.domain.model.TicketId;
import com.admin.server.business.workorder.domain.repository.TicketAttachmentRepository;
import com.admin.server.business.workorder.domain.repository.TicketCommentRepository;
import com.admin.server.business.workorder.domain.repository.TicketRepository;
import com.admin.server.shared.domain.model.Actor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("TicketCommentAppService 附件上传")
class TicketCommentAppServiceTest {

    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private TicketCommentRepository ticketCommentRepository;
    @Mock
    private TicketAttachmentRepository ticketAttachmentRepository;
    @Mock
    private AttachmentStoragePort attachmentStoragePort;
    @Mock
    private TicketVisibilityRules visibilityRules;
    @Mock
    private DataScopePort dataScopePort;
    @Mock
    private TransactionTemplate transactionTemplate;

    @InjectMocks
    private TicketCommentAppService service;

    private final Actor actor = new Actor(10L, "zhangsan", "张三", false);

    @BeforeEach
    void setUp() {
        Ticket ticket = mock(Ticket.class);
        when(ticketRepository.findById(TicketId.of(1L))).thenReturn(Optional.of(ticket));
        when(dataScopePort.currentScope(actor))
                .thenReturn(new DataScopePort.Scope(true, false, List.of(), 10L, 1L));
        when(visibilityRules.canSee(any(), eq(actor), any())).thenReturn(true);
        // 用同步执行模拟 TransactionTemplate，聚焦事务边界之外的文件补偿逻辑
        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            org.springframework.transaction.support.TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(null);
        });
    }

    @Test
    @DisplayName("上传成功：落库后保留文件，反斜杠路径被剥离")
    void uploadAttachment_keepsFileWhenPersisted() {
        when(attachmentStoragePort.store(anyString(), any(), anyLong(), any()))
                .thenReturn("ticket/uuid_passwd");
        when(ticketAttachmentRepository.save(any(TicketAttachment.class))).thenAnswer(invocation -> {
            TicketAttachment attachment = invocation.getArgument(0);
            attachment.markPersisted(99L);
            return attachment;
        });

        Long id = service.uploadAttachment(1L, uploadData("..\\..\\etc\\passwd"), actor);

        assertEquals(99L, id);
        ArgumentCaptor<String> nameCaptor = ArgumentCaptor.forClass(String.class);
        verify(attachmentStoragePort).store(nameCaptor.capture(), any(), eq(5L), eq("text/plain"));
        assertEquals("passwd", nameCaptor.getValue());
        verify(attachmentStoragePort, never()).delete(anyString());
    }

    @Test
    @DisplayName("上传成功：Windows 绝对路径只保留文件名")
    void uploadAttachment_stripsWindowsAbsolutePath() {
        when(attachmentStoragePort.store(anyString(), any(), anyLong(), any()))
                .thenReturn("ticket/uuid_note.txt");
        when(ticketAttachmentRepository.save(any(TicketAttachment.class))).thenAnswer(invocation -> {
            TicketAttachment attachment = invocation.getArgument(0);
            attachment.markPersisted(100L);
            return attachment;
        });

        service.uploadAttachment(1L, uploadData("C:\\temp\\note.txt"), actor);

        ArgumentCaptor<String> nameCaptor = ArgumentCaptor.forClass(String.class);
        verify(attachmentStoragePort).store(nameCaptor.capture(), any(), anyLong(), any());
        assertEquals("note.txt", nameCaptor.getValue());
    }

    @Test
    @DisplayName("上传失败：落库异常时删除已上传文件并抛出原异常")
    void uploadAttachment_deletesFileWhenPersistFails() {
        when(attachmentStoragePort.store(anyString(), any(), anyLong(), any()))
                .thenReturn("ticket/uuid_orphan");
        doThrow(new IllegalStateException("db down"))
                .when(ticketAttachmentRepository).save(any(TicketAttachment.class));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.uploadAttachment(1L, uploadData("orphan.txt"), actor));

        assertEquals("db down", ex.getMessage());
        verify(attachmentStoragePort).delete("ticket/uuid_orphan");
    }

    @Test
    @DisplayName("上传失败：空文件名回退为 file")
    void uploadAttachment_fallsBackToDefaultName() {
        when(attachmentStoragePort.store(anyString(), any(), anyLong(), any()))
                .thenReturn("ticket/uuid_file");
        when(ticketAttachmentRepository.save(any(TicketAttachment.class))).thenAnswer(invocation -> {
            TicketAttachment attachment = invocation.getArgument(0);
            attachment.markPersisted(101L);
            return attachment;
        });

        service.uploadAttachment(1L, uploadData("   "), actor);

        ArgumentCaptor<String> nameCaptor = ArgumentCaptor.forClass(String.class);
        verify(attachmentStoragePort).store(nameCaptor.capture(), any(), anyLong(), any());
        assertEquals("file", nameCaptor.getValue());
    }

    private static AttachmentUploadData uploadData(String fileName) {
        byte[] content = "hello".getBytes(StandardCharsets.UTF_8);
        return new AttachmentUploadData(
                fileName, new ByteArrayInputStream(content), content.length, "text/plain");
    }
}
