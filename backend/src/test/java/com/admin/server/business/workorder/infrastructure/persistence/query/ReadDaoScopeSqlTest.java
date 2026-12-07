package com.admin.server.business.workorder.infrastructure.persistence.query;

import com.admin.server.business.workorder.application.dto.ApprovalPageCriteria;
import com.admin.server.business.workorder.application.dto.TicketPageCriteria;
import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.application.visibility.ApprovalVisibilityRules;
import com.admin.server.business.workorder.application.visibility.TicketVisibilityRules;
import com.admin.server.business.workorder.domain.model.ApprovalForm;
import com.admin.server.business.workorder.domain.model.ApprovalNo;
import com.admin.server.business.workorder.domain.model.ApprovalStatus;
import com.admin.server.business.workorder.domain.model.Assignee;
import com.admin.server.business.workorder.domain.model.Ticket;
import com.admin.server.business.workorder.domain.model.TicketId;
import com.admin.server.business.workorder.domain.model.TicketNo;
import com.admin.server.business.workorder.domain.model.TicketPriority;
import com.admin.server.business.workorder.domain.model.TicketStatus;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.ApprovalFormMapper;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.ApprovalRecordMapper;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.TicketAttachmentMapper;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.TicketCommentMapper;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.TicketMapper;
import com.admin.server.business.workorder.infrastructure.persistence.po.ApprovalFormPO;
import com.admin.server.business.workorder.infrastructure.persistence.po.TicketPO;
import com.admin.server.shared.domain.model.Actor;
import com.admin.server.testsupport.MybatisLambdaTestBase;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 验证工单与审批读模型的 MyBatis-Plus 占位符绑定、多角色数据范围与可见性一致性。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TicketReadDao / ApprovalReadDao SQL 占位符与可见性")
class ReadDaoScopeSqlTest extends MybatisLambdaTestBase {

    @Mock
    private TicketMapper ticketMapper;
    @Mock
    private TicketCommentMapper ticketCommentMapper;
    @Mock
    private TicketAttachmentMapper ticketAttachmentMapper;
    @Mock
    private ApprovalFormMapper approvalFormMapper;
    @Mock
    private ApprovalRecordMapper approvalRecordMapper;
    @Mock
    private IdentityPort identityPort;
    @Mock
    private ApprovalVisibilityRules approvalVisibilityRules;

    private TicketReadDao ticketReadDao;
    private ApprovalReadDao approvalReadDao;

    @BeforeAll
    static void initTicketPoTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TicketPO.class);
    }

    @BeforeEach
    void setUp() {
        ticketReadDao = new TicketReadDao(ticketMapper, ticketCommentMapper, ticketAttachmentMapper, identityPort);
        approvalReadDao = new ApprovalReadDao(approvalFormMapper, approvalRecordMapper, identityPort, approvalVisibilityRules);
    }

    @Test
    @DisplayName("TicketReadDao.page：exists 部门 IN 必须生成 MP 参数占位符而非原始 '?'")
    @SuppressWarnings("unchecked")
    void ticketPage_bindsIndexedPlaceholdersForDeptIds() {
        when(ticketMapper.selectPage(any(Page.class), any(LambdaQueryWrapper.class)))
                .thenReturn(new Page<TicketPO>());

        Actor actor = new Actor(10L, "zhangsan", "张三", false);
        DataScopePort.Scope scope = new DataScopePort.Scope(false, true, List.of(101L, 102L), 10L, 101L);

        ticketReadDao.page(new TicketPageCriteria(1, 10, null, null, null, null, false, null, null), actor, scope);

        ArgumentCaptor<LambdaQueryWrapper<TicketPO>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(ticketMapper).selectPage(any(Page.class), captor.capture());
        LambdaQueryWrapper<TicketPO> wrapper = captor.getValue();

        String sqlSegment = wrapper.getSqlSegment();
        assertFalse(sqlSegment.contains("?"), "不允许残留未绑定 '?' 占位符: " + sqlSegment);
        assertFalse(sqlSegment.contains("{0}"), "不允许残留未替换的 '{0}' 占位符: " + sqlSegment);
        assertTrue(sqlSegment.contains("MPGENVAL"), "必须绑定 MP 参数占位符: " + sqlSegment);
        assertTrue(sqlSegment.contains("EXISTS"), "缺少部门存在性子查询: " + sqlSegment);
        assertTrue(wrapper.getParamNameValuePairs().containsValue(101L));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(102L));
    }

    @Test
    @DisplayName("ApprovalReadDao.page：申请人/审批人两个 exists 均正确绑定部门参数")
    @SuppressWarnings("unchecked")
    void approvalPage_bindsIndexedPlaceholdersForDeptIds() {
        when(approvalFormMapper.selectPage(any(Page.class), any(LambdaQueryWrapper.class)))
                .thenReturn(new Page<ApprovalFormPO>());

        Actor actor = new Actor(10L, "zhangsan", "张三", false);
        DataScopePort.Scope scope = new DataScopePort.Scope(false, false, List.of(201L, 202L, 203L), 10L, 201L);

        approvalReadDao.page(new ApprovalPageCriteria(1, 10, null, null, null), actor, scope);

        ArgumentCaptor<LambdaQueryWrapper<ApprovalFormPO>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(approvalFormMapper).selectPage(any(Page.class), captor.capture());
        LambdaQueryWrapper<ApprovalFormPO> wrapper = captor.getValue();

        String sqlSegment = wrapper.getSqlSegment();
        assertFalse(sqlSegment.contains("?"), "不允许残留未绑定 '?' 占位符: " + sqlSegment);
        assertFalse(sqlSegment.contains("{0}"), "不允许残留未替换的 '{0}' 占位符: " + sqlSegment);
        assertTrue(sqlSegment.contains("MPGENVAL"), "必须绑定 MP 参数占位符: " + sqlSegment);
        assertTrue(wrapper.getParamNameValuePairs().containsValue(201L));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(202L));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(203L));
    }

    @Test
    @DisplayName("ApprovalReadDao.pageDeleted：仅本人角色传空集合但不传 null，保留注册审核权限标识")
    @SuppressWarnings("unchecked")
    void approvalPageDeleted_passesNonNullEmptyListAndRegisterFlag() {
        when(approvalFormMapper.selectDeletedPage(any(Page.class), any(), any(), any(), any(), anyBoolean(), anyLong()))
                .thenReturn(new Page<ApprovalFormPO>());
        when(approvalVisibilityRules.canHandleRegisterForm(10L)).thenReturn(true);

        Actor actor = new Actor(10L, "zhangsan", "张三", false);
        DataScopePort.Scope selfOnlyScope = new DataScopePort.Scope(false, true, List.of(), 10L, 100L);

        approvalReadDao.pageDeleted(new ApprovalPageCriteria(1, 10, null, null, null), actor, selfOnlyScope);

        verify(approvalFormMapper).selectDeletedPage(
                any(Page.class), any(), any(), any(), eq(List.of()), eq(true), eq(10L));
    }

    @Test
    @DisplayName("可见性口径：selfOnly=true 且有部门范围时，部门内他人单据可见，部门外不可见")
    void visibilityRules_multiRoleUnionMatchesSqlSemantics() {
        when(identityPort.getUser(30L)).thenReturn(new IdentityPort.UserInfo(30L, "li", "李", 101L, true));
        when(identityPort.getUser(40L)).thenReturn(new IdentityPort.UserInfo(40L, "wang", "王", 999L, true));

        TicketVisibilityRules ticketRules = new TicketVisibilityRules(identityPort);
        Actor actor = new Actor(10L, "zhangsan", "张三", false);
        DataScopePort.Scope unionScope = new DataScopePort.Scope(false, true, List.of(101L), 10L, 101L);

        Ticket inDept = Ticket.restore(TicketId.of(1L), TicketNo.of("TK1"), "部门内", null,
                TicketPriority.MEDIUM, TicketStatus.OPEN, 30L, Assignee.of(50L),
                null, null, null, null, 0L);
        Ticket outDept = Ticket.restore(TicketId.of(2L), TicketNo.of("TK2"), "部门外", null,
                TicketPriority.MEDIUM, TicketStatus.OPEN, 40L, Assignee.of(50L),
                null, null, null, null, 0L);

        assertTrue(ticketRules.canSee(inDept, actor, unionScope));
        assertFalse(ticketRules.canSee(outDept, actor, unionScope));

        ApprovalVisibilityRules approvalRules = new ApprovalVisibilityRules(identityPort, () -> List.of());
        ApprovalForm formInDept = ApprovalForm.restore(1L, ApprovalNo.of("AP1"), "GENERAL", "部门内审批",
                null, ApprovalStatus.SUBMITTED, 30L, 50L, null, null, null);
        ApprovalForm formOutDept = ApprovalForm.restore(2L, ApprovalNo.of("AP2"), "GENERAL", "部门外审批",
                null, ApprovalStatus.SUBMITTED, 40L, 50L, null, null, null);
        assertEquals(true, approvalRules.canSee(formInDept, actor, unionScope));
        assertEquals(false, approvalRules.canSee(formOutDept, actor, unionScope));
    }

    /**
     * 4 角色 × 3 组织范围穷举：列表 SQL 条件与详情 {@code canSee} 必须给出同一结论。
     *
     * <p>角色维度对应 {@code TicketAccessPolicy} 的四条短路规则（超管/创建人/处理人/无关用户），
     * 组织维度对应数据范围的三种形态（全部/部门集合/仅本人且无部门）。</p>
     */
    @ParameterizedTest(name = "[{index}] {0} × {1} → 可见={4}")
    @MethodSource("visibilityMatrix")
    @DisplayName("可见性口径穷举：列表 SQL 与详情判定一致")
    @SuppressWarnings("unchecked")
    void visibilityMatrix_sqlAndRulesStayAligned(String role, String scopeType,
                                                 DataScopePort.Scope scope, Actor actor, boolean expected) {
        when(ticketMapper.selectPage(any(Page.class), any(LambdaQueryWrapper.class)))
                .thenReturn(new Page<TicketPO>());
        // 创建人 30 归属部门 101；部分组合会因角色短路而不查用户，故用 lenient
        lenient().when(identityPort.getUser(30L))
                .thenReturn(new IdentityPort.UserInfo(30L, "li", "李", 101L, true));

        ticketReadDao.page(new TicketPageCriteria(1, 10, null, null, null, null, false, null, null), actor, scope);

        ArgumentCaptor<LambdaQueryWrapper<TicketPO>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(ticketMapper).selectPage(any(Page.class), captor.capture());
        String sql = captor.getValue().getSqlSegment();

        boolean unrestricted = "SUPER_ADMIN".equals(role) || "ALL".equals(scopeType);
        if (unrestricted) {
            assertFalse(sql.contains("creator_user_id"), "超管或全部范围不应追加可见性条件: " + sql);
        } else {
            assertTrue(sql.contains("creator_user_id"), "非超管必须追加创建人条件: " + sql);
            assertEquals("DEPT".equals(scopeType), sql.contains("EXISTS"),
                    "只有部门范围才应追加部门 EXISTS 子查询: " + sql);
        }

        Ticket ticket = Ticket.restore(TicketId.of(1L), TicketNo.of("TK1"), "矩阵工单", null,
                TicketPriority.MEDIUM, TicketStatus.OPEN, 30L, Assignee.of(50L),
                null, null, null, null, 0L);
        TicketVisibilityRules rules = new TicketVisibilityRules(identityPort);
        assertEquals(expected, rules.canSee(ticket, actor, scope));
    }

    static Stream<Arguments> visibilityMatrix() {
        Actor admin = new Actor(1L, "admin", "超管", true);
        Actor creator = new Actor(30L, "li", "李", false);
        Actor assignee = new Actor(50L, "wang", "王", false);
        Actor stranger = new Actor(10L, "zhangsan", "张三", false);
        DataScopePort.Scope all = new DataScopePort.Scope(true, false, List.of(), 10L, 100L);
        DataScopePort.Scope dept = new DataScopePort.Scope(false, false, List.of(101L), 10L, 101L);
        DataScopePort.Scope none = new DataScopePort.Scope(false, true, List.of(), 10L, 101L);
        return Stream.of(
                Arguments.of("SUPER_ADMIN", "ALL", all, admin, true),
                Arguments.of("SUPER_ADMIN", "DEPT", dept, admin, true),
                Arguments.of("SUPER_ADMIN", "NONE", none, admin, true),
                Arguments.of("CREATOR", "ALL", all, creator, true),
                Arguments.of("CREATOR", "DEPT", dept, creator, true),
                Arguments.of("CREATOR", "NONE", none, creator, true),
                Arguments.of("ASSIGNEE", "ALL", all, assignee, true),
                Arguments.of("ASSIGNEE", "DEPT", dept, assignee, true),
                Arguments.of("ASSIGNEE", "NONE", none, assignee, true),
                Arguments.of("STRANGER", "ALL", all, stranger, true),
                Arguments.of("STRANGER", "DEPT", dept, stranger, true),
                Arguments.of("STRANGER", "NONE", none, stranger, false)
        );
    }
}
