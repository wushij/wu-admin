package com.admin.server.platform.security.application;

import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.crypto.Sm4CryptoBridge;
import com.admin.server.framework.security.core.util.Sm4GcmUtil;
import com.admin.server.platform.security.infrastructure.persistence.mapper.SecurityKeyVersionMapper;
import com.admin.server.platform.security.infrastructure.persistence.po.SecurityKeyVersionDO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 数据加密密钥查询服务测试。
 *
 * <p>覆盖三条关键行为：版本化密钥正常解密、吊销的密钥绝不可用（也不回退静态密钥）、
 * 数据库无版本化密钥时才回退静态密钥。</p>
 */
@DisplayName("数据加密密钥查询服务")
class SecurityKeyQueryServiceTest {

    private static final String ALIAS = "db-storage-key";
    private static final String PLATFORM_KEY = "platform-key-16b";
    private static final String DATA_KEY = "data-key-16bytes";

    private SecurityKeyVersionMapper mapper;
    private SecurityCryptoProperties properties;
    private SecurityKeyQueryService service;

    @BeforeEach
    void setUp() {
        mapper = mock(SecurityKeyVersionMapper.class);
        properties = mock(SecurityCryptoProperties.class);
        when(properties.resolveDbStorageKey16()).thenReturn(PLATFORM_KEY);
        service = new SecurityKeyQueryService(mapper, properties);
    }

    @Test
    @DisplayName("版本化密钥：解密密钥材料并返回明文密钥")
    void resolvesVersionedKey() throws Exception {
        when(mapper.selectByAliasAndVersion(ALIAS, 2)).thenReturn(record(2, DATA_KEY, "ACTIVE"));

        assertEquals(DATA_KEY, service.resolveDataKey16(ALIAS, 2));
    }

    @Test
    @DisplayName("配置独立 master-kek 后优先用 KEK 解封，同时兼容存量 db-storage-key 密文")
    void decryptsWithDedicatedMasterKekAndLegacyDbKey() throws Exception {
        String masterKek = "master-kek-16byt";
        when(properties.resolveMasterKekCandidates16()).thenReturn(List.of(masterKek, PLATFORM_KEY));

        SecurityKeyVersionDO v3 = new SecurityKeyVersionDO();
        v3.setKeyAlias(ALIAS);
        v3.setKeyVersion(3);
        v3.setStatus("ACTIVE");
        v3.setKeyMaterial(Sm4GcmUtil.encryptToBase64(masterKek, DATA_KEY));
        when(mapper.selectByAliasAndVersion(ALIAS, 3)).thenReturn(v3);

        // 新版本用 master-kek 解封
        assertEquals(DATA_KEY, service.resolveDataKey16(ALIAS, 3));
        // 存量版本仍可用候选里的 db-storage-key 解封
        when(mapper.selectByAliasAndVersion(ALIAS, 2)).thenReturn(record(2, DATA_KEY, "DEPRECATED"));
        assertEquals(DATA_KEY, service.resolveDataKey16(ALIAS, 2));
    }

    @Test
    @DisplayName("吊销的密钥：返回空且不回退静态密钥，也不缓存")
    void revokedKeyIsNeverUsable() {
        when(mapper.selectByAliasAndVersion(ALIAS, 1)).thenReturn(record(1, DATA_KEY, "REVOKED"));

        assertNull(service.resolveDataKey16(ALIAS, 1),
                "吊销的密钥即使被密文引用也不能再用，更不能回退到静态密钥让吊销形同虚设");
        // 吊销结果不缓存：每次都重新查库，管理员解除吊销后能立即恢复
        assertNull(service.resolveDataKey16(ALIAS, 1));
        verify(mapper, times(2)).selectByAliasAndVersion(ALIAS, 1);
    }

    @Test
    @DisplayName("数据库无版本化密钥时回退静态密钥（升级过渡路径）")
    void fallsBackToStaticKey() {
        when(mapper.selectByAliasAndVersion(anyString(), anyInt())).thenReturn(null);

        assertEquals(PLATFORM_KEY, service.resolveDataKey16(ALIAS, 1));
    }

    @Test
    @DisplayName("候选密钥列表包含当前版本与数据库中的历史版本")
    void candidatesIncludeHistoricalVersions() throws Exception {
        String historical = "old-data-key-16b";
        when(mapper.selectByAliasAndVersion(ALIAS, 2)).thenReturn(record(2, DATA_KEY, "ACTIVE"));
        SecurityKeyVersionDO deprecated = record(1, historical, "DEPRECATED");
        when(mapper.selectUsableByAlias(ALIAS)).thenReturn(java.util.List.of(
                record(2, DATA_KEY, "ACTIVE"), deprecated));
        when(properties.resolvePreviousDbStorageKeys16()).thenReturn(java.util.List.of());

        java.util.List<String> candidates = service.resolveDataKeyCandidates(ALIAS, 2);

        assertEquals(DATA_KEY, candidates.get(0), "当前版本必须排在首位");
        assertEquals(historical, candidates.get(1), "历史版本必须作为候选保留，否则轮换期的旧密文解不开");
    }

    @Test
    @DisplayName("已吊销版本：候选密钥列表为空且 Sm4CryptoBridge 不得通过静态旧密钥绕过吊销")
    void revokedVersionCannotBeBypassedByPreviousStaticKeys() throws Exception {
        String revokedKey = "revoked-key-16bt";
        when(mapper.selectByAliasAndVersion(ALIAS, 1)).thenReturn(record(1, revokedKey, "REVOKED"));
        when(properties.resolvePreviousDbStorageKeys16()).thenReturn(List.of(revokedKey));
        when(properties.isDbEncryptEnabled()).thenReturn(true);

        // 1. 候选密钥列表必须为空
        assertTrue(service.isKeyRevoked(ALIAS, 1));
        assertTrue(service.resolveDataKeyCandidates(ALIAS, 1).isEmpty(),
                "已吊销版本不得继续返回静态旧密钥或其他候选密钥");

        // 2. 用该旧密钥加密出一条带内嵌版本号 v1 的密文，通过 Sm4CryptoBridge 解密必须被短路拒绝
        String cipher = Sm4CryptoBridge.CIPHER_PREFIX + "v1:"
                + Sm4GcmUtil.encryptToBase64(Sm4GcmUtil.resolveKeyBytes(revokedKey), "13800138000");
        Sm4CryptoBridge bridge = new Sm4CryptoBridge(properties, service);
        bridge.init();
        assertNull(Sm4CryptoBridge.decrypt(cipher),
                "即使配置文件 previous-keys 仍保留旧密钥，已吊销版本的密文也必须拒绝解密");
    }

    @Test
    @DisplayName("查库瞬断回退静态密钥时不写入缓存，DB 恢复后立即感知已吊销版本")
    void dbFailureFallbackIsNotCached() {
        when(mapper.selectByAliasAndVersion(ALIAS, 1))
                .thenThrow(new RuntimeException("DB connection timeout"))
                .thenReturn(record(1, DATA_KEY, "REVOKED"));

        // 第一次查库异常：临时回退静态密钥，但不得写进 3 秒缓存
        assertEquals(PLATFORM_KEY, service.resolveDataKey16(ALIAS, 1));
        // 紧接着第二次调用（DB 已恢复且 v1 为 REVOKED）：必须立即命中数据库并返回 null
        assertNull(service.resolveDataKey16(ALIAS, 1),
                "查库异常回退结果不应被缓存，恢复后必须立即识别已吊销状态");
    }

    /** 构造一条密钥记录：密钥材料用平台主密钥加密存储 */
    private SecurityKeyVersionDO record(int version, String keyMaterial, String status) {
        SecurityKeyVersionDO record = new SecurityKeyVersionDO();
        record.setKeyAlias(ALIAS);
        record.setKeyVersion(version);
        record.setStatus(status);
        try {
            record.setKeyMaterial(Sm4GcmUtil.encryptToBase64(
                    Sm4GcmUtil.resolveKeyBytes(PLATFORM_KEY), keyMaterial));
        } catch (Exception e) {
            throw new IllegalStateException("构造测试密钥材料失败", e);
        }
        return record;
    }
}
