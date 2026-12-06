package com.admin.server.framework.security.core.crypto;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * MyBatis-Plus 国密 SM4-GCM 字段级透明加解密 TypeHandler。
 *
 * <p>写入时透明加密并封装版本前缀，读取时自动认证解密还原明文，
 * 业务代码与 VO/DTO 只感知纯明文字符串，对底层密码学运算零侵入。</p>
 *
 * <p><b>安全约束（务必遵守）：</b>
 * <ul>
 *   <li>严禁添加 {@code @Component}、{@code @MappedTypes(String.class)}
 *       或 {@code includeNullJdbcType = true}，否则会被 MyBatis-Plus 自动注册为
 *       全局默认 {@code String} TypeHandler，导致所有普通 SQL 条件参数（如 status、username）
 *       被误加密；</li>
 *   <li>仅允许通过 {@code @TableField(typeHandler = Sm4TypeHandler.class)}
 *       在需要的字段上显式绑定，且该实体必须开启 {@code autoResultMap = true}。</li>
 * </ul></p>
 */
public class Sm4TypeHandler extends BaseTypeHandler<String> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setString(i, Sm4CryptoBridge.encrypt(parameter));
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return Sm4CryptoBridge.decrypt(rs.getString(columnName));
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return Sm4CryptoBridge.decrypt(rs.getString(columnIndex));
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return Sm4CryptoBridge.decrypt(cs.getString(columnIndex));
    }
}
