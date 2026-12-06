package com.admin.server.framework.security.core.crypto;

import org.bouncycastle.crypto.digests.SM3Digest;
import org.bouncycastle.util.encoders.Base64;
import org.bouncycastle.util.encoders.Hex;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * 国密 SM3 加盐迭代散列口令编码器（SM3-KDF），兼容存量 BCrypt。
 *
 * <p><b>为什么要换：</b>BCrypt 是国际通用算法，功能上完全可用，但国密合规场景
 * （等保、密评）要求口令存储使用 SM3 等国密杂凑算法。本类提供 SM3-KDF 实现，
 * 同时保留 BCrypt 校验能力，使存量账号可以在用户下次登录时静默升级。</p>
 *
 * <p><b>存储格式：</b>{@code $sm3$v1$rounds=10000$<salt_base64>$<hash_hex>}</p>
 *
 * <p><b>为什么不是裸 SM3：</b>裸 SM3 是快速哈希，GPU 每秒可尝试数十亿次，
 * 对弱口令几乎没有防护能力。这里采用加盐 + 万轮迭代，
 * 使单次校验耗时提升到毫秒级，把离线爆破成本拉高数个数量级。</p>
 *
 * <p><b>双轨兼容策略：</b>
 * <ul>
 *   <li>校验时自动识别格式：{@code $sm3$} 走 SM3-KDF，{@code $2a$/$2b$/$2y$} 走 BCrypt；</li>
 *   <li>BCrypt 校验通过后由调用方触发一次重算并回写，存量数据随登录自然收敛；</li>
 *   <li>新写入的口令一律使用 SM3-KDF。</li>
 * </ul></p>
 *
 * <p><b>为什么不加 {@code @Component}：</b>本类实现了 {@link PasswordEncoder}，
 * 若再声明为 Spring Bean，容器里就会同时存在两个 {@code PasswordEncoder}
 * （本类 + {@code PasswordConfig#passwordEncoder()}），
 * 而 {@code AuthServiceImpl} 等 5 处按类型注入 {@code @Resource PasswordEncoder}，
 * 会直接抛 {@code NoUniqueBeanDefinitionException}。
 * 因此 Bean 注册统一由 {@link com.admin.server.framework.security.config.PasswordConfig} 负责，
 * 需要直接使用本类特有能力（如 {@code isNeedUpgrade}）时按具体类型注入即可。</p>
 */
public class Sm3PasswordEncoder implements PasswordEncoder {

    /** SM3 格式前缀 */
    public static final String PREFIX_SM3 = "$sm3$v1$";
    /** 默认迭代轮数：1 万轮，单次校验约 1~3ms，兼顾安全与登录体验 */
    public static final int DEFAULT_ROUNDS = 10_000;
    /** 盐长度：16 字节 */
    public static final int SALT_BYTES = 16;

    private final SecureRandom random = new SecureRandom();
    /** BCrypt 仅用于校验存量口令，不再用于新写入 */
    private final BCryptPasswordEncoder legacyBcrypt = new BCryptPasswordEncoder();

    /**
     * 对明文口令生成 SM3-KDF 哈希。
     *
     * @param rawPassword 明文口令
     * @return {@code $sm3$v1$rounds=10000$<salt>$<hash>} 格式字符串
     */
    @Override
    public String encode(CharSequence rawPassword) {
        if (rawPassword == null || rawPassword.length() == 0) {
            throw new IllegalArgumentException("原始密码不能为空");
        }
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        String saltBase64 = Base64.toBase64String(salt);
        String hashHex = calculateSm3Kdf(rawPassword.toString(), salt, DEFAULT_ROUNDS);
        return PREFIX_SM3 + "rounds=" + DEFAULT_ROUNDS + "$" + saltBase64 + "$" + hashHex;
    }

    /**
     * 校验明文口令与存储值是否匹配（自动识别 SM3-KDF 与 BCrypt 两种格式）。
     *
     * @param rawPassword 明文口令
     * @param encodedPassword 数据库存储的哈希
     * @return 匹配返回 true
     */
    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        if (rawPassword == null || encodedPassword == null || encodedPassword.isBlank()) {
            return false;
        }
        String raw = rawPassword.toString();
        String stored = encodedPassword.trim();

        // 1. 国密 SM3-KDF
        if (stored.startsWith(PREFIX_SM3)) {
            return matchSm3(raw, stored);
        }
        // 2. 存量 BCrypt（$2a$ / $2b$ / $2y$）
        if (stored.startsWith("$2a$") || stored.startsWith("$2b$") || stored.startsWith("$2y$")) {
            try {
                return legacyBcrypt.matches(raw, stored);
            } catch (Exception e) {
                return false;
            }
        }
        return false;
    }

    /**
     * 判定存储值是否为需要升级的旧格式（BCrypt）。
     *
     * <p>调用方应在 {@link #matches} 成功后检查本方法，返回 true 时用
     * {@link #encode} 重算并回写数据库，实现静默升级。</p>
     *
     * @param encodedPassword 数据库当前存储的哈希
     * @return 需要升级返回 true
     */
    public boolean isNeedUpgrade(String encodedPassword) {
        if (encodedPassword == null || encodedPassword.isBlank()) {
            return false;
        }
        String stored = encodedPassword.trim();
        if (stored.startsWith(PREFIX_SM3)) {
            return false;
        }
        return stored.startsWith("$2a$") || stored.startsWith("$2b$") || stored.startsWith("$2y$");
    }

    /**
     * 判定存储值是否为当前支持的合法哈希格式（SM3-KDF 或 BCrypt）。
     *
     * <p>用于登录前诊断：数据库里若出现明文或其它无法识别的格式，
     * 应当明确报错而不是让 Spring 打出难以定位的警告。</p>
     */
    public boolean isSupportedFormat(String encodedPassword) {
        if (encodedPassword == null || encodedPassword.isBlank()) {
            return false;
        }
        String stored = encodedPassword.trim();
        return stored.startsWith(PREFIX_SM3)
                || stored.startsWith("$2a$")
                || stored.startsWith("$2b$")
                || stored.startsWith("$2y$");
    }

    /**
     * 校验 SM3-KDF 哈希。
     */
    private boolean matchSm3(String rawPassword, String stored) {
        try {
            // 格式：$sm3$v1$rounds=10000$<salt_base64>$<hash_hex>
            String body = stored.substring(PREFIX_SM3.length());
            String[] parts = body.split("\\$");
            if (parts.length != 3) {
                return false;
            }
            int rounds = DEFAULT_ROUNDS;
            if (parts[0].startsWith("rounds=")) {
                rounds = Integer.parseInt(parts[0].substring("rounds=".length()));
            }
            // 防御异常轮数，避免攻击者构造超大 rounds 导致 CPU 耗尽
            if (rounds <= 0 || rounds > 1_000_000) {
                return false;
            }
            byte[] salt = Base64.decode(parts[1]);
            String expectedHash = parts[2];
            String calculatedHash = calculateSm3Kdf(rawPassword, salt, rounds);
            // 常数时间比较，防时序侧信道
            return MessageDigest.isEqual(
                    expectedHash.getBytes(StandardCharsets.UTF_8),
                    calculatedHash.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * SM3-KDF 核心计算：{@code SM3(Salt || SM3^rounds(RawPassword || Salt))}。
     *
     * <p>首轮以「口令 + 盐」为输入，后续每轮以上一轮结果 + 盐为输入，
     * 最后一轮再以「盐 + 最终状态」做收尾，使盐同时参与首尾，
     * 避免盐只影响前缀时可能存在的长度扩展类问题。</p>
     *
     * @param rawPassword 明文口令
     * @param salt 盐
     * @param rounds 迭代轮数
     * @return 64 位十六进制哈希
     */
    public String calculateSm3Kdf(String rawPassword, byte[] salt, int rounds) {
        byte[] rawBytes = rawPassword.getBytes(StandardCharsets.UTF_8);
        byte[] current = sm3(concat(rawBytes, salt));
        for (int i = 1; i < rounds; i++) {
            current = sm3(concat(current, salt));
        }
        byte[] finalHash = sm3(concat(salt, current));
        return Hex.toHexString(finalHash);
    }

    private byte[] sm3(byte[] data) {
        SM3Digest digest = new SM3Digest();
        digest.update(data, 0, data.length);
        byte[] out = new byte[digest.getDigestSize()];
        digest.doFinal(out, 0);
        return out;
    }

    private byte[] concat(byte[] a, byte[] b) {
        byte[] result = new byte[a.length + b.length];
        System.arraycopy(a, 0, result, 0, a.length);
        System.arraycopy(b, 0, result, a.length, b.length);
        return result;
    }
}
