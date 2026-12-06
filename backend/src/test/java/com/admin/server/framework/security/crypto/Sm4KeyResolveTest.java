package com.admin.server.framework.security.crypto;

import com.admin.server.framework.security.core.util.Sm4GcmUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * SM4 密钥解析回归测试。
 *
 * <p>覆盖 P0 缺陷：{@code resolveKeyBytes} 曾对密钥调用 {@code String.trim()}，
 * 导致以空白字节（{@code 0x00-0x20}、{@code 0xA0}）开头或结尾的 16 字节密钥
 * 被削短而抛异常，随机密钥的失败率约 24%。</p>
 */
class Sm4KeyResolveTest {

    private final SecureRandom random = new SecureRandom();

    @Test
    @DisplayName("含空白字节的 16 字节 Latin-1 密钥必须解析成功且字节完全一致")
    void latin1KeyWithWhitespaceBytesMustResolve() {
        // 逐一覆盖历史上会被 trim 剔除的边界字节
        int[] boundaryBytes = {0x00, 0x01, 0x08, 0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x1F, 0x20, 0xA0};
        for (int boundary : boundaryBytes) {
            for (boolean atHead : new boolean[] {true, false}) {
                byte[] raw = new byte[16];
                random.nextBytes(raw);
                raw[atHead ? 0 : 15] = (byte) boundary;
                String key = new String(raw, StandardCharsets.ISO_8859_1);

                byte[] resolved = Sm4GcmUtil.resolveKeyBytes(key);
                assertArrayEquals(raw, resolved,
                        String.format("首尾空白字节 0x%02X（%s）解析后必须与原始 16 字节完全一致",
                                boundary, atHead ? "首字节" : "末字节"));
            }
        }
    }

    @Test
    @DisplayName("纯空白构成的 16 字节密钥也属于合法密钥，不得被判定为空")
    void allWhitespaceKeyIsValid() {
        byte[] raw = new byte[16];
        java.util.Arrays.fill(raw, (byte) 0x20);
        String key = new String(raw, StandardCharsets.ISO_8859_1);

        byte[] resolved = Sm4GcmUtil.resolveKeyBytes(key);
        assertEquals(16, resolved.length);
        assertArrayEquals(raw, resolved);
    }

    @Test
    @DisplayName("10 万个随机 16 字节密钥必须 100% 解析成功（修复前失败率约 24%）")
    void randomKeysNeverFail() {
        int n = 100_000;
        for (int i = 0; i < n; i++) {
            byte[] raw = new byte[16];
            random.nextBytes(raw);
            String key = new String(raw, StandardCharsets.ISO_8859_1);
            byte[] resolved = Sm4GcmUtil.resolveKeyBytes(key);
            assertArrayEquals(raw, resolved, "第 " + i + " 个随机密钥解析结果不一致");
        }
    }

    @Test
    @DisplayName("32 位十六进制密钥按 hex 解码")
    void hexKeyIsDecoded() {
        String hex = "00112233445566778899aabbccddeeff";
        byte[] expected = new byte[16];
        for (int i = 0; i < 16; i++) {
            expected[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        assertArrayEquals(expected, Sm4GcmUtil.resolveKeyBytes(hex));
    }

    @Test
    @DisplayName("空密钥与长度非法密钥必须抛出明确异常")
    void invalidKeysThrow() {
        assertThrows(IllegalArgumentException.class, () -> Sm4GcmUtil.resolveKeyBytes(null));
        assertThrows(IllegalArgumentException.class, () -> Sm4GcmUtil.resolveKeyBytes(""));
        // 15 字节既不是 32 位 hex，也不足 16 字节
        assertThrows(IllegalArgumentException.class, () -> Sm4GcmUtil.resolveKeyBytes("0123456789abcde"));
        assertThrows(IllegalArgumentException.class, () -> Sm4GcmUtil.resolveKeyBytes("0123456789abcdefg"));
    }

    @Test
    @DisplayName("含空白字节的密钥可完成 SM4-GCM 加解密往返")
    void encryptDecryptRoundTripWithWhitespaceKey() throws Exception {
        byte[] raw = new byte[16];
        random.nextBytes(raw);
        raw[0] = (byte) 0x0A;  // LF
        raw[15] = (byte) 0xA0; // NBSP
        String key = new String(raw, StandardCharsets.ISO_8859_1);

        String plain = "{\"username\":\"admin\",\"note\":\"国密往返验证\"}";
        byte[] keyBytes = Sm4GcmUtil.resolveKeyBytes(key);
        String cipher = Sm4GcmUtil.encryptToBase64(keyBytes, plain);
        String back = Sm4GcmUtil.decryptFromBase64(keyBytes, cipher);
        assertEquals(plain, back);
    }
}
