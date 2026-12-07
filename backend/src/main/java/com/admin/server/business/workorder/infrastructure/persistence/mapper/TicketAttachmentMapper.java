package com.admin.server.business.workorder.infrastructure.persistence.mapper;

import com.admin.server.business.workorder.infrastructure.persistence.po.TicketAttachmentPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 工单附件 Mapper。
 */
@Mapper
public interface TicketAttachmentMapper extends BaseMapper<TicketAttachmentPO> {

    @Update("UPDATE sys_ticket_attachment SET deleted = 0, update_time = NOW() WHERE ticket_id = #{ticketId}")
    int restoreByTicketId(@Param("ticketId") Long ticketId);

    @Delete("DELETE FROM sys_ticket_attachment WHERE ticket_id = #{ticketId}")
    int deletePhysicalByTicketId(@Param("ticketId") Long ticketId);

    /**
     * 查询工单的全部附件（含已逻辑删除的记录，绕过 @TableLogic）。
     *
     * <p>彻底删除工单时附件记录已随删除流程被逻辑删除，必须用本方法才能拿到 storageKey
     * 去清理物理文件，否则会产生永久孤儿文件。</p>
     */
    @Select("SELECT * FROM sys_ticket_attachment WHERE ticket_id = #{ticketId}")
    List<TicketAttachmentPO> selectAllByTicketIdIncludeDeleted(@Param("ticketId") Long ticketId);
}
