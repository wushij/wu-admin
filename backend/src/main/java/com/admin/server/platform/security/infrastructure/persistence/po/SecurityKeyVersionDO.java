package com.admin.server.platform.security.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 数据加密密钥版本记录。
 *
 * <p>引入本表的目的是让密钥轮换成为可运营的动作，而不是「改配置 + 全量重加密」的高危操作：
 * 密文自带 {@code v{version}} 前缀，解密时按内嵌版本号精准取到对应密钥，
 * 因此轮换只需新增一行 ACTIVE 记录并把旧行标记为 DEPRECATED，存量密文无需立即迁移。</p>
 *
 * <p>密钥材料本身不落明文：{@code keyMaterial} 存储的是用平台主密钥加密后的密文，
 * 即使数据库被拖库，攻击者也无法直接拿到可用的数据密钥。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_security_key_version")
public class SecurityKeyVersionDO extends BaseDO {

    /** 密钥用途别名，如 edumind-db-key / search-index-key，同一别名下多版本共存 */
    private String keyAlias;

    /** 密钥版本号，从 1 开始递增，密文中内嵌该值 */
    private Integer keyVersion;

    /** 密钥材料（加密存储，不落明文） */
    private String keyMaterial;

    /** 状态：ACTIVE=当前活跃 DEPRECATED=历史可用 REVOKED=已吊销 */
    private String status;

    /** 备注说明，记录轮换原因与操作人 */
    private String remark;
}
