package com.admin.server.platform.iam.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.admin.server.framework.security.core.crypto.Sm4TypeHandler;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.util.Set;

/**
 * 用户表 DO。
 *
 * <p><b>关于 {@code autoResultMap = true}：</b>只有开启后，MyBatis-Plus 才会在查询时
 * 应用 {@code @TableField(typeHandler = ...)} 指定的处理器，把数据库中的密文还原为明文。
 * 未开启时查询结果会直接返回密文字符串。</p>
 *
 * <p><b>关于 PII 字段：</b>{@code mobile} / {@code email} 使用 SM4-GCM 透明加密存储；
 * 同时各自带一个 {@code *_hash} 盲索引列，用于在密文状态下仍能精确检索。
 * 盲索引列由业务层写入（见 {@code BlindIndexService}），不参与自动加解密。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sys_user", autoResultMap = true)
public class UserDO extends BaseDO {
    private String username;
    @JsonIgnore
    private String password;
    private String nickname;

    /** 手机号（SM4-GCM 加密存储） */
    @TableField(typeHandler = Sm4TypeHandler.class)
    private String mobile;

    /** 手机号盲索引（HMAC-SM3，用于密文状态下的精确检索） */
    private String mobileHash;

    /** 邮箱（SM4-GCM 加密存储） */
    @TableField(typeHandler = Sm4TypeHandler.class)
    private String email;

    /** 邮箱盲索引（HMAC-SM3，用于密文状态下的精确检索） */
    private String emailHash;

    private String avatar;
    private Integer status;
    private Long deptId;
    
    /**
     * 部门名称（非数据库字段，用于展示）
     */
    @TableField(exist = false)
    private String deptName;
    
    /**
     * 角色ID列表（非数据库字段，用于展示）
     */
    @TableField(exist = false)
    private Set<Long> roleIds;

    @TableField(exist = false)
    private String postNames;

    @TableField(exist = false)
    private java.util.List<Long> postIds;

    /** 登录失败临时锁定（Redis，非 status 停用） */
    @TableField(exist = false)
    private Boolean loginLocked;

    /** 登录锁定剩余秒数 */
    @TableField(exist = false)
    private Long loginLockRemainSeconds;

    /** 登录失败累计次数（未锁定前） */
    @TableField(exist = false)
    private Integer loginFailCount;

    /** 最近登录 IP（登录日志，非数据库字段） */
    @TableField(exist = false)
    private String loginRecentIp;

    /** 最近登录 IP 是否临时锁定 */
    @TableField(exist = false)
    private Boolean loginIpLocked;

    /** 最近登录 IP 锁定剩余秒数 */
    @TableField(exist = false)
    private Long loginIpLockRemainSeconds;

    /** 最近登录 IP 失败累计次数 */
    @TableField(exist = false)
    private Integer loginIpFailCount;
}
