package com.admin.server.business.workorder.application.port;

import com.admin.server.business.workorder.application.dto.ApprovalPageCriteria;
import com.admin.server.business.workorder.application.dto.view.ApprovalFormView;
import com.admin.server.business.workorder.application.dto.view.ApprovalRecordView;
import com.admin.server.common.core.PageResult;
import com.admin.server.shared.domain.model.Actor;

import java.util.List;

/**
 * 审批单读模型端口。
 *
 * <p>应用层只依赖本接口，具体 SQL 投影与组织范围翻译由 infrastructure 实现。</p>
 */
public interface ApprovalReadPort {

    PageResult<ApprovalFormView> page(ApprovalPageCriteria criteria, Actor actor, DataScopePort.Scope scope);

    PageResult<ApprovalFormView> pageDeleted(ApprovalPageCriteria criteria, Actor actor, DataScopePort.Scope scope);

    ApprovalFormView findById(Long id);

    PageResult<ApprovalFormView> exportPage(int pageNo, int pageSize, String title,
                                            String formType, String status,
                                            boolean canQueryAll, Long userId);

    long countPending(Long approverUserId, boolean includeRegister);

    List<ApprovalRecordView> listRecords(Long formId);
}
