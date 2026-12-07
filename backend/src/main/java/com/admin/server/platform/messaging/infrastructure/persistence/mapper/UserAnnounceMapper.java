package com.admin.server.platform.messaging.infrastructure.persistence.mapper;

import com.admin.server.platform.messaging.infrastructure.persistence.po.AnnounceMyRow;
import com.admin.server.platform.messaging.infrastructure.persistence.po.UserAnnounceDO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface UserAnnounceMapper extends BaseMapper<UserAnnounceDO> {

    /**
     * 未读通知数。
     *
     * <p>必须与「我的通知」列表口径一致：公告被逻辑删除或退回未发布后，
     * {@code sys_user_announce} 中的投递记录仍会保留（用于回收站恢复），
     * 但不应继续计入未读角标。
     */
    @Select("""
            SELECT COUNT(*)
            FROM sys_user_announce ua
            INNER JOIN sys_announce a ON a.id = ua.announce_id
            WHERE ua.user_id = #{userId}
              AND ua.is_read = 0
              AND a.deleted = 0
              AND a.status = 1
            """)
    long countUnread(Long userId);

    /**
     * 我的通知分页：联表只取「已发布且未逻辑删除」的通知。
     *
     * <p>在 SQL 层完成过滤，保证分页总数与列表内容一致；
     * 若先按投递记录分页再在内存中丢弃失效公告，会出现 total 大于实际条目的假分页。
     */
    @Select({
            "<script>",
            "SELECT a.id, a.title, a.content, a.notice_type AS noticeType, a.status,",
            "       a.create_by AS createBy, a.create_name AS createName, a.create_time AS createTime,",
            "       ua.is_read AS isRead, ua.read_time AS readTime",
            "FROM sys_user_announce ua",
            "INNER JOIN sys_announce a ON a.id = ua.announce_id",
            "WHERE ua.user_id = #{userId}",
            "  AND a.deleted = 0",
            "  AND a.status = 1",
            "<if test='isRead != null'>",
            "  AND ua.is_read = #{isRead}",
            "</if>",
            "ORDER BY ua.create_time DESC",
            "</script>"
    })
    IPage<AnnounceMyRow> selectMyPage(Page<AnnounceMyRow> page,
            @Param("userId") Long userId, @Param("isRead") Integer isRead);

    @Delete("DELETE FROM sys_user_announce WHERE announce_id = #{announceId}")
    int deletePhysicalByAnnounceId(@Param("announceId") Long announceId);

    @Select("SELECT user_id FROM sys_user_announce WHERE announce_id = #{announceId}")
    List<Long> selectUserIdsByAnnounceId(@Param("announceId") Long announceId);

    /** 反查某用户已收到的通知 ID（发布时投递进 sys_user_announce 的即为该用户可见范围） */
    @Select("SELECT announce_id FROM sys_user_announce WHERE user_id = #{userId}")
    List<Long> selectAnnounceIdsByUserId(@Param("userId") Long userId);

    /**
     * 批量新增用户-通知关联。仅写入发布时设置的字段（user_id、announce_id、is_read、create_time），
     * read_time 保持 NULL（未读时无阅读时间），与逐条 insert 行为一致。
     */
    @Insert("""
            <script>
            INSERT INTO sys_user_announce (user_id, announce_id, is_read, create_time) VALUES
            <foreach collection="list" item="ua" separator=",">
              (#{ua.userId}, #{ua.announceId}, #{ua.isRead}, #{ua.createTime})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("list") List<UserAnnounceDO> records);
}
