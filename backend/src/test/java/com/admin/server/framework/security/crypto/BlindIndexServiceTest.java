package com.admin.server.framework.security.crypto;

import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.crypto.BlindIndexService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 盲索引服务测试。
 *
 * <p>盲索引是「字段加密后仍可精确检索」的唯一支柱，一旦确定性或归一化出错，
 * 会直接表现为「老用户登录不了」「同一手机号能注册两个账号」。
 * 因此重点验证确定性、归一化一致性与密钥轮换兼容。</p>
 */
@DisplayName("SM3-HMAC 盲索引")
class BlindIndexServiceTest {

    private BlindIndexService blindIndexService;
    private SecurityCryptoProperties properties;

    @BeforeEach
    void setUp() {
        properties = mock(SecurityCryptoProperties.class);
        when(properties.resolveSearchIndexKey()).thenReturn("test-search-index-key-2026");
        when(properties.resolveSearchIndexPreviousKeys()).thenReturn(List.of());
        blindIndexService = new BlindIndexService(properties);
    }

    @Test
    @DisplayName("同一明文必须生成同一哈希（确定性）")
    void deterministic() {
        String hash1 = blindIndexService.generate("13800138000");
        String hash2 = blindIndexService.generate("13800138000");
        assertEquals(hash1, hash2, "同一手机号必须得到相同盲索引，否则无法精确查询");
        assertEquals(64, hash1.length(), "必须是 64 位十六进制");
    }

    @Test
    @DisplayName("不同明文必须生成不同哈希")
    void differentInputsProduceDifferentHashes() {
        String hash1 = blindIndexService.generate("13800138000");
        String hash2 = blindIndexService.generate("13800138001");
        assertNotEquals(hash1, hash2);
    }

    @Test
    @DisplayName("手机号归一化：空格、短横线、括号、+86 前缀均不影响哈希")
    void mobileNormalization() {
        String base = blindIndexService.generate("13800138000");
        assertEquals(base, blindIndexService.generate("138 0013 8000"));
        assertEquals(base, blindIndexService.generate("138-0013-8000"));
        assertEquals(base, blindIndexService.generate("(138)00138000"));
        assertEquals(base, blindIndexService.generate("+8613800138000"));
    }

    @Test
    @DisplayName("邮箱归一化：大小写与首尾空格不影响哈希")
    void emailNormalization() {
        String base = blindIndexService.generate("user@example.com");
        assertEquals(base, blindIndexService.generate("User@Example.COM"));
        assertEquals(base, blindIndexService.generate("  user@example.com  "));
    }

    @Test
    @DisplayName("空输入返回 null 而非空哈希")
    void emptyInputReturnsNull() {
        assertNull(blindIndexService.generate(null));
        assertNull(blindIndexService.generate(""));
        assertNull(blindIndexService.generate("   "));
    }

    @Test
    @DisplayName("候选列表包含当前哈希")
    void candidatesIncludePrimary() {
        List<String> candidates = blindIndexService.generateCandidates("13800138000");
        assertEquals(1, candidates.size(), "无历史密钥时只有当前哈希");
        assertEquals(blindIndexService.generate("13800138000"), candidates.get(0));
    }

    @Test
    @DisplayName("轮换期候选列表同时包含新旧哈希")
    void candidatesIncludeLegacyAfterRotation() {
        when(properties.resolveSearchIndexPreviousKeys()).thenReturn(List.of("old-key-2025"));

        List<String> candidates = blindIndexService.generateCandidates("13800138000");
        assertEquals(2, candidates.size(), "轮换期必须同时返回新旧哈希");
        // 第一个是当前主密钥哈希
        assertEquals(blindIndexService.generate("13800138000"), candidates.get(0));
        // 第二个是历史密钥哈希，且与当前不同
        assertNotEquals(candidates.get(0), candidates.get(1));
    }

    @Test
    @DisplayName("matches 支持历史密钥哈希")
    void matchesLegacyHash() {
        when(properties.resolveSearchIndexPreviousKeys()).thenReturn(List.of("old-key-2025"));
        List<String> candidates = blindIndexService.generateCandidates("13800138000");
        String legacyHash = candidates.get(1);

        assertTrue(blindIndexService.matches("13800138000", legacyHash),
                "轮换期用历史密钥生成的哈希也必须能匹配");
        assertFalse(blindIndexService.matches("13900139000", legacyHash));
    }

    @Test
    @DisplayName("不同密钥必须产生不同哈希（密钥隔离）")
    void differentKeysProduceDifferentHashes() {
        String hashA = blindIndexService.generate("13800138000");

        SecurityCryptoProperties otherProps = mock(SecurityCryptoProperties.class);
        when(otherProps.resolveSearchIndexKey()).thenReturn("another-key-2026");
        when(otherProps.resolveSearchIndexPreviousKeys()).thenReturn(List.of());
        String hashB = new BlindIndexService(otherProps).generate("13800138000");

        assertNotEquals(hashA, hashB, "换密钥后哈希必须变化，否则密钥隔离失效");
    }

    @Test
    @DisplayName("缺少盲索引密钥时必须快速失败")
    void missingKeyFailsFast() {
        SecurityCryptoProperties noKeyProps = mock(SecurityCryptoProperties.class);
        when(noKeyProps.resolveSearchIndexKey())
                .thenThrow(new IllegalStateException("缺少国密盲索引密钥"));
        BlindIndexService service = new BlindIndexService(noKeyProps);

        assertThrows(IllegalStateException.class, () -> service.generate("13800138000"));
    }
}
