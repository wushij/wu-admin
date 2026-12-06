package com.admin.server.framework.security.crypto;

import com.admin.server.framework.security.core.crypto.Sm3PasswordEncoder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SM3-KDF 口令编码器测试。
 *
 * <p>重点验证三件事：新格式正确性、存量 BCrypt 兼容性、升级判定准确性。
 * 这三条直接决定升级上线后老用户能否正常登录。</p>
 */
@DisplayName("SM3-KDF 口令编码器")
class Sm3PasswordEncoderTest {

    private final Sm3PasswordEncoder encoder = new Sm3PasswordEncoder();

    @Test
    @DisplayName("加密后可用同一口令校验通过")
    void encodeThenMatch() {
        String hash = encoder.encode("P@ssw0rd123");
        assertTrue(hash.startsWith(Sm3PasswordEncoder.PREFIX_SM3), "新哈希必须使用 SM3 前缀");
        assertTrue(encoder.matches("P@ssw0rd123", hash));
    }

    @Test
    @DisplayName("错误口令必须校验失败")
    void wrongPasswordRejected() {
        String hash = encoder.encode("correct-password");
        assertFalse(encoder.matches("wrong-password", hash));
        assertFalse(encoder.matches("", hash));
        assertFalse(encoder.matches(null, hash));
    }

    @Test
    @DisplayName("同一口令两次加密结果不同（盐随机）")
    void saltIsRandom() {
        String hash1 = encoder.encode("same-password");
        String hash2 = encoder.encode("same-password");
        assertNotEquals(hash1, hash2, "随机盐必须让同一口令产生不同哈希");
        // 但两者都应能校验通过
        assertTrue(encoder.matches("same-password", hash1));
        assertTrue(encoder.matches("same-password", hash2));
    }

    @Test
    @DisplayName("存量 BCrypt 哈希仍可校验")
    void bcryptStillWorks() {
        // 用 Spring 的 BCrypt 生成一个存量格式哈希（模拟升级前的数据）
        String bcryptHash = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder()
                .encode("legacy-password");
        assertTrue(encoder.matches("legacy-password", bcryptHash), "存量 BCrypt 必须继续可登录");
        assertFalse(encoder.matches("wrong", bcryptHash));
    }

    @Test
    @DisplayName("BCrypt 被识别为需要升级，SM3 不需要")
    void upgradeDetection() {
        String bcryptHash = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder()
                .encode("legacy-password");
        assertTrue(encoder.isNeedUpgrade(bcryptHash), "BCrypt 应判定为需要升级");
        assertFalse(encoder.isNeedUpgrade(encoder.encode("new-password")), "SM3 不应再升级");
        assertFalse(encoder.isNeedUpgrade(null));
        assertFalse(encoder.isNeedUpgrade(""));
    }

    @Test
    @DisplayName("非法格式不被识别为受支持")
    void unsupportedFormatRejected() {
        assertFalse(encoder.isSupportedFormat("plain-text-password"));
        assertFalse(encoder.isSupportedFormat("5f4dcc3b5aa765d61d8327deb882cf99")); // MD5
        assertFalse(encoder.isSupportedFormat(null));
        assertTrue(encoder.isSupportedFormat(encoder.encode("x")));
    }

    @Test
    @DisplayName("篡改后的哈希必须校验失败")
    void tamperedHashRejected() {
        String hash = encoder.encode("original");
        // 改动哈希末尾一个字符
        String tampered = hash.substring(0, hash.length() - 1)
                + (hash.endsWith("0") ? "1" : "0");
        assertFalse(encoder.matches("original", tampered));
    }

    @Test
    @DisplayName("异常轮数不得导致 CPU 耗尽")
    void abnormalRoundsRejected() {
        String hash = encoder.encode("password");
        // 把 rounds 改成超大值，应被拒绝而不是真的跑一亿轮
        String malicious = hash.replace("rounds=10000", "rounds=99999999");
        long start = System.currentTimeMillis();
        assertFalse(encoder.matches("password", malicious));
        long elapsed = System.currentTimeMillis() - start;
        assertTrue(elapsed < 1000, "异常轮数必须被快速拒绝，实际耗时 " + elapsed + "ms");
    }
}
