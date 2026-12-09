package com.admin.server.framework.security.core.crypto;

import org.bouncycastle.crypto.digests.SM3Digest;
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator;
import org.bouncycastle.crypto.params.KeyParameter;
import org.bouncycastle.util.encoders.Base64;
import org.bouncycastle.util.encoders.Hex;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * 国密口令散列编码器：新口令使用标准 PBKDF2-HMAC-SM3，兼容两代存量格式。
 *
 * <p><b>为什么要换：</b>BCrypt 是国际通用算法，功能上完全可用，但国密合规场景
 * （等保、密评）要求口令存储使用 SM3 等国密杂凑算法。本类提供基于 SM3 的口令散列，
 * 同时保留存量格式的校验能力，使存量账号可以在下次登录时静默升级。</p>
 *
 * <p><b>存储格式（按前缀识别）：</b>
 * <ul>
 *   <li>v2（当前写入格式）：{@code $sm3$v2$rounds=<迭代次数>$<盐Base64>$<派生结果hex>}。
 *       标准 PBKDF2（RFC 8018 第 5.2 节），伪随机函数为 HMAC-SM3，派生 32 字节。
 *       采用标准构造意味着其强度可以直接对照公开的密码学分析与参数建议，
 *       而不是依赖自行设计的迭代结构；</li>
 *   <li>v1（存量）：{@code $sm3$v1$rounds=<轮数>$<盐Base64>$<哈希hex>}，
 *       早期自定义结构 {@code SM3(Salt || SM3^rounds(Password || Salt))}。
 *       每轮只做一次不带密钥的杂凑，抗离线爆破成本低于同轮数的 PBKDF2，只校验不再写入；</li>
 *   <li>BCrypt（存量）：{@code $2a$/$2b$/$2y$}，只校验不再写入。</li>
 * </ul></p>
 *
 * <p><b>升级策略：</b>迭代次数随格式内嵌在每条哈希里，调高 {@link #DEFAULT_ROUNDS}
 * 不影响存量口令校验；v1、BCrypt 以及轮数低于当前默认值的 v2 哈希，
 * 都会在登录校验通过后由调用方重算并回写，随登录自然收敛。</p>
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

    /** v2 格式前缀：标准 PBKDF2-HMAC-SM3 */
    public static final String PREFIX_SM3_V2 = "$sm3$v2$";
    /** v1 格式前缀：早期自定义迭代结构（存量，只校验不写入） */
    public static final String PREFIX_SM3 = "$sm3$v1$";
    /** 与 {@link #PREFIX_SM3} 同义，便于阅读时区分两代格式 */
    public static final String PREFIX_SM3_V1 = PREFIX_SM3;

    /**
     * v2 默认迭代次数。
     *
     * <p>单次校验的耗时就是攻击者离线爆破每个候选口令的代价，同时也会计入每次登录与改密。
     * 取值依据本机实测（BouncyCastle 纯 Java 的 SM3 实现）：
     * 15 万轮约 110 毫秒，是被替换的 BCrypt 默认强度（约 60 毫秒）的近两倍；
     * 被替换的 v1 自定义迭代 1 万轮只有约 5 毫秒，远弱于 BCrypt。
     * 登录链路在口令散列之前还有按 IP 限流与人机校验，不会把这个耗时放大成拒绝服务入口。</p>
     *
     * <p>不同机器的差距可能达到数倍，换部署环境后应以实测为准再调整，
     * 目标是单次派生保持在 100~150 毫秒。迭代次数内嵌在每条哈希里，
     * 调整后存量口令仍可校验，并在下次登录时自动重算到新强度。</p>
     */
    public static final int DEFAULT_ROUNDS = 150_000;
    /** 盐长度：16 字节 */
    public static final int SALT_BYTES = 16;
    /** 派生结果长度：32 字节，与 SM3 输出等长，一个 PBKDF2 分块即可覆盖 */
    private static final int DERIVED_KEY_BYTES = 32;
    /**
     * 迭代次数上限。哈希串来自数据库而不是客户端，这里只做防御性兜底：
     * 一旦出现被写坏的记录，单次校验不应被拖成秒级。
     */
    private static final int MAX_ROUNDS = 1_000_000;
    private static final String ROUNDS_PREFIX = "rounds=";

    /**
     * 等耗时校验用的哈希，仅在「账号不存在」分支使用。
     *
     * <p>账号不存在时如果直接返回，响应会比「账号存在但口令错误」快出一个散列的耗时，
     * 攻击者据此可以枚举出哪些用户名真实存在。对该分支做一次同样强度的校验即可抹平时差。</p>
     *
     * <p>这条哈希格式合法、盐固定、派生结果固定为全 0：任何口令的 PBKDF2 输出都不可能是它
     * （概率 2^-256），所以校验必然失败，调用方只取它的耗时而不看结果。
     * 写成常量即可，并且会随默认迭代次数的调整自动保持同强度。</p>
     */
    public static final String TIMING_EQUALIZATION_HASH = PREFIX_SM3_V2 + ROUNDS_PREFIX + DEFAULT_ROUNDS
            + "$" + Base64.toBase64String(new byte[SALT_BYTES])
            + "$" + "0".repeat(DERIVED_KEY_BYTES * 2);

    private final SecureRandom random = new SecureRandom();
    /** BCrypt 仅用于校验存量口令，不再用于新写入 */
    private final BCryptPasswordEncoder legacyBcrypt = new BCryptPasswordEncoder();

    /**
     * 对明文口令生成 v2 哈希（PBKDF2-HMAC-SM3，随机盐）。
     *
     * @param rawPassword 明文口令
     * @return {@code $sm3$v2$rounds=<迭代次数>$<盐>$<派生结果>} 格式字符串
     */
    @Override
    public String encode(CharSequence rawPassword) {
        if (rawPassword == null || rawPassword.length() == 0) {
            throw new IllegalArgumentException("原始密码不能为空");
        }
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        byte[] derived = pbkdf2HmacSm3(rawPassword.toString(), salt, DEFAULT_ROUNDS);
        try {
            return PREFIX_SM3_V2 + ROUNDS_PREFIX + DEFAULT_ROUNDS + "$"
                    + Base64.toBase64String(salt) + "$" + Hex.toHexString(derived);
        } finally {
            Arrays.fill(derived, (byte) 0);
        }
    }

    /**
     * 校验明文口令与存储值是否匹配（自动识别 v2、v1、BCrypt 三种格式）。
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

        if (stored.startsWith(PREFIX_SM3_V2)) {
            return matchPbkdf2(raw, stored);
        }
        if (stored.startsWith(PREFIX_SM3_V1)) {
            return matchLegacyKdf(raw, stored);
        }
        if (isBcryptFormat(stored)) {
            try {
                return legacyBcrypt.matches(raw, stored);
            } catch (Exception e) {
                return false;
            }
        }
        return false;
    }

    /**
     * 判定存储值是否需要升级为当前格式与强度。
     *
     * <p>调用方应在 {@link #matches} 成功后检查本方法，返回 true 时用
     * {@link #encode} 重算并回写数据库。以下三种情况需要升级：
     * 存量 BCrypt、存量 v1 自定义迭代、以及迭代次数低于当前默认值的 v2。</p>
     *
     * @param encodedPassword 数据库当前存储的哈希
     * @return 需要升级返回 true
     */
    public boolean isNeedUpgrade(String encodedPassword) {
        if (encodedPassword == null || encodedPassword.isBlank()) {
            return false;
        }
        String stored = encodedPassword.trim();
        if (stored.startsWith(PREFIX_SM3_V2)) {
            // 格式已是当前版本时，只在迭代次数低于默认值时重算，参数收紧后存量口令随之加强
            return parseRounds(stored) < DEFAULT_ROUNDS;
        }
        return stored.startsWith(PREFIX_SM3_V1) || isBcryptFormat(stored);
    }

    /**
     * 判定存储值是否为当前支持的合法哈希格式（v2、v1 或 BCrypt）。
     *
     * <p>用于登录前诊断：数据库里若出现明文或其它无法识别的格式，
     * 应当明确报错而不是让 Spring 打出难以定位的警告。</p>
     */
    public boolean isSupportedFormat(String encodedPassword) {
        if (encodedPassword == null || encodedPassword.isBlank()) {
            return false;
        }
        String stored = encodedPassword.trim();
        return stored.startsWith(PREFIX_SM3_V2)
                || stored.startsWith(PREFIX_SM3_V1)
                || isBcryptFormat(stored);
    }

    /**
     * 标准 PBKDF2（RFC 8018 第 5.2 节），伪随机函数为 HMAC-SM3。
     *
     * <p>实现交给 BouncyCastle 的标准生成器，不自行拼装迭代结构：
     * 口令散列的正确性必须建立在经过公开验证的构造之上。
     * 口令字节与派生结果用完即清零，缩短敏感材料在堆内存中的停留时间。</p>
     *
     * @param rawPassword 明文口令
     * @param salt        盐
     * @param rounds      迭代次数
     * @return 32 字节派生结果
     */
    public byte[] pbkdf2HmacSm3(String rawPassword, byte[] salt, int rounds) {
        byte[] passwordBytes = rawPassword.getBytes(StandardCharsets.UTF_8);
        try {
            PKCS5S2ParametersGenerator generator = new PKCS5S2ParametersGenerator(new SM3Digest());
            generator.init(passwordBytes, salt, rounds);
            KeyParameter derived = (KeyParameter) generator.generateDerivedParameters(DERIVED_KEY_BYTES * 8);
            return derived.getKey();
        } finally {
            Arrays.fill(passwordBytes, (byte) 0);
        }
    }

    /**
     * 计算 v1 格式的哈希：{@code SM3(Salt || SM3^rounds(RawPassword || Salt))}。
     *
     * <p>仅用于校验升级前写入的存量口令，新口令一律走 {@link #pbkdf2HmacSm3}。
     * 该结构不是公开标准，保留它只是为了存量账号能继续登录。</p>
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

    /** 校验 v2 格式：按内嵌的迭代次数重新派生，再做常数时间比较 */
    private boolean matchPbkdf2(String rawPassword, String stored) {
        try {
            String[] parts = splitBody(stored, PREFIX_SM3_V2);
            if (parts == null) {
                return false;
            }
            int rounds = parseRoundsField(parts[0]);
            if (rounds <= 0 || rounds > MAX_ROUNDS) {
                return false;
            }
            byte[] salt = Base64.decode(parts[1]);
            byte[] expected = Hex.decode(parts[2]);
            if (salt.length == 0 || expected.length != DERIVED_KEY_BYTES) {
                return false;
            }
            byte[] actual = pbkdf2HmacSm3(rawPassword, salt, rounds);
            try {
                // 常数时间比较，防时序侧信道
                return MessageDigest.isEqual(expected, actual);
            } finally {
                Arrays.fill(actual, (byte) 0);
            }
        } catch (Exception e) {
            // 盐或哈希不是合法编码时按不匹配处理
            return false;
        }
    }

    /** 校验 v1 格式（存量自定义迭代） */
    private boolean matchLegacyKdf(String rawPassword, String stored) {
        try {
            String[] parts = splitBody(stored, PREFIX_SM3_V1);
            if (parts == null) {
                return false;
            }
            int rounds = parseRoundsField(parts[0]);
            // 防御异常轮数，避免攻击者构造超大 rounds 导致 CPU 耗尽
            if (rounds <= 0 || rounds > MAX_ROUNDS) {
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
     * 拆分前缀之后的三段正文：{@code rounds=<n>}、盐、哈希。
     *
     * @return 三段数组；段数不是 3 时返回 null
     */
    private static String[] splitBody(String stored, String prefix) {
        String[] parts = stored.substring(prefix.length()).split("\\$");
        return parts.length == 3 ? parts : null;
    }

    /** 解析完整哈希串中的迭代次数；格式不合法时返回 0 */
    private static int parseRounds(String stored) {
        try {
            String[] parts = splitBody(stored, PREFIX_SM3_V2);
            return parts == null ? 0 : parseRoundsField(parts[0]);
        } catch (Exception e) {
            return 0;
        }
    }

    private static int parseRoundsField(String field) {
        if (!field.startsWith(ROUNDS_PREFIX)) {
            throw new IllegalArgumentException("缺少迭代次数字段");
        }
        return Integer.parseInt(field.substring(ROUNDS_PREFIX.length()));
    }

    private static boolean isBcryptFormat(String stored) {
        return stored.startsWith("$2a$") || stored.startsWith("$2b$") || stored.startsWith("$2y$");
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
