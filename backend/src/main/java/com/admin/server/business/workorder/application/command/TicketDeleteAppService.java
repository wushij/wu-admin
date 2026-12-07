package com.admin.server.business.workorder.application.command;

import com.admin.server.business.workorder.application.port.AttachmentStoragePort;
import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.business.workorder.application.visibility.TicketVisibilityRules;
import com.admin.server.business.workorder.domain.event.TicketDeletedEvent;
import com.admin.server.business.workorder.domain.model.Ticket;
import com.admin.server.business.workorder.domain.model.TicketAttachment;
import com.admin.server.business.workorder.domain.model.TicketId;
import com.admin.server.business.workorder.domain.repository.TicketAttachmentRepository;
import com.admin.server.business.workorder.domain.repository.TicketCommentRepository;
import com.admin.server.business.workorder.domain.repository.TicketRepository;
import com.admin.server.shared.domain.event.DomainEventPublisher;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.Actor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 工单删除 / 恢复 / 彻底删除用例。
 *
 * <p>删除事件由监听器在事务提交后清理关联站内信，底座不再反查业务表。</p>
 */
@Slf4j
@Service
public class TicketDeleteAppService {

    private final TicketRepository ticketRepository;
    private final TicketCommentRepository ticketCommentRepository;
    private final TicketAttachmentRepository ticketAttachmentRepository;
    private final TicketVisibilityRules visibilityRules;
    private final DataScopePort dataScopePort;
    private final DomainEventPublisher eventPublisher;
    private final AttachmentStoragePort attachmentStoragePort;

    public TicketDeleteAppService(TicketRepository ticketRepository,
                                  TicketCommentRepository ticketCommentRepository,
                                  TicketAttachmentRepository ticketAttachmentRepository,
                                  TicketVisibilityRules visibilityRules,
                                  DataScopePort dataScopePort,
                                  DomainEventPublisher eventPublisher,
                                  AttachmentStoragePort attachmentStoragePort) {
        this.ticketRepository = ticketRepository;
        this.ticketCommentRepository = ticketCommentRepository;
        this.ticketAttachmentRepository = ticketAttachmentRepository;
        this.visibilityRules = visibilityRules;
        this.dataScopePort = dataScopePort;
        this.eventPublisher = eventPublisher;
        this.attachmentStoragePort = attachmentStoragePort;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, Actor actor) {
        Ticket ticket = load(id);
        assertVisible(ticket, actor);
        ticketCommentRepository.removeByTicketId(id);
        ticketAttachmentRepository.removeByTicketId(id);
        ticketRepository.remove(TicketId.of(id));
        ticket.markDeleted(false, actor.userId());
        eventPublisher.publish(ticket.pullDomainEvents());
    }

    @Transactional(rollbackFor = Exception.class)
    public void restore(Long id, Actor actor) {
        Ticket ticket = loadDeleted(id);
        assertVisible(ticket, actor);
        ticketRepository.restore(TicketId.of(id));
        ticketCommentRepository.restoreByTicketId(id);
        ticketAttachmentRepository.restoreByTicketId(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deletePermanent(Long id, Actor actor) {
        Ticket ticket = loadDeleted(id);
        assertVisible(ticket, actor);
        // 在 DB 删除前先收集待清理物理文件路径，并推迟到事务提交后再删除，防止 DB 回滚误删文件
        List<String> storageKeys = collectAttachmentStorageKeys(id);
        ticketCommentRepository.purgeByTicketId(id);
        ticketAttachmentRepository.purgeByTicketId(id);
        ticketRepository.purge(TicketId.of(id));
        // 记录已不存在，直接构造删除事件，供通知清理使用
        eventPublisher.publish(new TicketDeletedEvent(id, true, actor.userId(), LocalDateTime.now()));
        registerAfterCommitFileCleanup(storageKeys);
    }

    /**
     * 彻底删除回收站中超过保留期的工单及其评论、附件。
     *
     * <p>供定时清理任务调用，单次最多处理 500 条，避免长事务。</p>
     *
     * @return 实际删除的工单数
     */
    @Transactional(rollbackFor = Exception.class)
    public int purgeExpiredRecycleBin(LocalDateTime cutoff) {
        List<Long> ids = ticketRepository.findExpiredRecycleIds(cutoff, 500);
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        List<String> storageKeys = new ArrayList<>();
        int removed = 0;
        for (Long id : ids) {
            storageKeys.addAll(collectAttachmentStorageKeys(id));
            ticketCommentRepository.purgeByTicketId(id);
            ticketAttachmentRepository.purgeByTicketId(id);
            ticketRepository.purge(TicketId.of(id));
            eventPublisher.publish(new TicketDeletedEvent(id, true, null, LocalDateTime.now()));
            removed++;
        }
        registerAfterCommitFileCleanup(storageKeys);
        return removed;
    }

    /**
     * 收集工单关联的物理附件存储路径（须在 DB 物理删除前提取）。
     */
    private List<String> collectAttachmentStorageKeys(Long ticketId) {
        List<TicketAttachment> attachments = ticketAttachmentRepository.listAllByTicketId(ticketId);
        if (attachments == null || attachments.isEmpty()) {
            return List.of();
        }
        List<String> keys = new ArrayList<>(attachments.size());
        for (TicketAttachment attachment : attachments) {
            String storageKey = attachment.getStorageKey();
            if (storageKey != null && !storageKey.isBlank()) {
                keys.add(storageKey);
            }
        }
        return keys;
    }

    /**
     * 在事务提交后清理物理附件文件；若当前未激活事务同步则立即清理。
     * 单个文件删除失败仅记录告警，避免存储侧故障阻断业务或清理任务。
     */
    private void registerAfterCommitFileCleanup(List<String> storageKeys) {
        if (storageKeys == null || storageKeys.isEmpty()) {
            return;
        }
        List<String> snapshot = List.copyOf(storageKeys);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    purgeStorageKeys(snapshot);
                }
            });
            return;
        }
        purgeStorageKeys(snapshot);
    }

    private void purgeStorageKeys(List<String> storageKeys) {
        for (String storageKey : storageKeys) {
            try {
                attachmentStoragePort.delete(storageKey);
            } catch (Exception ex) {
                log.warn("工单附件物理删除失败 storageKey={}", storageKey, ex);
            }
        }
    }

    private Ticket load(Long id) {
        return ticketRepository.findById(TicketId.of(id))
                .orElseThrow(() -> new DomainException(404, "工单不存在"));
    }

    private Ticket loadDeleted(Long id) {
        return ticketRepository.findDeletedById(TicketId.of(id))
                .orElseThrow(() -> new DomainException(404, "回收站工单不存在"));
    }

    private void assertVisible(Ticket ticket, Actor actor) {
        DataScopePort.Scope scope = dataScopePort.currentScope(actor);
        if (!visibilityRules.canSee(ticket, actor, scope)) {
            throw new DomainException(403, "无权访问该工单");
        }
    }
}
