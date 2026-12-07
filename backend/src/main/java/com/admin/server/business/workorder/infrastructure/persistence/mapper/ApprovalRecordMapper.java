package com.admin.server.business.workorder.infrastructure.persistence.mapper;

import com.admin.server.business.workorder.infrastructure.persistence.po.ApprovalRecordPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 审批流转记录 Mapper。
 */
@Mapper
public interface ApprovalRecordMapper extends BaseMapper<ApprovalRecordPO> {

    @Update("UPDATE sys_approval_record SET deleted = 0, update_time = NOW() WHERE form_id = #{formId}")
    int restoreByFormId(@Param("formId") Long formId);

    @Delete("DELETE FROM sys_approval_record WHERE form_id = #{formId}")
    int deletePhysicalByFormId(@Param("formId") Long formId);
}
