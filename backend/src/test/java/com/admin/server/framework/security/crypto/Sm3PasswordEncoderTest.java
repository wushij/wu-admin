package com.admin.server.framework.security.crypto;

import com.admin.server.framework.security.core.crypto.Sm3PasswordEncoder;
import org.bouncycastle.crypto.digests.SHA1Digest;
import org.bouncycastle.crypto.digests.SHA256Digest;
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator;
import org.bouncycastle.crypto.params.KeyParameter;
import org.bouncycastle.util.encoders.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 国密口令散列编码器测试。
 *
 * <p>重点验证四件事：新格式正确性、两代存量格式（v1 自定义迭代与 BCrypt）的兼容性、
 * 升级判定准确性、以及 PBKDF2 实现本身是否标准。前三条决定升级上线后老用户能否正常登录，
 * 最后一条决定「改用标准构造」是不是只是一句注释。</p>
 */
@DisplayName("国密口令散列编码器")
class Sm3PasswordEncoderTest {

    private final Sm3PasswordEncoder encoder = new Sm3PasswordEncoder();

    /** 取哈希串中的迭代次数字段 */
    private static int roundsOf(String hash) {
        Matcher matcher = Pattern.compile("\\$rounds=(\\d+)\\$").matcher(hash);
        assertTrue(matcher.find(), "哈希串必须内嵌迭代次数: " + hash);
        return Integer.parseInt(matcher.group(1));
    }

    /** 按 v1 时代的算法现场生成一条存量哈希，模拟升级前写入的数据 */
    private String legacyV1Hash(String raw, byte[] salt, int rounds) {
        return Sm3PasswordEncoder.PREFIX_SM3_V1 + "rounds=" + rounds + "$"
                + Base64.toBase64String(salt) + "$" + encoder.calculateSm3Kdf(raw, salt, rounds);
    }

    @Test
    @DisplayName("新哈希为 v2 格式且使用当前默认迭代次数，可用同一口令校验通过")
    void encodeThenMatch() {
        String hash = encoder.encode("P@ssw0rd123");
        assertTrue(hash.startsWith(Sm3PasswordEncoder.PREFIX_SM3_V2), "新哈希必须使用 v2 前缀");
        assertEquals(Sm3PasswordEncoder.DEFAULT_ROUNDS, roundsOf(hash));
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
    @DisplayName("存量 v1 自定义迭代哈希仍可校验")
    void legacyV1StillWorks() {
        byte[] salt = new byte[Sm3PasswordEncoder.SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        String stored = legacyV1Hash("legacy-v1-password", salt, 2_000);

        assertTrue(encoder.matches("legacy-v1-password", stored), "升级前写入的 v1 口令必须继续可登录");
        assertFalse(encoder.matches("wrong", stored));
        assertTrue(encoder.isSupportedFormat(stored), "v1 必须被识别为合法格式，否则登录前诊断会误判");
    }

    @Test
    @DisplayName("存量 BCrypt 哈希仍可校验")
    void bcryptStillWorks() {
        // 用 Spring 的 BCrypt 生成一个存量格式哈希（模拟升级前的数据）
        String bcryptHash = new BCryptPasswordEncoder().encode("legacy-password");
        assertTrue(encoder.matches("legacy-password", bcryptHash), "存量 BCrypt 必须继续可登录");
        assertFalse(encoder.matches("wrong", bcryptHash));
    }

    @Test
    @DisplayName("升级判定：BCrypt 与 v1 需要升级，当前强度的 v2 不需要")
    void upgradeDetection() {
        String bcryptHash = new BCryptPasswordEncoder().encode("legacy-password");
        assertTrue(encoder.isNeedUpgrade(bcryptHash), "BCrypt 应判定为需要升级");

        byte[] salt = new byte[Sm3PasswordEncoder.SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        assertTrue(encoder.isNeedUpgrade(legacyV1Hash("x", salt, 10_000)), "v1 自定义迭代应判定为需要升级");

        assertFalse(encoder.isNeedUpgrade(encoder.encode("new-password")), "当前强度的 v2 不应再升级");
        assertFalse(encoder.isNeedUpgrade(null));
        assertFalse(encoder.isNeedUpgrade(""));
    }

    @Test
    @DisplayName("升级判定：迭代次数低于当前默认值的 v2 需要重算")
    void lowRoundsV2NeedsUpgrade() {
        byte[] salt = new byte[Sm3PasswordEncoder.SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        byte[] derived = encoder.pbkdf2HmacSm3("low-rounds", salt, 1_000);
        String lowRounds = Sm3PasswordEncoder.PREFIX_SM3_V2 + "rounds=1000$"
                + Base64.toBase64String(salt) + "$" + org.bouncycastle.util.encoders.Hex.toHexString(derived);

        assertTrue(encoder.matches("low-rounds", lowRounds));
        assertTrue(encoder.isNeedUpgrade(lowRounds), "迭代次数调高后，低强度的存量哈希应随登录加强");
    }

    @Test
    @DisplayName("非法格式不被识别为受支持")
    void unsupportedFormatRejected() {
        assertFalse(encoder.isSupportedFormat("plain-text-password"));
        assertFalse(encoder.isSupportedFormat("5f4dcc3b5aa765d61d8327deb882cf99")); // MD5
        assertFalse(encoder.isSupportedFormat("$sm3$v3$rounds=1$AAAA$" + "0".repeat(64)), "未知版本号不得被接受");
        assertFalse(encoder.isSupportedFormat(null));
        assertTrue(encoder.isSupportedFormat(encoder.encode("x")));
    }

    @Test
    @DisplayName("篡改哈希、盐或迭代次数后必须校验失败")
    void tamperedHashRejected() {
        String hash = encoder.encode("original");
        String[] parts = hash.split("\\$");

        // 改动派生结果末尾一个字符
        String tamperedHash = hash.substring(0, hash.length() - 1) + (hash.endsWith("0") ? "1" : "0");
        assertFalse(encoder.matches("original", tamperedHash));

        // 改动盐的一个字符
        char[] saltChars = parts[4].toCharArray();
        saltChars[0] = saltChars[0] == 'A' ? 'B' : 'A';
        assertFalse(encoder.matches("original",
                "$" + parts[1] + "$" + parts[2] + "$" + parts[3] + "$" + new String(saltChars) + "$" + parts[5]));

        // 只改迭代次数：派生结果必然不同
        assertFalse(encoder.matches("original",
                "$" + parts[1] + "$" + parts[2] + "$rounds=1000$" + parts[4] + "$" + parts[5]));
    }

    @Test
    @DisplayName("异常迭代次数不得导致 CPU 耗尽")
    void abnormalRoundsRejected() {
        String hash = encoder.encode("password");
        // 把迭代次数改成超大值，应被拒绝而不是真的跑一亿轮
        String malicious = hash.replaceFirst("rounds=\\d+", "rounds=99999999");
        long start = System.currentTimeMillis();
        assertFalse(encoder.matches("password", malicious));
        long elapsed = System.currentTimeMillis() - start;
        assertTrue(elapsed < 1000, "异常迭代次数必须被快速拒绝，实际耗时 " + elapsed + "ms");

        // 负数与零同样拒绝
        assertFalse(encoder.matches("password", hash.replaceFirst("rounds=\\d+", "rounds=0")));
        assertFalse(encoder.matches("password", hash.replaceFirst("rounds=\\d+", "rounds=-5")));
    }

    @Test
    @DisplayName("PBKDF2 生成器是标准实现：通过 RFC 6070 向量并与 JDK 实现一致")
    void pbkdf2GeneratorIsStandard() throws Exception {
        byte[] salt = "salt".getBytes(StandardCharsets.US_ASCII);

        // RFC 6070：PBKDF2-HMAC-SHA1，P="password"，S="salt"，dkLen=20
        assertArrayEquals(hex("0c60c80f961f0e71f3a9b524af6012062fe037a6"),
                pbkdf2(new SHA1Digest(), "password", salt, 1, 20));
        assertArrayEquals(hex("4b007901b765489abead49d926f721d065a429c1"),
                pbkdf2(new SHA1Digest(), "password", salt, 4096, 20));

        // 与 JDK 自带的 PBKDF2WithHmacSHA256 对照：确认口令字节、盐、迭代次数、派生长度的传参方式无误
        byte[] jdk = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(new PBEKeySpec("password".toCharArray(), salt, 4096, 256)).getEncoded();
        assertArrayEquals(jdk, pbkdf2(new SHA256Digest(), "password", salt, 4096, 32),
                "口令散列使用的生成器与 JDK 标准实现不一致");
    }

    @Test
    @DisplayName("PBKDF2-HMAC-SM3 对相同输入给出相同结果，口令或盐不同则结果不同")
    void pbkdf2HmacSm3IsDeterministic() {
        byte[] salt = new byte[Sm3PasswordEncoder.SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        byte[] otherSalt = salt.clone();
        otherSalt[0] ^= 1;

        // 用较低迭代次数保持测试快速；确定性不随迭代次数变化
        assertArrayEquals(encoder.pbkdf2HmacSm3("password", salt, 1_000), encoder.pbkdf2HmacSm3("password", salt, 1_000));
        assertEquals(32, encoder.pbkdf2HmacSm3("password", salt, 1_000).length);
        assertFalse(Arrays.equals(encoder.pbkdf2HmacSm3("password", salt, 1_000), encoder.pbkdf2HmacSm3("password1", salt, 1_000)));
        assertFalse(Arrays.equals(encoder.pbkdf2HmacSm3("password", salt, 1_000), encoder.pbkdf2HmacSm3("password", otherSalt, 1_000)));
    }

    @Test
    @DisplayName("等耗时校验哈希：与当前强度一致，且任何口令都不匹配")
    void timingEqualizationHashNeverMatches() {
        String hash = Sm3PasswordEncoder.TIMING_EQUALIZATION_HASH;
        assertTrue(hash.startsWith(Sm3PasswordEncoder.PREFIX_SM3_V2));
        assertEquals(Sm3PasswordEncoder.DEFAULT_ROUNDS, roundsOf(hash), "占位哈希必须与真实校验同强度，否则起不到抹平时差的作用");
        assertFalse(encoder.matches("timing-equalization-placeholder", hash), "即使猜中占位口令原文也不能匹配");
        assertFalse(encoder.matches("password", hash));
        assertFalse(encoder.matches("", hash));
    }

    @Test
    @DisplayName("空口令不得生成哈希")
    void emptyPasswordRejected() {
        assertThrows(IllegalArgumentException.class, () -> encoder.encode(""));
        assertThrows(IllegalArgumentException.class, () -> encoder.encode(null));
    }

    private static byte[] pbkdf2(org.bouncycastle.crypto.Digest digest, String password,
                                  byte[] salt, int rounds, int bytes) {
        PKCS5S2ParametersGenerator generator = new PKCS5S2ParametersGenerator(digest);
        generator.init(password.getBytes(StandardCharsets.UTF_8), salt, rounds);
        return ((KeyParameter) generator.generateDerivedParameters(bytes * 8)).getKey();
    }

    private static byte[] hex(String value) {
        byte[] out = new byte[value.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}
