package com.admin.server.platform.iam.infrastructure.persistence.mapper;

import com.admin.server.platform.iam.infrastructure.persistence.po.DeptDO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Delete;

@Mapper
public interface DeptMapper extends BaseMapper<DeptDO> {
    @Select({
            "<script>",
            "SELECT * FROM sys_dept",
            "WHERE deleted = 1",
            "<if test='name != null and name != \"\"'>",
            "  AND name LIKE CONCAT('%', #{name}, '%')",
            "</if>",
            "<if test='status != null'>",
            "  AND status = #{status}",
            "</if>",
            "<if test='deptIds != null'>",
            "  <choose>",
            "    <when test='deptIds.size() > 0'>",
            "      AND id IN",
            "      <foreach collection='deptIds' item='visibleDeptId' open='(' separator=',' close=')'>#{visibleDeptId}</foreach>",
            "    </when>",
            "    <otherwise>AND 1 = 0</otherwise>",
            "  </choose>",
            "</if>",
            "ORDER BY update_time DESC",
            "</script>"
    })
    IPage<DeptDO> selectDeletedPage(Page<DeptDO> page,
                                    @Param("name") String name,
                                    @Param("status") Integer status,
                                    @Param("deptIds") java.util.List<Long> deptIds);

    @Select("SELECT * FROM sys_dept WHERE id = #{id} AND deleted = 1")
    DeptDO selectDeletedById(@Param("id") Long id);

    @Update("UPDATE sys_dept SET deleted = 0, update_time = NOW() WHERE id = #{id} AND deleted = 1")
    int restoreById(@Param("id") Long id);

    @Delete("DELETE FROM sys_dept WHERE id = #{id} AND deleted = 1")
    int deletePhysicalById(@Param("id") Long id);
}
