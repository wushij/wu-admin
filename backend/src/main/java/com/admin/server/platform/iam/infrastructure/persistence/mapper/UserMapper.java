package com.admin.server.platform.iam.infrastructure.persistence.mapper;

import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.ResultMap;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface UserMapper extends BaseMapper<UserDO> {

    /**
     * 回收站分页。
     *
     * <p><b>为什么必须显式 {@code @ResultMap}：</b>{@code @TableName(autoResultMap = true)}
     * 只对 MyBatis-Plus 内置方法（selectById / selectPage 等）生效。本方法是手写
     * {@code @Select}，MyBatis 不会自动套用实体上的 {@code @TableField(typeHandler = ...)}，
     * 结果会把 {@code mobile}/{@code email} 的 SM4-GCM 密文原样映射进 DO，
     * 导致回收站页面直接展示 {@code SM4GCM:v1:...}。
     * 引用 MP 为实体生成的 resultMap 即可让 typeHandler 生效。</p>
     *
     * <p>同时显式列出字段而非 {@code SELECT *}，避免后续加列时无意拉取大字段。</p>
     */
    @Select({
            "<script>",
            "SELECT id, username, password, nickname, mobile, mobile_hash, email, email_hash,",
            "       avatar, gender, status, dept_id, remark, create_time, update_time,",
            "       creator, updater, deleted",
            "FROM sys_user",
            "WHERE deleted = 1",
            "<if test='username != null and username != \"\"'>",
            "  AND username LIKE CONCAT('%', #{username}, '%')",
            "</if>",
            "<if test='mobileHashes != null and mobileHashes.size() > 0'>",
            "  AND mobile_hash IN",
            "  <foreach collection='mobileHashes' item='mh' open='(' separator=',' close=')'>#{mh}</foreach>",
            "</if>",
            "<if test='status != null'>",
            "  AND status = #{status}",
            "</if>",
            "<if test='deptId != null'>",
            "  AND dept_id = #{deptId}",
            "</if>",
            "<if test='deptIds != null'>",
            "  <choose>",
            "    <when test='deptIds.size() > 0'>",
            "      AND dept_id IN",
            "      <foreach collection='deptIds' item='visibleDeptId' open='(' separator=',' close=')'>#{visibleDeptId}</foreach>",
            "    </when>",
            "    <otherwise>AND 1 = 0</otherwise>",
            "  </choose>",
            "</if>",
            "<if test='selfUsername != null'>AND username = #{selfUsername}</if>",
            "ORDER BY update_time DESC",
            "</script>"
    })
    @ResultMap("mybatis-plus_UserDO")
    IPage<UserDO> selectDeletedPage(Page<UserDO> page,
                                    @Param("username") String username,
                                    @Param("mobileHashes") List<String> mobileHashes,
                                    @Param("status") Integer status,
                                    @Param("deptId") Long deptId,
                                    @Param("deptIds") List<Long> deptIds,
                                    @Param("selfUsername") String selfUsername);

    /**
     * 按 ID 查回收站记录（含密文列，需 typeHandler 解密）。
     */
    @Select("SELECT id, username, password, nickname, mobile, mobile_hash, email, email_hash, "
            + "avatar, gender, status, dept_id, remark, create_time, update_time, creator, updater, deleted "
            + "FROM sys_user WHERE id = #{id} AND deleted = 1")
    @ResultMap("mybatis-plus_UserDO")
    UserDO selectDeletedById(@Param("id") Long id);

    /**
     * 恢复回收站记录。
     *
     * <p>恢复时若盲索引为空（删除时因唯一键冲突被降级置空），由调用方先回填再恢复。</p>
     */
    @Update("UPDATE sys_user SET deleted = 0, update_time = NOW() WHERE id = #{id} AND deleted = 1")
    int restoreById(@Param("id") Long id);

    @Delete("DELETE FROM sys_user WHERE id = #{id} AND deleted = 1")
    int deletePhysicalById(@Param("id") Long id);

    /**
     * 将已软删除账号的用户名重命名为归档名，释放原用户名供新注册分配全新 {@code user_id}，
     * 防止同名重注册复用旧主键导致新账号横向越权继承前任历史业务数据。
     */
    @Update("UPDATE sys_user SET username = #{archivedUsername}, update_time = NOW() WHERE id = #{id} AND deleted = 1")
    int archiveDeletedUsername(@Param("id") Long id, @Param("archivedUsername") String archivedUsername);

    /**
     * 含已软删记录，用于注册重名判断。
     *
     * <p>同样需要 {@code @ResultMap}，否则取出的 {@code mobile}/{@code email} 是密文，
     * 注册恢复流程里拿去重算盲索引会得到错误哈希。</p>
     */
    @Select("SELECT id, username, password, nickname, mobile, mobile_hash, email, email_hash, "
            + "avatar, gender, status, dept_id, remark, create_time, update_time, creator, updater, deleted "
            + "FROM sys_user WHERE username = #{username} LIMIT 1")
    @ResultMap("mybatis-plus_UserDO")
    UserDO selectByUsernameRaw(@Param("username") String username);

    /**
     * 下拉选项等场景：仅返回启用中的未删除用户，限制条数防止全量加载
     */
    @Select("SELECT id, username, nickname, dept_id, status FROM sys_user "
            + "WHERE deleted = 0 AND status = 1 ORDER BY id ASC LIMIT #{limit}")
    List<UserDO> selectListForOptions(@Param("limit") int limit);

    /**
     * 判断是否存在「同盲索引且已删除」的其他记录。
     *
     * <p>用于删除前预判：{@code uk_mobile_hash(mobile_hash, deleted)} 唯一键下，
     * 同一号码被二次删除会撞唯一键。命中时调用方需把本行盲索引置空。</p>
     */
    @Select("SELECT COUNT(1) FROM sys_user "
            + "WHERE mobile_hash = #{mobileHash} AND deleted = 1 AND id <> #{excludeId}")
    int countDeletedByMobileHash(@Param("mobileHash") String mobileHash,
                                 @Param("excludeId") Long excludeId);

    /**
     * 判断是否存在「同邮箱盲索引且已删除」的其他记录（同上，邮箱维度）。
     */
    @Select("SELECT COUNT(1) FROM sys_user "
            + "WHERE email_hash = #{emailHash} AND deleted = 1 AND id <> #{excludeId}")
    int countDeletedByEmailHash(@Param("emailHash") String emailHash,
                                @Param("excludeId") Long excludeId);
}
