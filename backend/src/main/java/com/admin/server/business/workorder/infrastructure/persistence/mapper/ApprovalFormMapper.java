package com.admin.server.business.workorder.infrastructure.persistence.mapper;

import com.admin.server.business.workorder.infrastructure.persistence.po.ApprovalFormPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 审批单 Mapper。
 */
@Mapper
public interface ApprovalFormMapper extends BaseMapper<ApprovalFormPO> {

    @Select({
            "<script>",
            "SELECT * FROM sys_approval_form",
            "WHERE deleted = 1",
            "<if test='title != null and title != \"\"'>",
            "  AND title LIKE CONCAT('%', #{title}, '%')",
            "</if>",
            "<if test='formType != null and formType != \"\"'>",
            "  AND form_type = #{formType}",
            "</if>",
            "<if test='status != null and status != \"\"'>",
            "  AND status = #{status}",
            "</if>",
            "<if test='deptIds != null'>",
            "  AND (",
            "    1 = 0",
            "    <if test='currentUserId != null'>",
            "      OR applicant_user_id = #{currentUserId} OR approver_user_id = #{currentUserId}",
            "    </if>",
            "    <if test='canHandleRegister'>",
            "      OR form_type = 'REGISTER'",
            "    </if>",
            "    <if test='deptIds.size() > 0'>",
            "      OR applicant_user_id IN (SELECT id FROM sys_user WHERE deleted = 0 AND dept_id IN",
            "            <foreach collection='deptIds' item='visibleDeptId' open='(' separator=',' close=')'>#{visibleDeptId}</foreach>)",
            "      OR approver_user_id IN (SELECT id FROM sys_user WHERE deleted = 0 AND dept_id IN",
            "            <foreach collection='deptIds' item='visibleDeptId' open='(' separator=',' close=')'>#{visibleDeptId}</foreach>)",
            "    </if>",
            "  )",
            "</if>",
            "ORDER BY update_time DESC",
            "</script>"
    })
    IPage<ApprovalFormPO> selectDeletedPage(Page<ApprovalFormPO> page,
                                            @Param("title") String title,
                                            @Param("formType") String formType,
                                            @Param("status") String status,
                                            @Param("deptIds") List<Long> deptIds,
                                            @Param("canHandleRegister") boolean canHandleRegister,
                                            @Param("currentUserId") Long currentUserId);

    @Select("SELECT * FROM sys_approval_form WHERE id = #{id} AND deleted = 1")
    ApprovalFormPO selectDeletedById(@Param("id") Long id);

    @Update("UPDATE sys_approval_form SET deleted = 0, update_time = NOW() WHERE id = #{id} AND deleted = 1")
    int restoreById(@Param("id") Long id);

    @Delete("DELETE FROM sys_approval_form WHERE id = #{id} AND deleted = 1")
    int deletePhysicalById(@Param("id") Long id);

    /** 回收站记录数（供回收中心汇总） */
    @Select("SELECT COUNT(*) FROM sys_approval_form WHERE deleted = 1")
    long countDeleted();
}
