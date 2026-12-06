package com.admin.server.framework.security.core.util;

import cn.hutool.core.util.StrUtil;
import org.bouncycastle.crypto.digests.SM3Digest;
import org.bouncycastle.crypto.macs.HMac;
import org.bouncycastle.crypto.params.KeyParameter;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.util.encoders.Hex;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.Security;
import java.util.Locale;

/**
 * 国密 SM3 消息认证码（HMAC-SM3）工具类。
 *
 * <p>标准依据：GM/T 0004-2012《SM3 密码杂凑算法》 + RFC 2104（HMAC 构造）。</p>
 *
 * <p>本类的核心价值是把「计算」与「比较」收敛到一处，避免各处自行实现时出现
 * 非恒定时间比较。字符串摘要一旦用 {@code equals}/{@code equalsIgnoreCase} 比较，
 * 就会在首个不同字符处提前返回，理论上构成时序侧信道；这里统一使用
 * {@link MessageDigest#isEqual(byte[], byte[])} 做常数时间比较。</p>
 */
public final class Sm3HmacUtil {

    private static final char[] HEX_UPPER = "0123456789abcdef".toCharArray();

    static {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    private Sm3HmacUtil() {}

    /**
     * 计算 HMAC-SM3 摘要字节数组。
     *
     * @param keyBytes 密钥字节（原样使用，不做任何编码转换）
     * @param data     待认证数据
     * @return 32 字节 HMAC-SM3 摘要
     */
    public static byte[] hmac(byte[] keyBytes, byte[] data) {
        if (keyBytes == null) {
            throw new IllegalArgumentException("HMAC-SM3 密钥不能为空");
        }
        byte[] effectiveData = data == null ? new byte[0] : data;
        HMac hmac = new HMac(new SM3Digest());
        hmac.init(new KeyParameter(keyBytes));
        hmac.update(effectiveData, 0, effectiveData.length);
        byte[] result = new byte[hmac.getMacSize()];
        hmac.doFinal(result, 0);
        return result;
    }

    /**
     * 计算 HMAC-SM3 摘要（字符串密钥与内容均按 UTF-8 编码），返回 64 位小写十六进制串。
     *
     * @param secretKey 字符串密钥
     * @param content   待认证内容
     * @return 64 位十六进制摘要；密钥为空时返回空串
     */
    public static String hmacHex(String secretKey, String content) {
        if (StrUtil.isBlank(secretKey)) {
            return "";
        }
        byte[] keyBytes = secretKey.getBytes(StandardCharsets.UTF_8);
        byte[] dataBytes = content == null ? new byte[0] : content.getBytes(StandardCharsets.UTF_8);
        return toHex(hmac(keyBytes, dataBytes));
    }

    /**
     * 以原始字节密钥计算 HMAC-SM3，返回 64 位小写十六进制串。
     *
     * <p>用于模式 B 数字信封：会话种子是 32 字节高熵随机数，
     * 若先转成字符串再按 UTF-8 编码会引入额外的编码损耗，必须走字节直通。</p>
     *
     * @param keyBytes 原始密钥字节
     * @param content  待认证内容
     * @return 64 位十六进制摘要
     */
    public static String hmacHex(byte[] keyBytes, String content) {
        byte[] dataBytes = content == null ? new byte[0] : content.getBytes(StandardCharsets.UTF_8);
        return toHex(hmac(keyBytes, dataBytes));
    }

    /**
     * 常数时间校验 HMAC-SM3 签名。
     *
     * @param secretKey     密钥
     * @param content       原始内容
     * @param expectedSign  待校验的签名（十六进制，大小写不敏感）
     * @return 一致返回 true；任一参数为空或格式非法返回 false
     */
    public static boolean verifyHex(String secretKey, String content, String expectedSign) {
        if (StrUtil.isBlank(secretKey) || StrUtil.isBlank(expectedSign)) {
            return false;
        }
        String calculated = hmacHex(secretKey, content);
        return constantTimeEqualsHex(calculated, expectedSign);
    }

    /**
     * 常数时间比较两个十六进制摘要字符串（大小写不敏感）。
     *
     * <p>两侧都先归一化为小写字节再比较，长度不同直接返回 false；
     * 长度相同时由 {@link MessageDigest#isEqual(byte[], byte[])} 保证不因内容差异提前返回。</p>
     *
     * @param left  左侧十六进制串
     * @param right 右侧十六进制串
     * @return 完全一致返回 true
     */
    public static boolean constantTimeEqualsHex(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        byte[] a = left.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        byte[] b = right.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(a, b);
    }

    /**
     * 计算 SM3 摘要（无密钥），返回 64 位小写十六进制串。
     *
     * @param content 待摘要内容
     * @return 64 位十六进制摘要；内容为 null 时返回 null
     */
    public static String digestHex(String content) {
        if (content == null) {
            return null;
        }
        byte[] data = content.getBytes(StandardCharsets.UTF_8);
        SM3Digest digest = new SM3Digest();
        digest.update(data, 0, data.length);
        byte[] out = new byte[digest.getDigestSize()];
        digest.doFinal(out, 0);
        return toHex(out);
    }

    /** 字节数组转小写十六进制串 */
    public static String toHex(byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(HEX_UPPER[(b >> 4) & 0x0F]).append(HEX_UPPER[b & 0x0F]);
        }
        return sb.toString();
    }

    /** 小写十六进制串转字节数组（供测试与互通验证使用） */
    public static byte[] fromHex(String hex) {
        return Hex.decode(hex);
    }
}
