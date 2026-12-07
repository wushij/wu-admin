package com.admin.server.platform.security.infrastructure.persistence.mapper;

import com.admin.server.platform.security.infrastructure.persistence.po.SecurityKeyVersionDO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 数据加密密钥版本 Mapper。
 */
@Mapper
public interface SecurityKeyVersionMapper extends BaseMapper<SecurityKeyVersionDO> {

    /**
     * 查询指定别名下处于 ACTIVE 状态的密钥版本（同一别名应保证最多一条 ACTIVE）。
     */
    @Select("SELECT * FROM sys_security_key_version "
            + "WHERE key_alias = #{alias} AND status = 'ACTIVE' AND deleted = 0 "
            + "ORDER BY key_version DESC LIMIT 1")
    SecurityKeyVersionDO selectActiveByAlias(@Param("alias") String alias);

    /**
     * 查询指定别名 + 版本号的密钥记录（不区分状态，吊销状态由调用方判定）。
     */
    @Select("SELECT * FROM sys_security_key_version "
            + "WHERE key_alias = #{alias} AND key_version = #{version} AND deleted = 0 LIMIT 1")
    SecurityKeyVersionDO selectByAliasAndVersion(@Param("alias") String alias, @Param("version") int version);

    /**
     * 查询指定别名下全部可用密钥（ACTIVE + DEPRECATED），按版本号倒序。
     * <p>用于密文未内嵌版本号时的逐个尝试解密。</p>
     */
    @Select("SELECT * FROM sys_security_key_version "
            + "WHERE key_alias = #{alias} AND status IN ('ACTIVE', 'DEPRECATED') AND deleted = 0 "
            + "ORDER BY key_version DESC")
    List<SecurityKeyVersionDO> selectUsableByAlias(@Param("alias") String alias);
}
