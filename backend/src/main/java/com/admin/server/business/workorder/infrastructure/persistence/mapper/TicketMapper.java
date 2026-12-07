package com.admin.server.business.workorder.infrastructure.persistence.mapper;

import com.admin.server.business.workorder.infrastructure.persistence.po.TicketPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 工单 Mapper：纯 SQL，不含业务判断。
 *
 * <p>回收站相关方法必须手写 SQL：MyBatis-Plus 的 {@code @TableLogic} 会自动追加
 * {@code deleted = 0}，导致常规查询查不到已删除记录、{@code updateById} 无法恢复。</p>
 */
@Mapper
public interface TicketMapper extends BaseMapper<TicketPO> {

    @Select({
            "<script>",
            "SELECT * FROM sys_ticket",
            "WHERE deleted = 1",
            "<if test='title != null and title != \"\"'>",
            "  AND title LIKE CONCAT('%', #{title}, '%')",
            "</if>",
            "<if test='status != null and status != \"\"'>",
            "  AND status = #{status}",
            "</if>",
            "<if test='priority != null and priority != \"\"'>",
            "  AND priority = #{priority}",
            "</if>",
            "ORDER BY update_time DESC",
            "</script>"
    })
    IPage<TicketPO> selectDeletedPage(Page<TicketPO> page,
                                      @Param("title") String title,
                                      @Param("status") String status,
                                      @Param("priority") String priority);

    @Update("UPDATE sys_ticket SET deleted = 0, update_time = NOW() WHERE id = #{id} AND deleted = 1")
    int restoreById(@Param("id") Long id);

    /** 按 ID 查询已逻辑删除的工单（绕过 @TableLogic），供恢复/彻底删除前做可见性校验 */
    @Select("SELECT * FROM sys_ticket WHERE id = #{id} AND deleted = 1")
    TicketPO selectDeletedById(@Param("id") Long id);

    @Delete("DELETE FROM sys_ticket WHERE id = #{id} AND deleted = 1")
    int deletePhysicalById(@Param("id") Long id);

    @Select("SELECT id FROM sys_ticket WHERE deleted = 1 AND update_time < #{cutoff} LIMIT #{limit}")
    List<Long> selectExpiredRecycleIds(@Param("cutoff") LocalDateTime cutoff, @Param("limit") int limit);

    /** 回收站记录数（供回收中心汇总） */
    @Select("SELECT COUNT(*) FROM sys_ticket WHERE deleted = 1")
    long countDeleted();
}
