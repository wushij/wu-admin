package com.admin.server.framework.security.core.util;

import cn.hutool.core.util.HexUtil;
import cn.hutool.core.util.StrUtil;
import org.bouncycastle.crypto.engines.SM4Engine;
import org.bouncycastle.crypto.modes.GCMBlockCipher;
import org.bouncycastle.crypto.modes.GCMModeCipher;
import org.bouncycastle.crypto.params.AEADParameters;
import org.bouncycastle.crypto.params.KeyParameter;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.util.encoders.Base64;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.Security;
import java.util.regex.Pattern;

/**
 * 国密 SM4-GCM 满血标准认证加解密工具类（AEAD 模式）
 *
 * <p>标准依据：GM/T 0002-2012 (SM4 分组密码算法) / GM/T 0010-2012 (分组密码工作模式)
 * 具备机密性保障与防止重放、篡改、密文填充攻击能力（带 128 位 GMAC 认证标签）。
 * 与前端及移动端（基于 TypeScript / BouncyCastle 互通规范）逐字节对齐。</p>
 */
public final class Sm4GcmUtil {

    /** 认证标签长度：128 位 (16 字节) */
    public static final int TAG_BIT_LENGTH = 128;
    /** GCM 模式推荐向量长度：96 位 (12 字节) */
    public static final int DEFAULT_IV_LENGTH = 12;
    /** SM4 密钥长度固定为 16 字节 (128 位) */
    public static final int SM4_KEY_LENGTH = 16;
    /** 最小有效载荷长度：12 字节 IV + 16 字节 Tag = 28 字节 */
    public static final int MIN_PAYLOAD_BYTES = DEFAULT_IV_LENGTH + (TAG_BIT_LENGTH / 8);

    /** 32 位十六进制密钥格式（预编译，避免每次解析密钥都重复编译正则） */
    private static final Pattern HEX_32_PATTERN = Pattern.compile("^[0-9a-fA-F]{32}$");

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    static {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    private Sm4GcmUtil() {}

    /**
     * 生成安全的随机 IV 向量 (12 字节)
     */
    public static byte[] generateIv() {
        byte[] iv = new byte[DEFAULT_IV_LENGTH];
        SECURE_RANDOM.nextBytes(iv);
        return iv;
    }

    /**
     * 解析密钥字符串为 16 字节二进制材料。
     *
     * <p>支持两种输入形态：
     * <ul>
     *   <li>32 位十六进制串（session-sign-init 协商下发），按 hex 解码为 16 字节；</li>
     *   <li>16 字符 Latin-1 字符串，按单字节直通映射。</li>
     * </ul></p>
     *
     * <p><b>严禁对密钥做 trim / strip：</b>密钥材料是二进制字节的 Latin-1 载体，
     * 不是用户输入的文本。Latin-1 下每个字符恰好编码为 1 字节，字节值可能落在
     * {@code 0x00-0x20}、{@code 0xA0} 等空白字符区间。若调用 {@code String.trim()}
     * （Java 会剔除所有 {@code <= 0x20} 的字符，共 33 个值），16 字节密钥会被削短为
     * 15 或更少字节，导致约 24% 的随机密钥直接抛异常。
     * 这类缺陷表现为「加密偶发失败」，极难排查，因此这里只做空值判断，
     * 不做任何空白裁剪。</p>
     */
    public static byte[] resolveKeyBytes(String keyStr) {
        // 用 isEmpty 而非 isBlank：isBlank 把纯空白密钥也视为空，
        // 而纯空白恰恰可能是合法的 16 字节二进制密钥（例如全 0x20）。
        if (keyStr == null || keyStr.isEmpty()) {
            throw new IllegalArgumentException("SM4 密钥不能为空");
        }
        // 32 位十六进制串（协商下发的会话密钥形态）
        if (keyStr.length() == 32 && HEX_32_PATTERN.matcher(keyStr).matches()) {
            return HexUtil.decodeHex(keyStr);
        }
        byte[] bytes = keyStr.getBytes(StandardCharsets.ISO_8859_1);
        if (bytes.length != SM4_KEY_LENGTH) {
            // Latin-1 单字节映射后长度不符，再尝试 UTF-8（兼容多字节配置密钥）
            bytes = keyStr.getBytes(StandardCharsets.UTF_8);
        }
        if (bytes.length != SM4_KEY_LENGTH) {
            throw new IllegalArgumentException(
                    "SM4 密钥必须为 16 字节 (128位)，当前解码后长度为 " + bytes.length + " 字节");
        }
        return bytes;
    }

    /**
     * SM4-GCM 认证加密
     *
     * @param key 16 字节密钥
     * @param iv 12 字节 IV
     * @param plainBytes 明文字节数组
     * @param aad 附加认证数据 (可为 null)
     * @return 包含认证 Tag 的密文字节数组 (Ciphertext + 16B Tag)
     */
    public static byte[] encrypt(byte[] key, byte[] iv, byte[] plainBytes, byte[] aad) throws Exception {
        GCMModeCipher cipher = GCMBlockCipher.newInstance(new SM4Engine());
        AEADParameters parameters = new AEADParameters(new KeyParameter(key), TAG_BIT_LENGTH, iv, aad);
        cipher.init(true, parameters);

        byte[] out = new byte[cipher.getOutputSize(plainBytes.length)];
        int len = cipher.processBytes(plainBytes, 0, plainBytes.length, out, 0);
        cipher.doFinal(out, len);
        return out;
    }

    /**
     * SM4-GCM 认证解密
     *
     * @param key 16 字节密钥
     * @param iv 12 字节 IV
     * @param cipherWithTag 密文与认证 Tag (至少 16 字节)
     * @param aad 附加认证数据 (须与加密一致，可为 null)
     * @return 解密还原的明文字节数组
     */
    public static byte[] decrypt(byte[] key, byte[] iv, byte[] cipherWithTag, byte[] aad) throws Exception {
        GCMModeCipher cipher = GCMBlockCipher.newInstance(new SM4Engine());
        AEADParameters parameters = new AEADParameters(new KeyParameter(key), TAG_BIT_LENGTH, iv, aad);
        cipher.init(false, parameters);

        byte[] out = new byte[cipher.getOutputSize(cipherWithTag.length)];
        int len = cipher.processBytes(cipherWithTag, 0, cipherWithTag.length, out, 0);
        cipher.doFinal(out, len);
        return out;
    }

    /**
     * 加密为标准 Base64 字符串：Base64(IV[12] + Ciphertext + Tag[16])
     */
    public static String encryptToBase64(byte[] keyBytes, String plainText) throws Exception {
        return encryptToBase64(keyBytes, plainText, null);
    }

    /**
     * 加密为标准 Base64 字符串，并绑定 GCM 附加认证数据（AAD）。
     *
     * <p>AAD 不参与加密、只参与认证：解密方必须提供完全相同的 AAD 才能通过 Tag 校验。
     * 模式 B 数字信封用它把密文与「方法 + 路径 + 时间戳 + Nonce + 密钥版本」绑定，
     * 使密文无法被挪用到其它接口或其它时间点。</p>
     *
     * @param keyBytes  16 字节密钥
     * @param plainText 明文
     * @param aad       附加认证数据，可为 null
     * @return Base64(IV[12] + Ciphertext + Tag[16])
     */
    public static String encryptToBase64(byte[] keyBytes, String plainText, byte[] aad) throws Exception {
        if (plainText == null) {
            return null;
        }
        byte[] iv = generateIv();
        byte[] plainBytes = plainText.getBytes(StandardCharsets.UTF_8);
        byte[] cipherWithTag = encrypt(keyBytes, iv, plainBytes, aad);

        byte[] combined = new byte[iv.length + cipherWithTag.length];
        System.arraycopy(iv, 0, combined, 0, iv.length);
        System.arraycopy(cipherWithTag, 0, combined, iv.length, cipherWithTag.length);

        return Base64.toBase64String(combined);
    }

    /**
     * 加密为标准 Base64 字符串（重载方法，传入密钥字符串）
     */
    public static String encryptToBase64(String keyStr, String plainText) throws Exception {
        return encryptToBase64(resolveKeyBytes(keyStr), plainText);
    }

    /**
     * 从标准 Base64 密文解密：解析 Base64(IV[12] + Ciphertext + Tag[16])
     */
    public static String decryptFromBase64(byte[] keyBytes, String base64Payload) throws Exception {
        return decryptFromBase64(keyBytes, base64Payload, null);
    }

    /**
     * 从标准 Base64 密文解密，并校验 GCM 附加认证数据（AAD）。
     *
     * <p>AAD 与加密时不一致会直接导致 Tag 校验失败并抛异常（Fail-Closed），
     * 这正是模式 B 信封把请求上下文绑定进密文的手段。</p>
     *
     * @param keyBytes      16 字节密钥
     * @param base64Payload Base64(IV[12] + Ciphertext + Tag[16])
     * @param aad           附加认证数据，须与加密时完全一致
     * @return 解密后的明文
     */
    public static String decryptFromBase64(byte[] keyBytes, String base64Payload, byte[] aad) throws Exception {
        if (StrUtil.isBlank(base64Payload)) {
            return base64Payload;
        }
        byte[] combined = Base64.decode(base64Payload.trim());
        if (combined.length < MIN_PAYLOAD_BYTES) {
            throw new IllegalArgumentException("SM4-GCM 密文长度非法，有效载荷至少需 " + MIN_PAYLOAD_BYTES + " 字节");
        }

        byte[] iv = new byte[DEFAULT_IV_LENGTH];
        System.arraycopy(combined, 0, iv, 0, DEFAULT_IV_LENGTH);

        int cipherWithTagLen = combined.length - DEFAULT_IV_LENGTH;
        byte[] cipherWithTag = new byte[cipherWithTagLen];
        System.arraycopy(combined, DEFAULT_IV_LENGTH, cipherWithTag, 0, cipherWithTagLen);

        byte[] plainBytes = decrypt(keyBytes, iv, cipherWithTag, aad);
        return new String(plainBytes, StandardCharsets.UTF_8);
    }

    /**
     * 从标准 Base64 密文解密（重载方法，传入密钥字符串）
     */
    public static String decryptFromBase64(String keyStr, String base64Payload) throws Exception {
        return decryptFromBase64(resolveKeyBytes(keyStr), base64Payload);
    }

    /**
     * 快速判断字符串是否可能是 SM4-GCM Base64 密文格式
     */
    public static boolean isSm4GcmBase64Payload(String str) {
        if (StrUtil.isBlank(str)) {
            return false;
        }
        String trimmed = str.trim();
        // 28 字节经 Base64 编码后至少为 38 字符
        if (trimmed.length() < 38) {
            return false;
        }
        return trimmed.matches("^[A-Za-z0-9+/=]+$");
    }
}
