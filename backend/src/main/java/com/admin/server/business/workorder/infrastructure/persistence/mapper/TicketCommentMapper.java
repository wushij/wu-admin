package com.admin.server.business.workorder.infrastructure.persistence.mapper;

import com.admin.server.business.workorder.infrastructure.persistence.po.TicketCommentPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 工单评论 Mapper。
 */
@Mapper
public interface TicketCommentMapper extends BaseMapper<TicketCommentPO> {

    @Update("UPDATE sys_ticket_comment SET deleted = 0, update_time = NOW() WHERE ticket_id = #{ticketId}")
    int restoreByTicketId(@Param("ticketId") Long ticketId);

    @Delete("DELETE FROM sys_ticket_comment WHERE ticket_id = #{ticketId}")
    int deletePhysicalByTicketId(@Param("ticketId") Long ticketId);
}
