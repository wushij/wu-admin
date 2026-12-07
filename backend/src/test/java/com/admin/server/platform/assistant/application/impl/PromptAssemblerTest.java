package com.admin.server.platform.assistant.application.impl;

import com.admin.server.platform.config.api.AssistantConfigPort;
import com.admin.server.platform.iam.api.IdentityFacade;
import com.admin.server.platform.iam.api.OrgQueryFacade;
import com.admin.server.platform.iam.api.UserPermissionChangedEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("PromptAssembler 单元测试")
class PromptAssemblerTest {

    private static final long USER_ID = 100L;

    @Mock
    private AssistantConfigPort assistantConfigPort;
    @Mock
    private SystemMenuKnowledgeProvider menuKnowledgeProvider;
    @Mock
    private IdentityFacade identityFacade;
    @Mock
    private OrgQueryFacade orgQueryFacade;
    @Mock
    private KnowledgeRetriever knowledgeRetriever;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    @InjectMocks
    private PromptAssembler promptAssembler;

    @Test
    @DisplayName("assemble：完整三段组装，包含人设、全局知识、菜单、用户上下文、知识库与防注入")
    void assemble_full() {
        when(assistantConfigPort.getAiAnswerScope()).thenReturn("focus");
        when(assistantConfigPort.getAiGlobalKnowledge()).thenReturn("- 系统名称：Admin Platform");
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(anyString())).thenReturn(null);

        IdentityFacade.UserInfo user = new IdentityFacade.UserInfo(
                USER_ID, "zhangsan", "张三", null, 10L, true);
        when(identityFacade.getUserForDisplay(USER_ID)).thenReturn(user);

        OrgQueryFacade.DeptInfo dept = new OrgQueryFacade.DeptInfo(10L, "技术部", 0L, null);
        when(orgQueryFacade.getDept(10L)).thenReturn(dept);

        when(identityFacade.getUserRoleIds(USER_ID)).thenReturn(List.of(1L));
        OrgQueryFacade.RoleInfo role = new OrgQueryFacade.RoleInfo(1L, "管理员", "admin");
        when(orgQueryFacade.listRoles(List.of(1L))).thenReturn(List.of(role));

        when(menuKnowledgeProvider.buildMenuKnowledge(USER_ID)).thenReturn("- 系统管理(用户/角色)");
        when(menuKnowledgeProvider.buildTopLevelOnly(USER_ID)).thenReturn("- 系统管理");

        when(knowledgeRetriever.retrieveReferenceBlock("重置密码")).thenReturn("<knowledge_base>重置密码步骤</knowledge_base>");

        String result = promptAssembler.assemble(USER_ID, "请保持礼貌", "pc", "重置密码", false);

        assertTrue(result.contains("AI wu助手"));
        assertTrue(result.contains("<current_time>"));
        assertTrue(result.contains("当前系统时间："));
        assertTrue(result.contains("ISO 8601 周次"));
        assertTrue(result.contains("<project_knowledge>"));
        assertTrue(result.contains("Admin Platform"));
        assertTrue(result.contains("<menu_structure>"));
        assertTrue(result.contains("<user_context>"));
        assertTrue(result.contains("张三"));
        assertTrue(result.contains("技术部"));
        assertTrue(result.contains("管理员"));
        assertTrue(result.contains("<knowledge_base>"));
        assertTrue(result.contains("请保持礼貌"));
        assertTrue(result.contains("安全声明"));
        assertFalse(result.contains("<web_search_policy>"));

        String withWebSearch = promptAssembler.assemble(USER_ID, "请保持礼貌", "pc", "佛山天气", true);
        assertTrue(withWebSearch.contains("<web_search_policy>"));
    }

    @Test
    @DisplayName("onUserPermissionChanged：处理权限变更事件，清理 Redis 缓存")
    void onUserPermissionChanged_evictsCache() {
        UserPermissionChangedEvent event = new UserPermissionChangedEvent(USER_ID);
        promptAssembler.onUserPermissionChanged(event);
        verify(stringRedisTemplate).delete("ai:user_context:" + USER_ID);
    }
}
