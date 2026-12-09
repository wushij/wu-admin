package com.admin.server.framework.security.core.filter;

import cn.hutool.crypto.SmUtil;
import com.admin.server.framework.config.DynamicConfigProvider;
import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.framework.security.core.RiskPrincipalResolver;
import com.admin.server.framework.security.core.RiskScoringApi;
import com.admin.server.framework.security.core.Sm2EnvelopeService;
import com.admin.server.framework.security.core.util.Sm4GcmUtil;
import com.admin.server.framework.web.core.ApiErrorResponseWriter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.bouncycastle.util.encoders.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * ApiSecurityFilter 全链路安全回归测试。
 *
 * <p>覆盖：SM4-GCM 认证解密、防明文降级、高危接口强制 SM2 数字信封、
 * multipart 路径签名与防重放、2× 时间窗口 Nonce TTL、废除静态密钥静默回退、
 * 路径归一化防绕过以及字面量 + 签名一致性。</p>
 */
public class ApiSecurityFilterTest {

    private static final String CLIENT_ID = "client-unit-test-123456";
    private static final String KEY_HEX = "0123456789abcdef0123456789abcdef";
    private static final String SIGN_KEY = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final String PLAIN_BODY = "{\"username\":\"admin\",\"role\":\"super_admin\"}";

    private ApiSecurityFilter filter;
    private RiskScoringApi antiBotRiskService;
    private DynamicConfigProvider configHelper;
    private Sm2EnvelopeService sm2EnvelopeService;
    private ValueOperations<String, String> valueOps;

    @BeforeEach
    @SuppressWarnings("unchecked")
    public void setUp() {
        configHelper = mock(DynamicConfigProvider.class);
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(ApiSecurityFilter.SESSION_SM4_KEY_PREFIX + CLIENT_ID)).thenReturn(KEY_HEX);
        when(valueOps.get(ApiSecurityFilter.SESSION_SIGN_KEY_PREFIX + CLIENT_ID)).thenReturn(SIGN_KEY);
        when(valueOps.setIfAbsent(anyString(), anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);

        antiBotRiskService = mock(RiskScoringApi.class);
        sm2EnvelopeService = mock(Sm2EnvelopeService.class);
        filter = new ApiSecurityFilter(
                configHelper,
                redisTemplate,
                antiBotRiskService,
                new ApiErrorResponseWriter(new ObjectMapper()),
                sm2EnvelopeService,
                mock(SecurityCryptoProperties.class));

        when(configHelper.isTimestampEnabled()).thenReturn(false);
        when(configHelper.isNonceEnabled()).thenReturn(false);
        when(configHelper.isSm2SignEffective()).thenReturn(false);
        when(configHelper.isSm4EncryptEffective()).thenReturn(true);
        when(configHelper.isSm2EnvelopeEnabled()).thenReturn(false);
        when(configHelper.getSm4SecretKey()).thenReturn(KEY_HEX);
    }

    @Test
    @DisplayName("合法 SM4-GCM 密文可被认证解密，且 Wrapper 同步覆写长度与 getReader")
    public void validGcmPayloadIsDecrypted() throws Exception {
        String cipher = Sm4GcmUtil.encryptToBase64(KEY_HEX, PLAIN_BODY);
        MockHttpServletRequest request = encryptedRequest(cipher);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> dispatchedBody = new AtomicReference<>();
        AtomicReference<Integer> dispatchedLen = new AtomicReference<>();

        FilterChain chain = (req, res) -> {
            dispatchedLen.set(req.getContentLength());
            dispatchedBody.set(req.getReader().readLine());
        };

        filter.doFilterInternal(request, response, chain);

        assertEquals(PLAIN_BODY, dispatchedBody.get());
        assertEquals(PLAIN_BODY.getBytes(StandardCharsets.UTF_8).length, dispatchedLen.get());
        assertEquals(200, response.getStatus());
    }

    @Test
    @DisplayName("篡改 SM4-GCM 认证 Tag 必须返回 403，且不再继续执行过滤器链")
    public void tamperedGcmPayloadIsRejected() throws Exception {
        String cipher = Sm4GcmUtil.encryptToBase64(KEY_HEX, PLAIN_BODY);
        byte[] combined = Base64.decode(cipher);
        combined[combined.length - 1] ^= 0x01;
        String tampered = Base64.toBase64String(combined);

        MockHttpServletRequest request = encryptedRequest(tampered);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainInvoked = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> chainInvoked.set(true);

        filter.doFilterInternal(request, response, chain);

        assertEquals(403, response.getStatus());
        assertFalse(chainInvoked.get());
    }

    @Test
    @DisplayName("历史 CBC 格式密文不再被静默降级解密，必须返回 403")
    public void legacyCbcPayloadIsRejectedWithoutDowngrade() throws Exception {
        String legacyCbc = "000102030405060708090a0b0c0d0e0f" + "00112233445566778899aabbccddeeff";
        MockHttpServletRequest request = encryptedRequest(legacyCbc);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainInvoked = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> chainInvoked.set(true);

        filter.doFilterInternal(request, response, chain);

        assertEquals(403, response.getStatus());
        assertFalse(chainInvoked.get());
    }

    @Test
    @DisplayName("业务处理期间轮换会话密钥时，响应仍使用请求方持有的旧密钥加密")
    public void responseEncryptedWithRequestKeyWhenKeyRotatedDuringHandling() throws Exception {
        String rotatedKey = "fedcba9876543210fedcba9876543210";
        when(valueOps.get(ApiSecurityFilter.SESSION_SM4_KEY_PREFIX + CLIENT_ID))
                .thenReturn(KEY_HEX, rotatedKey);

        String cipher = Sm4GcmUtil.encryptToBase64(KEY_HEX, PLAIN_BODY);
        MockHttpServletRequest request = encryptedRequest(cipher);
        request.addHeader(ApiSecurityFilter.HEADER_ACCEPT_ENCRYPTED, "1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        String rotatedBody = "{\"code\":200,\"data\":{\"sm4Key\":\"" + rotatedKey + "\"}}";
        FilterChain chain = (req, res) -> {
            res.setContentType("application/json;charset=UTF-8");
            res.getWriter().write(rotatedBody);
            res.getWriter().flush();
        };

        filter.doFilterInternal(request, response, chain);

        assertEquals("1", response.getHeader(ApiSecurityFilter.HEADER_ENCRYPTED));
        String encryptedBody = response.getContentAsString(StandardCharsets.UTF_8);
        assertEquals(rotatedBody, Sm4GcmUtil.decryptFromBase64(KEY_HEX, encryptedBody));
    }

    @Test
    @DisplayName("开启 SM4 加密后，常规业务接口主动去掉加密头降级明文必须被拒绝 403")
    public void rejectsPlaintextDowngradeWhenSm4Enabled() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setServletPath("/system/user");
        request.setRequestURI("/api/system/user");
        request.setContentType("application/json;charset=UTF-8");
        request.setContent(PLAIN_BODY.getBytes(StandardCharsets.UTF_8));
        request.addHeader(ApiSecurityFilter.HEADER_CLIENT_ID, CLIENT_ID);

        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainInvoked = new AtomicBoolean(false);
        filter.doFilterInternal(request, response, (req, res) -> chainInvoked.set(true));

        assertEquals(403, response.getStatus());
        assertFalse(chainInvoked.get());
    }

    @Test
    @DisplayName("开启 SM4 加密后，业务 GET 请求即使未带 X-Accept-Encrypted 也必须强制加密响应")
    public void forcesResponseEncryptionWithoutAcceptHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setServletPath("/system/user/list");
        request.setRequestURI("/api/system/user/list");
        request.addHeader(ApiSecurityFilter.HEADER_CLIENT_ID, CLIENT_ID);
        MockHttpServletResponse response = new MockHttpServletResponse();

        String plainResp = "{\"code\":200,\"data\":[{\"id\":1}]}";
        filter.doFilterInternal(request, response, (req, res) -> {
            res.setContentType("application/json;charset=UTF-8");
            res.getWriter().write(plainResp);
            res.getWriter().flush();
        });

        assertEquals(200, response.getStatus());
        assertEquals("1", response.getHeader(ApiSecurityFilter.HEADER_ENCRYPTED));
        String cipherResp = response.getContentAsString(StandardCharsets.UTF_8);
        assertEquals(plainResp, Sm4GcmUtil.decryptFromBase64(KEY_HEX, cipherResp));
    }

    @Test
    @DisplayName("开启 SM2 信封后，高危写接口（如登录）拒绝明文或模式 A 降级")
    public void highRiskEndpointRejectsNonEnvelopeRequest() throws Exception {
        when(configHelper.isSm2EnvelopeEnabled()).thenReturn(true);
        when(sm2EnvelopeService.getActivePublicKey())
                .thenReturn(new Sm2EnvelopeService.PublicKeySnapshot(1, "04" + "a".repeat(128)));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setServletPath("/auth/login");
        request.setRequestURI("/api/auth/login");
        request.setContentType("application/json;charset=UTF-8");
        request.setContent("{\"username\":\"admin\",\"password\":\"123456\"}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainInvoked = new AtomicBoolean(false);

        filter.doFilterInternal(request, response, (req, res) -> chainInvoked.set(true));

        assertEquals(403, response.getStatus());
        assertEquals("1", response.getHeader(ApiSecurityFilter.SM2_KEY_EXPIRED_HEADER));
        assertFalse(chainInvoked.get());
    }

    @Test
    @DisplayName("multipart/form-data 不得跳过时间戳、Nonce 与 URL 路径签名校验")
    public void multipartRequestRequiresTimestampNonceAndSignature() throws Exception {
        when(configHelper.isTimestampEnabled()).thenReturn(true);
        when(configHelper.isNonceEnabled()).thenReturn(true);
        when(configHelper.isSm2SignEffective()).thenReturn(true);
        when(configHelper.isSm4EncryptEffective()).thenReturn(false);

        // 1. 缺头直接 403
        MockHttpServletRequest unsigned = new MockHttpServletRequest();
        unsigned.setMethod("POST");
        unsigned.setServletPath("/system/file/upload");
        unsigned.setRequestURI("/api/system/file/upload");
        unsigned.setContentType("multipart/form-data; boundary=----WebKitFormBoundary");
        MockHttpServletResponse unsignedResp = new MockHttpServletResponse();
        AtomicBoolean invoked1 = new AtomicBoolean(false);
        filter.doFilterInternal(unsigned, unsignedResp, (req, res) -> invoked1.set(true));
        assertEquals(403, unsignedResp.getStatus());
        assertFalse(invoked1.get());

        // 2. 带合法时间戳、Nonce 与空体路径签名则放行，且 Nonce TTL 必须为 660 秒（>= 2×5分钟）
        String ts = String.valueOf(System.currentTimeMillis());
        String nonce = "abcdef0123456789abcdef0123456789";
        String signContent = "POST\n/system/file/upload?tag=a+b\n" + ts + "\n" + nonce + "\n";
        String sig = SmUtil.hmacSm3(SIGN_KEY.getBytes(StandardCharsets.UTF_8)).digestHex(signContent);

        MockHttpServletRequest signed = new MockHttpServletRequest();
        signed.setMethod("POST");
        signed.setServletPath("/system/file/upload");
        signed.setRequestURI("/api/system/file/upload");
        signed.setQueryString("tag=a+b");
        signed.setContentType("multipart/form-data; boundary=----WebKitFormBoundary");
        signed.addHeader(ApiSecurityFilter.HEADER_TIMESTAMP, ts);
        signed.addHeader(ApiSecurityFilter.HEADER_NONCE, nonce);
        signed.addHeader(ApiSecurityFilter.HEADER_CLIENT_ID, CLIENT_ID);
        signed.addHeader(ApiSecurityFilter.HEADER_SIGNATURE, sig);

        MockHttpServletResponse signedResp = new MockHttpServletResponse();
        AtomicBoolean invoked2 = new AtomicBoolean(false);
        filter.doFilterInternal(signed, signedResp, (req, res) -> invoked2.set(true));

        assertEquals(200, signedResp.getStatus());
        assertTrue(invoked2.get(), "携带合法签名的 multipart 请求（含查询串字面量 +）必须通过校验");
        verify(valueOps).setIfAbsent(eq("security:nonce:" + nonce), eq("1"),
                eq(ApiSecurityFilter.NONCE_TTL_SECONDS), eq(TimeUnit.SECONDS));
    }

    @Test
    @DisplayName("伪造或缺失 X-Client-Id 时禁止静默回退静态主密钥")
    public void unknownClientIdDoesNotFallbackToStaticKey() throws Exception {
        String cipher = Sm4GcmUtil.encryptToBase64(KEY_HEX, PLAIN_BODY);
        MockHttpServletRequest request = encryptedRequest(cipher);
        request.removeHeader(ApiSecurityFilter.HEADER_CLIENT_ID);
        request.addHeader(ApiSecurityFilter.HEADER_CLIENT_ID, "forged-client-id-999999");

        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);
        filter.doFilterInternal(request, response, (req, res) -> invoked.set(true));

        assertEquals(403, response.getStatus());
        assertFalse(invoked.get());
    }

    @Test
    @DisplayName("路径规范化可折叠多斜杠、点段、百分号编码与矩阵参数，防止白名单绕过")
    public void normalizesDoubleSlashAndMatrixParameters() {
        assertEquals("/auth/login", ApiSecurityFilter.normalizeRequestPath("//auth//login;jsessionid=xyz"));
        assertEquals("/api/files/secret.txt", ApiSecurityFilter.normalizeRequestPath("/api//files;v=1/secret.txt/"));
        assertEquals("/auth/login", ApiSecurityFilter.normalizeRequestPath("/public/../auth/./login"));
        assertEquals("/auth/login", ApiSecurityFilter.normalizeRequestPath("/%61uth/%6cogin"));
    }

    @Test
    @DisplayName("开启 SM2 信封后，资金高危接口即使发送空请求体也禁止降级，必须拒绝 403")
    public void highRiskEmptyBodyCannotBypassSm2Envelope() throws Exception {
        when(configHelper.isSm2EnvelopeEnabled()).thenReturn(true);
        when(sm2EnvelopeService.getActivePublicKey())
                .thenReturn(new Sm2EnvelopeService.PublicKeySnapshot(1, "04" + "a".repeat(128)));

        for (String path : new String[]{"/pay/order/ORD1001/refund", "/pay/refund/RF2001/retry"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api" + path);
            request.setServletPath(path);
            MockHttpServletResponse response = new MockHttpServletResponse();
            AtomicBoolean chainInvoked = new AtomicBoolean(false);

            filter.doFilterInternal(request, response, (req, res) -> chainInvoked.set(true));

            assertEquals(403, response.getStatus(), "空体高危资金接口不得绕过信封: " + path);
            assertEquals("1", response.getHeader(ApiSecurityFilter.SM2_KEY_EXPIRED_HEADER));
            assertFalse(chainInvoked.get());
        }
    }

    @Test
    @DisplayName("缺失或非法时间戳视为脚本裸撞直接加 +15 分，超窗时钟偏移记 0 分")
    public void missingTimestampScores15WhileSkewScores0() throws Exception {
        when(configHelper.isTimestampEnabled()).thenReturn(true);
        when(configHelper.isSm4EncryptEffective()).thenReturn(false);

        // 1. 完全缺失 X-Timestamp（裸撞） -> +15
        MockHttpServletRequest missingReq = new MockHttpServletRequest("GET", "/api/system/user/list");
        missingReq.setServletPath("/system/user/list");
        missingReq.setRemoteAddr("1.1.1.1");
        MockHttpServletResponse missingResp = new MockHttpServletResponse();
        filter.doFilterInternal(missingReq, missingResp, (req, res) -> {});
        assertEquals(403, missingResp.getStatus());
        verify(antiBotRiskService).addRisk(any(), eq(15), eq("TIMESTAMP_INVALID"), eq("BLOCKED"),
                anyString(), eq("GET"), any(), contains("缺失"));

        // 2. 时钟偏移超窗（如慢了 10 分钟） -> 0 分
        MockHttpServletRequest skewReq = new MockHttpServletRequest("GET", "/api/system/user/list");
        skewReq.setServletPath("/system/user/list");
        skewReq.setRemoteAddr("2.2.2.2");
        skewReq.addHeader(ApiSecurityFilter.HEADER_TIMESTAMP, String.valueOf(System.currentTimeMillis() - 600_000L));
        MockHttpServletResponse skewResp = new MockHttpServletResponse();
        filter.doFilterInternal(skewReq, skewResp, (req, res) -> {});
        assertEquals(403, skewResp.getStatus());
        verify(antiBotRiskService).addRisk(any(), eq(0), eq("TIMESTAMP_INVALID"), eq("BLOCKED"),
                anyString(), eq("GET"), any(), contains("过期"));
    }

    @Test
    @DisplayName("Nonce Redis 写入抛异常时按 Fail-Closed 返回 403 而不抛出 500")
    public void nonceRedisExceptionFailsClosedWith403() throws Exception {
        when(configHelper.isNonceEnabled()).thenReturn(true);
        when(configHelper.isSm4EncryptEffective()).thenReturn(false);
        when(valueOps.setIfAbsent(anyString(), eq("1"), anyLong(), any(TimeUnit.class)))
                .thenThrow(new IllegalStateException("redis timeout"));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/user/list");
        request.setServletPath("/system/user/list");
        request.addHeader(ApiSecurityFilter.HEADER_NONCE, "0123456789abcdef0123456789abcdef");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);

        filter.doFilterInternal(request, response, (req, res) -> invoked.set(true));

        assertEquals(403, response.getStatus());
        assertFalse(invoked.get());
    }

    @Test
    @DisplayName("未通过 HMAC 验签的伪造 Nonce 请求不得写入 Redis，避免洪泛放大")
    public void invalidSignatureDoesNotPolluteNonceRedis() throws Exception {
        when(configHelper.isTimestampEnabled()).thenReturn(true);
        when(configHelper.isNonceEnabled()).thenReturn(true);
        when(configHelper.isSm2SignEffective()).thenReturn(true);
        when(configHelper.isSm4EncryptEffective()).thenReturn(false);

        String ts = String.valueOf(System.currentTimeMillis());
        String nonce = "fedcba9876543210fedcba9876543210";

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/user/list");
        request.setServletPath("/system/user/list");
        request.addHeader(ApiSecurityFilter.HEADER_TIMESTAMP, ts);
        request.addHeader(ApiSecurityFilter.HEADER_NONCE, nonce);
        request.addHeader(ApiSecurityFilter.HEADER_CLIENT_ID, CLIENT_ID);
        request.addHeader(ApiSecurityFilter.HEADER_SIGNATURE, "bad-signature-hex");

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilterInternal(request, response, (req, res) -> {});

        assertEquals(403, response.getStatus());
        // 伪造签名不得写入 Nonce 防重放键（签名失败冷却键除外）
        verify(valueOps, never()).setIfAbsent(startsWith("security:nonce:"), anyString(), anyLong(), any(TimeUnit.class));
        // 签名失败冷却键必须写入，确保并发伪造只计一次分
        verify(valueOps).setIfAbsent(startsWith("security:risk:cd:sign:"), eq("1"), eq(60L), any(TimeUnit.class));
    }

    @Test
    @DisplayName("高危管理写接口（创建用户/重置密码/凭据配置组）强制要求 SM2 数字信封")
    public void highRiskAdminWriteEndpointsRejectPlaintextDowngrade() throws Exception {
        when(configHelper.isSm2EnvelopeEnabled()).thenReturn(true);
        when(sm2EnvelopeService.getActivePublicKey())
                .thenReturn(new Sm2EnvelopeService.PublicKeySnapshot(1, "04" + "a".repeat(128)));

        for (String[] pair : new String[][]{
                {"POST", "/system/user/create"},
                {"PUT", "/system/user/reset-password"},
                {"PUT", "/system/config-group/sms"},
                {"PUT", "/system/config-group/storage"},
                {"PUT", "/system/config-group/thirdParty"}
        }) {
            MockHttpServletRequest request = new MockHttpServletRequest(pair[0], "/api" + pair[1]);
            request.setServletPath(pair[1]);
            request.setContent("{\"test\":1}".getBytes(StandardCharsets.UTF_8));
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilterInternal(request, response, (req, res) -> {});

            assertEquals(403, response.getStatus(), "新增高危管理写接口必须强制校验 SM2 信封: " + pair[1]);
            assertEquals("1", response.getHeader(ApiSecurityFilter.SM2_KEY_EXPIRED_HEADER));
        }
    }

    @Test
    @DisplayName("/auth/info 与 /auth/logout 移出公开免签清单后必须校验签名：无登录态按会话掉线返回 401")
    public void authInfoAndLogoutRequireSignatureWhenEnabled() throws Exception {
        when(configHelper.isSm2SignEffective()).thenReturn(true);
        when(configHelper.isSm4EncryptEffective()).thenReturn(false);

        MockHttpServletRequest infoReq = new MockHttpServletRequest("GET", "/api/auth/info");
        infoReq.setServletPath("/auth/info");
        MockHttpServletResponse infoResp = new MockHttpServletResponse();
        filter.doFilterInternal(infoReq, infoResp, (req, res) -> {});
        assertEquals(401, infoResp.getStatus(), "无登录态缺签名应按会话掉线返回 401，触发前端清理会话");

        MockHttpServletRequest logoutReq = new MockHttpServletRequest("POST", "/api/auth/logout");
        logoutReq.setServletPath("/auth/logout");
        MockHttpServletResponse logoutResp = new MockHttpServletResponse();
        filter.doFilterInternal(logoutReq, logoutResp, (req, res) -> {});
        assertEquals(401, logoutResp.getStatus(), "无登录态缺签名应按会话掉线返回 401，触发前端清理会话");
    }

    @Test
    @DisplayName("已登录用户缺签名仍按 403 拦截并计分，不得降级为 401 放行")
    public void loggedInUserMissingSignatureRejectedWith403() throws Exception {
        when(configHelper.isSm2SignEffective()).thenReturn(true);
        when(configHelper.isSm4EncryptEffective()).thenReturn(false);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/info");
        request.setServletPath("/auth/info");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<RiskPrincipalResolver> mocked = mockStatic(RiskPrincipalResolver.class)) {
            mocked.when(() -> RiskPrincipalResolver.resolve(any()))
                    .thenReturn(RiskPrincipal.ofUser(1L, "127.0.0.1"));
            filter.doFilterInternal(request, response, (req, res) -> {});
        }

        assertEquals(403, response.getStatus(), "已登录缺签名必须维持 403");
        verify(antiBotRiskService).addRisk(any(RiskPrincipal.class), eq(15), eq("SIGN_FAIL"),
                eq("BLOCKED"), anyString(), anyString(), nullable(String.class), anyString());
    }

    @Test
    @DisplayName("附件下载或二进制流响应豁免文本 SM4 加密，直接原样返回文件流")
    public void binaryDownloadResponseBypassesSm4ResponseEncryption() throws Exception {
        when(configHelper.isSm4EncryptEffective()).thenReturn(true);
        byte[] rawFileBytes = new byte[]{0x25, 0x50, 0x44, 0x46, 0x2D, 0x00, 0x01};

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/ticket/attachment/download/9");
        request.setServletPath("/system/ticket/attachment/download/9");
        request.addHeader(ApiSecurityFilter.HEADER_CLIENT_ID, CLIENT_ID);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, (req, res) -> {
            jakarta.servlet.http.HttpServletResponse httpRes = (jakarta.servlet.http.HttpServletResponse) res;
            httpRes.setStatus(200);
            httpRes.setContentType("application/octet-stream");
            httpRes.setHeader(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"test.pdf\"");
            httpRes.getOutputStream().write(rawFileBytes);
        });

        assertEquals(200, response.getStatus());
        assertNull(response.getHeader(ApiSecurityFilter.HEADER_ENCRYPTED));
        assertArrayEquals(rawFileBytes, response.getContentAsByteArray());
    }

    @Test
    @DisplayName("蜜罐路径豁免受 honeypotEnabled 动态控制：关闭态不跳过过滤器，彻底消除 404/403 侧信道")
    public void honeypotExemptionDependsOnHoneypotEnabledSwitch() {
        MockHttpServletRequest internalReq = new MockHttpServletRequest("GET", "/api/system/internal/db-backup");
        MockHttpServletRequest dotEnvReq = new MockHttpServletRequest("GET", "/api/.env");
        MockHttpServletRequest druidReq = new MockHttpServletRequest("GET", "/api/druid/index.html");

        when(configHelper.isHoneypotEnabled()).thenReturn(false);
        assertFalse(filter.shouldNotFilter(internalReq), "蜜罐关闭时 /api/system/internal/* 不得跳过 ApiSecurityFilter");
        assertFalse(filter.shouldNotFilter(dotEnvReq), "蜜罐关闭时 /api/.env 不得跳过 ApiSecurityFilter");
        assertFalse(filter.shouldNotFilter(druidReq), "蜜罐关闭时 /api/druid/* 不得跳过 ApiSecurityFilter");

        when(configHelper.isHoneypotEnabled()).thenReturn(true);
        assertTrue(filter.shouldNotFilter(internalReq), "蜜罐开启时 /api/system/internal/* 应动态豁免验签");
        assertTrue(filter.shouldNotFilter(dotEnvReq), "蜜罐开启时 /api/.env 应动态豁免验签");
        assertTrue(filter.shouldNotFilter(druidReq), "蜜罐开启时 /api/druid/* 应动态豁免验签");
    }

    private MockHttpServletRequest encryptedRequest(String cipherText) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setServletPath("/system/user");
        request.setRequestURI("/api/system/user");
        request.setContentType("application/json;charset=UTF-8");
        request.setContent(cipherText.getBytes(StandardCharsets.UTF_8));
        request.addHeader(ApiSecurityFilter.HEADER_CLIENT_ID, CLIENT_ID);
        request.addHeader(ApiSecurityFilter.HEADER_ENCRYPTED, "1");
        request.addHeader(ApiSecurityFilter.HEADER_ENCRYPTED_PAYLOAD, "SM4-GCM");
        return request;
    }
}
