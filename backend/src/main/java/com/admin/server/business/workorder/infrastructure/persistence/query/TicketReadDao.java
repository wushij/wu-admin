package com.admin.server.business.workorder.infrastructure.persistence.query;

import com.admin.server.business.workorder.application.dto.TicketPageCriteria;
import com.admin.server.business.workorder.application.dto.view.TicketAttachmentView;
import com.admin.server.business.workorder.application.dto.view.TicketCommentView;
import com.admin.server.business.workorder.application.dto.view.TicketView;
import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.application.port.TicketReadPort;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.TicketAttachmentMapper;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.TicketCommentMapper;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.TicketMapper;
import com.admin.server.business.workorder.infrastructure.persistence.po.TicketAttachmentPO;
import com.admin.server.business.workorder.infrastructure.persistence.po.TicketCommentPO;
import com.admin.server.business.workorder.infrastructure.persistence.po.TicketPO;
import com.admin.server.common.core.PageResult;
import com.admin.server.shared.domain.model.Actor;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 工单读模型。
 *
 * <p>列表与详情展示绕过聚合根直接投影到 VO，避免为展示加载完整聚合、避免 N+1。
 * 组织隔离的 SQL 翻译只发生在本层，应用层只传结构化范围。</p>
 *
 * <p><b>与 {@code TicketVisibilityRules} 的口径必须逐条对齐</b>，否则会出现
 * 「列表看得到、详情 403」或「列表看不到、详情能打开」。</p>
 */
@Repository
public class TicketReadDao implements TicketReadPort {

    private final TicketMapper ticketMapper;
    private final TicketCommentMapper ticketCommentMapper;
    private final TicketAttachmentMapper ticketAttachmentMapper;
    private final IdentityPort identityPort;

    public TicketReadDao(TicketMapper ticketMapper,
                         TicketCommentMapper ticketCommentMapper,
                         TicketAttachmentMapper ticketAttachmentMapper,
                         IdentityPort identityPort) {
        this.ticketMapper = ticketMapper;
        this.ticketCommentMapper = ticketCommentMapper;
        this.ticketAttachmentMapper = ticketAttachmentMapper;
        this.identityPort = identityPort;
    }

    public PageResult<TicketView> page(TicketPageCriteria criteria, Actor actor, DataScopePort.Scope scope) {
        LambdaQueryWrapper<TicketPO> wrapper = baseWrapper(criteria);
        applyScope(wrapper, actor, scope);
        wrapper.orderByDesc(TicketPO::getCreateTime);

        Page<TicketPO> page = ticketMapper.selectPage(
                new Page<>(criteria.pageNo(), criteria.pageSize()), wrapper);
        List<TicketView> records = page.getRecords().stream().map(this::toView).toList();
        fillUserNames(records);
        return PageResult.of(records, page.getTotal());
    }

    public PageResult<TicketView> pageDeleted(TicketPageCriteria criteria) {
        IPage<TicketPO> page = ticketMapper.selectDeletedPage(
                new Page<>(criteria.pageNo(), criteria.pageSize()),
                criteria.title(), criteria.status(), criteria.priority());
        List<TicketView> records = page.getRecords().stream().map(this::toView).toList();
        fillUserNames(records);
        return PageResult.of(records, page.getTotal());
    }

    public TicketView findById(Long id) {
        TicketPO po = ticketMapper.selectById(id);
        if (po == null) {
            return null;
        }
        TicketView vo = toView(po);
        fillUserNames(List.of(vo));
        return vo;
    }

    public List<TicketCommentView> listComments(Long ticketId) {
        List<TicketCommentPO> list = ticketCommentMapper.selectList(
                new LambdaQueryWrapper<TicketCommentPO>()
                        .eq(TicketCommentPO::getTicketId, ticketId)
                        .orderByAsc(TicketCommentPO::getCreateTime));
        Map<Long, IdentityPort.UserInfo> users = loadUsers(
                list.stream().map(TicketCommentPO::getUserId).collect(Collectors.toSet()));
        return list.stream().map(po -> {
            TicketCommentView vo = new TicketCommentView();
            vo.setId(po.getId());
            vo.setTicketId(po.getTicketId());
            vo.setUserId(po.getUserId());
            vo.setContent(po.getContent());
            vo.setCreateTime(po.getCreateTime());
            vo.setUpdateTime(po.getUpdateTime());
            vo.setUsername(displayName(users, po.getUserId()));
            return vo;
        }).toList();
    }

    public List<TicketAttachmentView> listAttachments(Long ticketId) {
        List<TicketAttachmentPO> list = ticketAttachmentMapper.selectList(
                new LambdaQueryWrapper<TicketAttachmentPO>()
                        .eq(TicketAttachmentPO::getTicketId, ticketId)
                        .orderByDesc(TicketAttachmentPO::getCreateTime));
        Map<Long, IdentityPort.UserInfo> users = loadUsers(
                list.stream().map(TicketAttachmentPO::getUploaderUserId).collect(Collectors.toSet()));
        return list.stream().map(po -> {
            TicketAttachmentView vo = new TicketAttachmentView();
            vo.setId(po.getId());
            vo.setTicketId(po.getTicketId());
            vo.setUploaderUserId(po.getUploaderUserId());
            vo.setUploaderName(displayName(users, po.getUploaderUserId()));
            vo.setFileName(po.getFileName());
            vo.setFilePath(po.getFilePath());
            vo.setFileSize(po.getFileSize());
            vo.setCreateTime(po.getCreateTime());
            return vo;
        }).toList();
    }

    private LambdaQueryWrapper<TicketPO> baseWrapper(TicketPageCriteria criteria) {
        LambdaQueryWrapper<TicketPO> wrapper = new LambdaQueryWrapper<>();
        if (criteria.title() != null && !criteria.title().isEmpty()) {
            wrapper.like(TicketPO::getTitle, criteria.title());
        }
        if (criteria.status() != null && !criteria.status().isEmpty()) {
            wrapper.eq(TicketPO::getStatus, criteria.status());
        }
        if (criteria.priority() != null && !criteria.priority().isEmpty()) {
            wrapper.eq(TicketPO::getPriority, criteria.priority());
        }
        if (criteria.assigneeUserId() != null) {
            wrapper.eq(TicketPO::getAssigneeUserId, criteria.assigneeUserId());
        }
        return wrapper;
    }

    /**
     * 组织隔离：本人创建 / 本人处理 / 公海 / 创建人所属部门在可见范围内。
     *
     * <p>空集合必须短路，否则会生成 {@code IN ()} 导致 SQL 语法错误。</p>
     */
    private void applyScope(LambdaQueryWrapper<TicketPO> wrapper, Actor actor, DataScopePort.Scope scope) {
        if (actor == null || actor.superAdmin()) {
            return;
        }
        if (scope != null && scope.isAll()) {
            return;
        }
        wrapper.and(w -> {
            w.eq(TicketPO::getCreatorUserId, actor.userId())
                    .or().eq(TicketPO::getAssigneeUserId, actor.userId())
                    .or().eq(TicketPO::getAssigneeUserId, 0L);
            if (scope != null && !scope.isEmpty()) {
                String placeholders = ScopeSqlSupport.indexedPlaceholders(scope.visibleDeptIds().size());
                w.or().exists(
                        "SELECT 1 FROM sys_user u WHERE u.id = sys_ticket.creator_user_id "
                                + "AND u.deleted = 0 AND u.dept_id IN (" + placeholders + ")",
                        scope.visibleDeptIds().toArray());
            }
        });
    }

    private TicketView toView(TicketPO po) {
        TicketView vo = new TicketView();
        vo.setId(po.getId());
        vo.setTicketNo(po.getTicketNo());
        vo.setTitle(po.getTitle());
        vo.setDescription(po.getDescription());
        vo.setPriority(po.getPriority());
        vo.setStatus(po.getStatus());
        vo.setCreatorUserId(po.getCreatorUserId());
        vo.setAssigneeUserId(po.getAssigneeUserId());
        vo.setDeadline(po.getDeadline());
        vo.setClosedTime(po.getClosedTime());
        vo.setCreateTime(po.getCreateTime());
        vo.setUpdateTime(po.getUpdateTime());
        return vo;
    }

    private void fillUserNames(List<TicketView> tickets) {
        Set<Long> userIds = tickets.stream()
                .flatMap(t -> java.util.stream.Stream.of(t.getCreatorUserId(), t.getAssigneeUserId()))
                .filter(id -> id != null && id > 0)
                .collect(Collectors.toSet());
        Map<Long, IdentityPort.UserInfo> users = loadUsers(userIds);
        for (TicketView vo : tickets) {
            vo.setCreatorName(displayName(users, vo.getCreatorUserId()));
            if (vo.getAssigneeUserId() != null && vo.getAssigneeUserId() == 0L) {
                vo.setAssigneeName("全部人员");
            } else {
                vo.setAssigneeName(displayName(users, vo.getAssigneeUserId()));
            }
        }
    }

    private Map<Long, IdentityPort.UserInfo> loadUsers(Set<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        return identityPort.getUsers(userIds);
    }

    private String displayName(Map<Long, IdentityPort.UserInfo> users, Long userId) {
        if (userId == null || userId <= 0) {
            return "-";
        }
        IdentityPort.UserInfo user = users.get(userId);
        if (user == null) {
            return "-";
        }
        if (user.nickname() != null && !user.nickname().isBlank()) {
            return user.nickname();
        }
        return user.username() == null ? "-" : user.username();
    }
}
