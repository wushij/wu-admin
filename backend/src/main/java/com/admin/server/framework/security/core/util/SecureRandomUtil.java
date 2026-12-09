package com.admin.server.framework.security.core.util;

import java.security.SecureRandom;

/**
 * 密码学安全随机数工具。
 *
 * <p>会话密钥、验证码、滑块目标位置这类「被猜中即可绕过安全校验」的随机值，
 * 必须由本类生成。{@code RandomUtil}、{@code Math.random}、{@code ThreadLocalRandom}
 * 底层都是可以由若干次输出反推内部状态的伪随机算法，只能用于蜜罐造数、
 * 图片噪点渲染等与安全无关的场景。</p>
 *
 * <p>{@link SecureRandom} 自身线程安全，这里维护一个共享实例即可。</p>
 */
public final class SecureRandomUtil {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    /** 小写十六进制字符集：长度为 16，恰好与一个半字节的取值一一对应 */
    private static final char[] HEX_DIGITS = "0123456789abcdef".toCharArray();
    /** 纯数字字符集 */
    private static final char[] DIGITS = "0123456789".toCharArray();

    private SecureRandomUtil() {}

    /**
     * 生成指定长度的小写十六进制随机串，每个字符携带 4 bit 熵。
     *
     * @param length 字符长度（如 SM4 密钥 32 位、HMAC-SM3 签名密钥 64 位）
     * @return 随机十六进制串
     */
    public static String randomHex(int length) {
        if (length <= 0) {
            throw new IllegalArgumentException("随机串长度必须为正数");
        }
        byte[] bytes = new byte[(length + 1) / 2];
        SECURE_RANDOM.nextBytes(bytes);
        char[] out = new char[length];
        for (int i = 0; i < length; i++) {
            int value = bytes[i / 2] & 0xFF;
            // 偶数位取高 4 位，奇数位取低 4 位；字符集长度 16 与半字节一一对应，不存在取模偏差
            out[i] = HEX_DIGITS[(i % 2 == 0) ? (value >>> 4) : (value & 0x0F)];
        }
        return new String(out);
    }

    /**
     * 生成指定长度的纯数字随机串，首位允许为 0。
     *
     * @param length 字符长度
     * @return 随机数字串
     */
    public static String randomDigits(int length) {
        return randomFromAlphabet(DIGITS, length);
    }

    /**
     * 生成左闭右开区间 {@code [origin, bound)} 内的随机整数。
     *
     * @param origin 下界（包含）
     * @param bound  上界（不包含），必须大于 origin
     * @return 区间内等概率的随机整数
     */
    public static int randomInt(int origin, int bound) {
        if (origin >= bound) {
            throw new IllegalArgumentException("随机区间非法：origin 必须小于 bound");
        }
        // nextInt(bound) 内部按 2 的幂拆分或拒绝采样，不会产生取模偏差
        return origin + SECURE_RANDOM.nextInt(bound - origin);
    }

    /**
     * 从给定字符集中生成指定长度的随机串。
     *
     * <p>字符集长度不能整除 256 时，直接对字节取模会让靠前的字符出现概率更高。
     * 这里先把超出「字符集长度的最大 256 以内整数倍」的字节丢弃（拒绝采样），
     * 保证每个字符等概率出现。</p>
     *
     * @param alphabet 字符集，长度 1~256
     * @param length   随机串长度
     * @return 随机串
     */
    public static String randomFromAlphabet(char[] alphabet, int length) {
        if (alphabet == null || alphabet.length == 0 || alphabet.length > 256) {
            throw new IllegalArgumentException("字符集长度必须在 1~256 之间");
        }
        if (length <= 0) {
            throw new IllegalArgumentException("随机串长度必须为正数");
        }
        int size = alphabet.length;
        int limit = 256 - (256 % size);
        char[] out = new char[length];
        // 预留一倍余量，减少拒绝采样时的补随机数次数
        byte[] buffer = new byte[Math.max(16, length * 2)];
        int filled = 0;
        while (filled < length) {
            SECURE_RANDOM.nextBytes(buffer);
            for (int i = 0; i < buffer.length && filled < length; i++) {
                int value = buffer[i] & 0xFF;
                if (value < limit) {
                    out[filled++] = alphabet[value % size];
                }
            }
        }
        return new String(out);
    }
}
