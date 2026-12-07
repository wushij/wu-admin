package com.admin.server.platform.messaging.application;

import com.admin.server.platform.messaging.application.port.MessagingUserPort;
import com.admin.server.platform.messaging.infrastructure.persistence.mapper.AnnounceMapper;
import com.admin.server.platform.messaging.infrastructure.persistence.mapper.AnnounceSendLogMapper;
import com.admin.server.platform.messaging.infrastructure.persistence.mapper.UserAnnounceMapper;
import com.admin.server.platform.messaging.infrastructure.persistence.po.AnnounceMyRow;
import com.admin.server.platform.messaging.infrastructure.push.MessagePushSupport;
import com.admin.server.platform.messaging.interfaces.vo.AnnounceMyVO;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 「我的通知」分页测试：分页必须由联表 SQL 完成，避免已删除公告的投递记录造成角标与列表不一致。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AnnounceService 我的通知分页测试")
class AnnounceServiceMyPageTest {

    private static final long USER_ID = 10L;
    private static final long AUTHOR_ID = 99L;

    @Mock
    private AnnounceMapper announceMapper;
    @Mock
    private UserAnnounceMapper userAnnounceMapper;
    @Mock
    private AnnounceSendLogMapper sendLogMapper;
    @Mock
    private MessagingUserPort userPort;
    @Mock
    private MessagePushSupport messagePushSupport;
    @Mock
    private ObjectMapper objectMapper;

    @InjectMocks
    private AnnounceService announceService;

    @Test
    @DisplayName("myPage：直接使用联表分页结果，total 与列表一致")
    void myPage_mapsJoinedRows() {
        Page<AnnounceMyRow> dbPage = new Page<>(1, 20, 1);
        dbPage.setRecords(List.of(row(5L, 0)));
        when(userAnnounceMapper.selectMyPage(any(), eq(USER_ID), eq(0))).thenReturn(dbPage);
        when(userPort.getUsers(Set.of(AUTHOR_ID)))
                .thenReturn(Map.of(AUTHOR_ID, user(AUTHOR_ID, "作者昵称")));

        Page<AnnounceMyVO> page = announceService.myPage(USER_ID, 1, 20, 0);

        assertEquals(1L, page.getTotal());
        assertEquals(1, page.getRecords().size());
        AnnounceMyVO vo = page.getRecords().get(0);
        assertEquals(5L, vo.getId());
        assertEquals("作者昵称", vo.getCreateName());
        assertEquals(0, vo.getIsRead());
        // 公告的删除/发布过滤必须下沉到 SQL，不能先按投递记录分页再在内存丢弃
        verify(userAnnounceMapper, never()).selectPage(any(), any());
    }

    @Test
    @DisplayName("myPage：无有效通知时返回空页且不查发布人")
    void myPage_emptyPage() {
        when(userAnnounceMapper.selectMyPage(any(), eq(USER_ID), isNull()))
                .thenReturn(new Page<>(1, 20, 0));

        Page<AnnounceMyVO> page = announceService.myPage(USER_ID, 1, 20, null);

        assertEquals(0L, page.getTotal());
        assertTrue(page.getRecords().isEmpty());
        verifyNoInteractions(userPort);
    }

    @Test
    @DisplayName("myPage：发布人资料缺失时回退公告快照名")
    void myPage_fallsBackToSnapshotName() {
        Page<AnnounceMyRow> dbPage = new Page<>(1, 20, 1);
        dbPage.setRecords(List.of(row(5L, 1)));
        when(userAnnounceMapper.selectMyPage(any(), eq(USER_ID), eq(1))).thenReturn(dbPage);
        when(userPort.getUsers(Set.of(AUTHOR_ID))).thenReturn(Map.of());

        Page<AnnounceMyVO> page = announceService.myPage(USER_ID, 1, 20, 1);

        assertEquals("公告快照名", page.getRecords().get(0).getCreateName());
    }

    private static AnnounceMyRow row(long announceId, int isRead) {
        AnnounceMyRow row = new AnnounceMyRow();
        row.setId(announceId);
        row.setTitle("测试通知");
        row.setContent("测试正文");
        row.setNoticeType(1);
        row.setStatus(1);
        row.setCreateBy(AUTHOR_ID);
        row.setCreateName("公告快照名");
        row.setCreateTime(LocalDateTime.of(2026, 12, 6, 10, 0));
        row.setIsRead(isRead);
        return row;
    }

    private static MessagingUserPort.UserInfo user(long id, String nickname) {
        return new MessagingUserPort.UserInfo(id, "author", nickname, null, null, true);
    }
}
