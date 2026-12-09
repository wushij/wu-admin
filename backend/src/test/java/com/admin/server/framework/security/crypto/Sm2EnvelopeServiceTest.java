package com.admin.server.framework.security.crypto;

import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.Sm2EnvelopeService;
import com.admin.server.framework.security.core.util.Sm2Util;
import com.admin.server.framework.security.core.util.Sm3HmacUtil;
import com.admin.server.framework.security.core.util.Sm4GcmUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import java.util.concurrent.TimeUnit;

/**
 * SM2 模式 B 数字信封测试。
 *
 * <p>覆盖三个安全关键点：双向子密钥隔离、AAD 上下文绑定、密钥版本与重放防护。
 * 这些属性一旦失效，信封就退化成「一把共享密钥 + 无上下文绑定」，
 * 失去模式 B 相对会话密钥模式的核心价值。</p>
 */
@DisplayName("SM2 模式 B 数字信封")
class Sm2EnvelopeServiceTest {

    private Sm2EnvelopeService envelopeService;
    private SecurityCryptoProperties properties;
    private ValueOperations<String, String> valueOps;
    private String publicKeyHex;
    private String privateKeyHex;

    @BeforeEach
    void setUp() {
        Sm2Util.Sm2KeyPair pair = Sm2Util.generateKeyPair();
        publicKeyHex = pair.publicKeyHex();
        privateKeyHex = pair.privateKeyHex();

        properties = mock(SecurityCryptoProperties.class);
        SecurityCryptoProperties.Sm2Properties sm2Props = new SecurityCryptoProperties.Sm2Properties();
        sm2Props.setKeyVersion(1);
        sm2Props.setPrivateKey(privateKeyHex);
        sm2Props.setPublicKey(publicKeyHex);
        sm2Props.setEnvelopeTtlMs(300_000L);
        when(properties.getSm2()).thenReturn(sm2Props);
        when(properties.getActiveSm2PrivateKey()).thenReturn(privateKeyHex);
        when(properties.getActiveSm2PublicKey()).thenReturn(publicKeyHex);
        when(properties.resolveSm2PrivateKey(1)).thenReturn(privateKeyHex);

        // Redis 用 mock：setIfAbsent 首次返回 true，模拟 nonce 未被使用
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        this.valueOps = ops;
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenReturn(true);

        // 生产类已改为构造器注入：SecurityCryptoProperties、StringRedisTemplate
        envelopeService = new Sm2EnvelopeService(properties, redisTemplate);
    }

    /** 构造一个合法信封（模拟客户端行为） */
    private String buildEnvelope(String seedBase64, long ts, String nonce) throws Exception {
        String json = String.format("{\"k\":\"%s\",\"ts\":%d,\"nonce\":\"%s\"}", seedBase64, ts, nonce);
        return Sm2Util.encryptHex(publicKeyHex, json);
    }

    @Test
    @DisplayName("正常解封并派生双向隔离的子密钥")
    void openEnvelopeDerivesIsolatedKeys() throws Exception {
        byte[] seed = new byte[32];
        Arrays.fill(seed, (byte) 0x5A);
        String seedBase64 = Base64.getEncoder().encodeToString(seed);
        long ts = System.currentTimeMillis();
        String nonce = "abcdef0123456789abcdef0123456789";

        Sm2EnvelopeService.EnvelopeContext ctx = envelopeService.openEnvelope(
                buildEnvelope(seedBase64, ts, nonce), "1", String.valueOf(ts), nonce,
                "POST", "/auth/login");

        assertNotNull(ctx);
        assertEquals(1, ctx.keyVersion());
        assertEquals(nonce, ctx.nonce());
        // 双向子密钥必须不同，否则「响应密钥泄露不影响请求」的设计目标落空
        assertNotEquals(ctx.requestKey16(), ctx.responseKey16(), "请求与响应子密钥必须隔离");
        assertEquals(16, ctx.requestKey16().length());
        assertEquals(16, ctx.responseKey16().length());
    }

    @Test
    @DisplayName("请求与响应 AAD 因 RESP 标识而不同")
    void requestAndResponseAadDiffer() {
        byte[] reqAad = envelopeService.buildRequestAad("POST", "/auth/login", 1000L, "n", 1);
        byte[] respAad = envelopeService.buildResponseAad("POST", "/auth/login", 1000L, "n", 1);
        assertFalse(Arrays.equals(reqAad, respAad), "响应 AAD 必须额外包含 RESP 标识");
        assertTrue(new String(respAad, StandardCharsets.UTF_8).endsWith("\nRESP"));
    }

    @Test
    @DisplayName("AAD 绑定方法：换方法后认证必须失败")
    void aadBindsMethod() throws Exception {
        byte[] seed = new byte[32];
        String seedBase64 = Base64.getEncoder().encodeToString(seed);
        long ts = System.currentTimeMillis();
        String nonce = "abcdef0123456789abcdef0123456789";
        String envelope = buildEnvelope(seedBase64, ts, nonce);

        Sm2EnvelopeService.EnvelopeContext ctx = envelopeService.openEnvelope(
                envelope, "1", String.valueOf(ts), nonce, "POST", "/auth/login");

        // 用正确上下文加密
        String cipher = envelopeService.encryptResponseBody(ctx, "{\"ok\":true}");

        // 构造一个「方法不同」的上下文，用同一把密钥解密应失败
        byte[] wrongAad = envelopeService.buildRequestAad("PUT", "/auth/login", ts, nonce, 1);
        byte[] keyBytes = Sm4GcmUtil.resolveKeyBytes(ctx.requestKey16());
        assertThrows(Exception.class,
                () -> Sm4GcmUtil.decryptFromBase64(keyBytes, cipher, wrongAad),
                "AAD 方法不一致时必须认证失败");
    }

    @Test
    @DisplayName("AAD 绑定路径：换路径后认证必须失败")
    void aadBindsPath() throws Exception {
        byte[] seed = new byte[32];
        String seedBase64 = Base64.getEncoder().encodeToString(seed);
        long ts = System.currentTimeMillis();
        String nonce = "abcdef0123456789abcdef0123456789";

        Sm2EnvelopeService.EnvelopeContext ctx = envelopeService.openEnvelope(
                buildEnvelope(seedBase64, ts, nonce), "1", String.valueOf(ts), nonce,
                "POST", "/auth/login");

        String cipher = envelopeService.encryptResponseBody(ctx, "{\"ok\":true}");
        byte[] wrongAad = envelopeService.buildResponseAad("POST", "/auth/register", ts, nonce, 1);
        byte[] keyBytes = Sm4GcmUtil.resolveKeyBytes(ctx.responseKey16());

        assertThrows(Exception.class,
                () -> Sm4GcmUtil.decryptFromBase64(keyBytes, cipher, wrongAad),
                "AAD 路径不一致时必须认证失败");
    }

    @Test
    @DisplayName("信封时间戳与请求头不一致必须拒绝")
    void timestampMismatchRejected() throws Exception {
        byte[] seed = new byte[32];
        String seedBase64 = Base64.getEncoder().encodeToString(seed);
        long ts = System.currentTimeMillis();
        String nonce = "abcdef0123456789abcdef0123456789";
        String envelope = buildEnvelope(seedBase64, ts, nonce);

        assertThrows(IllegalArgumentException.class,
                () -> envelopeService.openEnvelope(envelope, "1", String.valueOf(ts + 1), nonce,
                        "POST", "/auth/login"),
                "信封内时间戳与请求头不一致时必须拒绝");
    }

    @Test
    @DisplayName("过期信封必须拒绝")
    void expiredEnvelopeRejected() throws Exception {
        byte[] seed = new byte[32];
        String seedBase64 = Base64.getEncoder().encodeToString(seed);
        long expiredTs = System.currentTimeMillis() - 10 * 60 * 1000L; // 10 分钟前，超出 5 分钟窗口
        String nonce = "abcdef0123456789abcdef0123456789";
        String envelope = buildEnvelope(seedBase64, expiredTs, nonce);

        assertThrows(IllegalStateException.class,
                () -> envelopeService.openEnvelope(envelope, "1", String.valueOf(expiredTs), nonce,
                        "POST", "/auth/login"),
                "超出时间窗口的信封必须拒绝");
    }

    @Test
    @DisplayName("缺少信封头必须拒绝")
    void missingEnvelopeRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> envelopeService.openEnvelope(null, "1", null, null, "POST", "/auth/login"));
        assertThrows(IllegalArgumentException.class,
                () -> envelopeService.openEnvelope("", "1", null, null, "POST", "/auth/login"));
    }

    @Test
    @DisplayName("种子过短必须拒绝")
    void shortSeedRejected() throws Exception {
        byte[] shortSeed = new byte[8]; // 少于 16 字节
        String seedBase64 = Base64.getEncoder().encodeToString(shortSeed);
        long ts = System.currentTimeMillis();
        String nonce = "abcdef0123456789abcdef0123456789";
        String envelope = buildEnvelope(seedBase64, ts, nonce);

        assertThrows(IllegalArgumentException.class,
                () -> envelopeService.openEnvelope(envelope, "1", String.valueOf(ts), nonce,
                        "POST", "/auth/login"),
                "过短的种子必须拒绝");
    }

    @Test
    @DisplayName("密钥版本失效时抛出可识别的版本异常")
    void keyVersionMismatchThrows() {
        // 让 resolveSm2PrivateKey(2) 抛出「版本失配」
        when(properties.resolveSm2PrivateKey(2)).thenThrow(
                new SecurityCryptoProperties.Sm2KeyVersionMismatchException("v2 已失效"));

        assertThrows(SecurityCryptoProperties.Sm2KeyVersionMismatchException.class,
                () -> envelopeService.openEnvelope("deadbeef", "2", null, null, "POST", "/auth/login"));
    }

    @Test
    @DisplayName("SM3-HMAC 派生结果与手工计算一致")
    void deriveSubKeyMatchesManualHmac() {
        byte[] seed = new byte[16];
        Arrays.fill(seed, (byte) 1);
        String derived = ReflectionTestUtils.invokeMethod(
                envelopeService, "deriveSubKey16", seed, Sm2EnvelopeService.REQUEST_KEY_SALT);

        byte[] mac = Sm3HmacUtil.hmac(seed, Sm2EnvelopeService.REQUEST_KEY_SALT.getBytes(StandardCharsets.UTF_8));
        String expected = new String(Arrays.copyOf(mac, 16), StandardCharsets.ISO_8859_1);

        assertEquals(expected, derived, "派生子密钥必须与 HMAC-SM3 前 16 字节严格一致");
    }

    @Test
    @DisplayName("信封防重放 Nonce TTL 必须大于 2 倍时间窗口，彻底封堵未来时间戳二次重放")
    void envelopeNonceTtlCoversDoubleWindowPlusMargin() throws Exception {
        byte[] seed = new byte[32];
        Arrays.fill(seed, (byte) 0x33);
        String seedBase64 = Base64.getEncoder().encodeToString(seed);
        long ts = System.currentTimeMillis();
        String nonce = "fedcba9876543210fedcba9876543210";

        envelopeService.openEnvelope(
                buildEnvelope(seedBase64, ts, nonce), "1", String.valueOf(ts), nonce,
                "POST", "/auth/login");

        // 5 分钟（300_000ms）窗口对应 2×300s + 60s = 660 秒 TTL
        verify(valueOps).setIfAbsent(
                "security:sm2-envelope:nonce:" + nonce,
                "1",
                660L,
                TimeUnit.SECONDS);
    }
}
