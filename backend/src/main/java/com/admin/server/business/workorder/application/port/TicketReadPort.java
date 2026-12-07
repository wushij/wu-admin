package com.admin.server.business.workorder.application.port;

import com.admin.server.business.workorder.application.dto.TicketPageCriteria;
import com.admin.server.business.workorder.application.dto.view.TicketAttachmentView;
import com.admin.server.business.workorder.application.dto.view.TicketCommentView;
import com.admin.server.business.workorder.application.dto.view.TicketView;
import com.admin.server.common.core.PageResult;
import com.admin.server.shared.domain.model.Actor;

import java.util.List;

/**
 * 工单读模型端口。
 *
 * <p>应用层只依赖本接口，具体 SQL 投影与组织范围翻译由 infrastructure 实现。</p>
 */
public interface TicketReadPort {

    PageResult<TicketView> page(TicketPageCriteria criteria, Actor actor, DataScopePort.Scope scope);

    PageResult<TicketView> pageDeleted(TicketPageCriteria criteria);

    TicketView findById(Long id);

    List<TicketCommentView> listComments(Long ticketId);

    List<TicketAttachmentView> listAttachments(Long ticketId);
}
