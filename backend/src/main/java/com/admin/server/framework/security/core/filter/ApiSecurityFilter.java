package com.admin.server.framework.security.core.filter;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.SmUtil;
import cn.hutool.crypto.digest.HMac;
import cn.hutool.json.JSONUtil;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.util.ClientIpUtils;
import com.admin.server.framework.config.DynamicConfigProvider;
import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.HoneypotPaths;
import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.framework.security.core.RiskPrincipalResolver;
import com.admin.server.framework.security.core.RiskScoringApi;
import com.admin.server.framework.security.core.SecurityPathRules;
import com.admin.server.framework.security.core.Sm2EnvelopeService;
import com.admin.server.framework.security.core.util.Sm3HmacUtil;
import com.admin.server.framework.security.core.util.Sm4GcmUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;
import org.springframework.web.util.UriUtils;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * 全链路 API 安全防护与反爬风控过滤器。
 *
 * <p>支持：时间戳校验（±5 分钟窗口）、Nonce 随机数防重放（11 分钟 Redis TTL，严格大于 2× 时间窗口）、
 * HMAC-SM3 会话临时密钥数字签名（含 multipart 路径签名校验，禁止静默回退静态主密钥）、
 * 服务端强制防降级 SM2-SM4-GCM 数字信封与 SM4-GCM 报文认证加解密。</p>
 *
 * <p>报文加密仅支持国密 SM4-GCM（AEAD），认证 Tag 校验失败或明文降级一律拒绝请求（Fail-Closed）。</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RequiredArgsConstructor
public class ApiSecurityFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(ApiSecurityFilter.class);

    public static final String HEADER_TIMESTAMP = "X-Timestamp";
    public static final String HEADER_NONCE = "X-Nonce";
    public static final String HEADER_SIGNATURE = "X-Signature";
    public static final String HEADER_ENCRYPTED = "X-Encrypted";
    public static final String HEADER_ENCRYPTED_PAYLOAD = "X-Encrypted-Payload";
    public static final String HEADER_ACCEPT_ENCRYPTED = "X-Accept-Encrypted";
    /** 客户端内存内随机 ID，用于从 Redis 查找临时会话密钥 */
    public static final String HEADER_CLIENT_ID = "X-Client-Id";
    /** 会话签名临时密钥 Redis 前缀（与 AuthController 中定义保持一致） */
    public static final String SESSION_SIGN_KEY_PREFIX = "security:session-sign:";
    /** 会话 SM4 加密密钥 Redis 前缀（与 AuthController 中保持一致） */
    public static final String SESSION_SM4_KEY_PREFIX = "security:session-sm4:";

    /** 模式 B 信封上下文在 request 中的属性名，供响应加密阶段读取 */
    private static final String ATTR_SM2_ENVELOPE_CONTEXT = "WU_SM2_ENVELOPE_CONTEXT";

    /** SM2 密钥版本失效响应头，提示客户端刷新公钥后重试 */
    public static final String SM2_KEY_EXPIRED_HEADER = "X-Sm2-Key-Expired";

    /** 时间戳失败留痕的冷却键前缀与时长，避免每个失败请求都落一条安全事件 */
    private static final String TIMESTAMP_TRACE_COOLDOWN_PREFIX = "security:risk:cd:ts:";
    private static final long TIMESTAMP_TRACE_COOLDOWN_SECONDS = 300L;

    /** 签名失败计分冷却键前缀与时长：同主体 60 秒内只记一次，避免并发批量漏签瞬间顶满封禁阈值 */
    private static final String SIGN_FAIL_COOLDOWN_PREFIX = "security:risk:cd:sign:";
    private static final long SIGN_FAIL_COOLDOWN_SECONDS = 60L;

    /** 会话掉线（无有效登录态）缺签名的低风险分值，仅用于留痕，不触发封禁 */
    private static final int SIGN_FAIL_OFFLINE_DELTA = 5;

    /** 时间戳允许偏差：±5 分钟（总合法时间跨度为 10 分钟） */
    private static final long MAX_TIMESTAMP_DIFF_MS = 5 * 60 * 1000L;

    /** Nonce 防重放 TTL：严格大于 2× 时间窗口（10 分钟 + 60 秒余量 = 660 秒），彻底消除二次重放窗口 */
    static final long NONCE_TTL_SECONDS = (MAX_TIMESTAMP_DIFF_MS * 2L) / 1000L + 60L;

    /** JSON 请求体最大字节数，防止超大请求体占满内存 */
    private static final int MAX_BODY_BYTES = 1024 * 1024;

    private static final Set<String> EXCLUDE_PATH_PREFIXES = Set.of(
            "/doc.html",
            "/v3/api-docs",
            "/swagger-ui",
            "/webjars",
            "/favicon.ico",
            "/files",
            "/storage/files",
            "/ws",
            "/pay/notify",
            // 文件下载/预览/文本读取与各类导出使用原生 axios / uni.downloadFile，
            // 无法携带 X-Timestamp/X-Nonce/X-Signature；这些接口自身已有登录态和 @RequirePermission 校验。
            "/system/file/download",
            "/system/file/preview",
            "/system/file/text",
            "/system/export",
            "/monitor/api-access/export",
            "/monitor/online/export",
            "/tool/gen/download"
    );

    private final DynamicConfigProvider dynamicConfigProvider;

    private final StringRedisTemplate stringRedisTemplate;

    private final RiskScoringApi antiBotRiskService;

    private final com.admin.server.framework.web.core.ApiErrorResponseWriter errorResponseWriter;

    private final Sm2EnvelopeService sm2EnvelopeService;

    private final SecurityCryptoProperties securityCryptoProperties;

    /**
     * 公开认证接口（登录前调用，尚未持有会话密钥）：开启签名后仍允许不带 X-Signature 调用。
     * <p>/auth/info 与 /auth/logout 属于已登录态接口，移出此清单以强制校验 X-Signature 会话签名。</p>
     */
    private static final Set<String> PUBLIC_AUTH_URIS = Set.of(
            "/auth/config",
            "/auth/sm2-public-key",
            "/auth/login",
            "/auth/register",
            "/auth/captcha",
            "/auth/sms-code",
            "/auth/sms-code/verify",
            "/auth/email-code",
            "/auth/forgot-password/check",
            "/auth/forgot-password/sms-code",
            "/auth/forgot-password/reset",
            "/auth/slider-challenge",
            "/auth/slider-verify",
            "/auth/session-sign-init"
    );

    /**
     * 开启 SM2 数字信封后服务端强制要求模式 B（SM2-SM4-GCM）加密的高危写接口清单。
     * <p>与 PC 端与移动端 {@code ENVELOPE_PATHS} 保持逐一对齐，防止攻击者删去加密头将高危请求降级为明文。</p>
     */
    private static final Set<String> ENVELOPE_REQUIRED_PATHS = Set.of(
            "/auth/login",
            "/auth/register",
            "/auth/forgot-password/reset",
            "/auth/sms-code",
            "/auth/email-code",
            "/auth/forgot-password/sms-code",
            "/auth/profile/password",
            "/auth/profile/password/sms-reset",
            "/auth/profile/password/email-reset",
            "/auth/profile/mobile",
            "/auth/profile/email",
            "/auth/profile/mobile/sms-code",
            "/auth/profile/email/code",
            "/auth/profile/password/sms-code",
            "/auth/profile/password/email-code",
            "/system/user/create",
            "/system/user/reset-password",
            "/system/config-group/payment",
            "/system/config-group/test-payment",
            "/system/config-group/storage",
            "/system/config-group/test-storage",
            "/system/config-group/sms",
            "/system/config-group/test-sms",
            "/system/config-group/email",
            "/system/config-group/test-email",
            "/system/config-group/file",
            "/system/config-group/thirdParty",
            "/system/config-group/ai",
            "/system/config-group/security",
            "/system/config-group/web-search/tavily-usage",
            "/system/config-group/web-search/test-custom"
    );

    /** 动态路径的高危资金操作接口（退款与退款重试），开启 SM2 信封时同样强制模式 B */
    private static final List<Pattern> ENVELOPE_REQUIRED_PATTERNS = List.of(
            Pattern.compile("^/pay/order/[^/]+/refund$"),
            Pattern.compile("^/pay/refund/[^/]+/retry$")
    );

    /** SSE 流式端点：保留请求验签与请求解密，但响应体为增量推流，不可整体 SM4 加密 */
    private static final Set<String> STREAMING_URI_SUFFIXES = Set.of(
            "/ai/chat/stream"
    );

    /** 完全匿名可达的引导接口：豁免时间戳与 Nonce，避免客户端握手前死锁 */
    private static final Set<String> ANONYMOUS_BOOTSTRAP_URIS = Set.of(
            "/auth/config",
            "/auth/sm2-public-key"
    );

    private boolean isAnonymousBootstrapUri(String normalizedServletPath) {
        return normalizedServletPath != null && ANONYMOUS_BOOTSTRAP_URIS.contains(normalizedServletPath);
    }

    private boolean isLogoutUri(String normalizedServletPath) {
        return "/auth/logout".equals(normalizedServletPath);
    }

    private boolean isStreamingUri(String normalizedServletPath) {
        if (normalizedServletPath == null) {
            return false;
        }
        for (String suffix : STREAMING_URI_SUFFIXES) {
            if (normalizedServletPath.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    private boolean isPublicAuthUri(String normalizedServletPath) {
        return normalizedServletPath != null && PUBLIC_AUTH_URIS.contains(normalizedServletPath);
    }

    /** 判断指定写方法与规范化路径是否属于强制 SM2 数字信封保护的高危接口 */
    private boolean requiresSm2Envelope(String method, String normalizedServletPath) {
        if (StrUtil.isBlank(normalizedServletPath) || StrUtil.isBlank(method)) {
            return false;
        }
        String upper = method.trim().toUpperCase(Locale.ROOT);
        if (!"POST".equals(upper) && !"PUT".equals(upper) && !"PATCH".equals(upper)) {
            return false;
        }
        if (ENVELOPE_REQUIRED_PATHS.contains(normalizedServletPath)) {
            return true;
        }
        for (Pattern pattern : ENVELOPE_REQUIRED_PATTERNS) {
            if (pattern.matcher(normalizedServletPath).matches()) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String normalizedUri = normalizeRequestPath(request.getRequestURI());
        // 仅在蜜罐开启时动态豁免诱饵路径，避免关闭态下因跳过时间戳/签名校验产生 404 vs 403 状态码侧信道
        if (dynamicConfigProvider.isHoneypotEnabled() && HoneypotPaths.matches(normalizedUri)) {
            return true;
        }
        for (String prefix : EXCLUDE_PATH_PREFIXES) {
            if (matchesPrefix(normalizedUri, prefix) || matchesPrefix(normalizedUri, "/api" + prefix)) {
                return true;
            }
        }
        return false;
    }

    /** 精确匹配路径或其子路径，避免 contains 把未来新增的业务路径误排除 */
    private boolean matchesPrefix(String uri, String prefix) {
        return uri != null && (uri.equals(prefix) || uri.startsWith(prefix + "/"));
    }

    /**
     * 规范化路径：统一委托 {@link SecurityPathRules#normalizePath(String)}，保证全链过滤器路径判定口径一致。
     */
    static String normalizeRequestPath(String rawPath) {
        return SecurityPathRules.normalizePath(rawPath);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String clientIp = ClientIpUtils.resolve(request);
        String userAgent = request.getHeader("User-Agent");
        String uri = request.getRequestURI();
        String method = request.getMethod();

        // 0.1 OPTIONS 预检请求直接放行
        if ("OPTIONS".equalsIgnoreCase(method)) {
            filterChain.doFilter(request, response);
            return;
        }

        // 0.2 识别 multipart/form-data：不得跳过时间戳、Nonce 与 URL 路径签名校验，
        // 仅在后续阶段跳过读取原始二进制请求体与请求体解密，彻底堵住伪造 multipart 头绕过签名与防重放的缺口。
        String contentType = request.getContentType();
        boolean isMultipart = contentType != null
                && contentType.toLowerCase(Locale.ROOT).startsWith("multipart/form-data");

        // 1. 读取系统安全开关（需同时配置有效密钥才视为生效）
        boolean timestampEnabled = dynamicConfigProvider.isTimestampEnabled();
        boolean nonceEnabled = dynamicConfigProvider.isNonceEnabled();
        boolean sm3SignEnabled = dynamicConfigProvider.isSm2SignEffective();
        boolean sm4EncryptEnabled = dynamicConfigProvider.isSm4EncryptEffective();
        boolean sm2EnvelopeEnabled = dynamicConfigProvider.isSm2EnvelopeEnabled();

        String normalizedServletPath = servletPathForSign(request);
        boolean anonymousBootstrap = isAnonymousBootstrapUri(normalizedServletPath);
        boolean isPublicAuth = isPublicAuthUri(normalizedServletPath);

        // 2. 时间戳校验（区分「恶意裸撞缺/改头」与「正常客户端时钟偏移」）
        String timestampStr = request.getHeader(HEADER_TIMESTAMP);
        if (timestampEnabled && !anonymousBootstrap) {
            if (StrUtil.isBlank(timestampStr)) {
                recordTimestampFailure(request, uri, method, userAgent, 15, 60L, "缺失 X-Timestamp 请求头");
                writeError(response, 403, "请求已被拒绝：缺失 X-Timestamp 请求头");
                return;
            }
            try {
                long timestamp = Long.parseLong(timestampStr);
                long diff = Math.abs(System.currentTimeMillis() - timestamp);
                if (diff > MAX_TIMESTAMP_DIFF_MS) {
                    recordTimestampFailure(request, uri, method, userAgent, 0,
                            TIMESTAMP_TRACE_COOLDOWN_SECONDS, "时间戳无效或已过期 (diff=" + diff + "ms)");
                    writeError(response, 403, "请求已被拒绝：时间戳无效或已过期");
                    return;
                }
            } catch (NumberFormatException e) {
                recordTimestampFailure(request, uri, method, userAgent, 15, 60L, "非法时间戳格式");
                writeError(response, 403, "请求已被拒绝：非法时间戳格式");
                return;
            }
        }

        // 3. Nonce 格式预校验（先仅验证格式；待 HMAC 验签通过后再写 Redis，防止未授权请求洪泛放大 Redis 键）
        String nonce = request.getHeader(HEADER_NONCE);
        boolean checkNonce = nonceEnabled && !anonymousBootstrap;
        if (checkNonce) {
            if (StrUtil.isBlank(nonce)) {
                antiBotRiskService.addRisk(resolveSubject(request), 10, "ANTI_REPLAY", "BLOCKED",
                        uri, method, userAgent, "缺失 X-Nonce 请求头");
                writeError(response, 403, "请求已被拒绝：缺失 X-Nonce 请求头");
                return;
            }
            if (!nonce.matches("[0-9a-fA-F-]{16,64}")) {
                antiBotRiskService.addRisk(resolveSubject(request), 10, "ANTI_REPLAY", "BLOCKED",
                        uri, method, userAgent, "非法 X-Nonce 格式");
                writeError(response, 403, "请求已被拒绝：非法 X-Nonce 格式");
                return;
            }
        }

        // 读取原始 Body（multipart 上传不读取二进制流，使用空串参与路径签名，与前端 FormData 签名口径一致）
        byte[] rawBodyBytes = new byte[0];
        String rawBodyString = "";
        String effectiveBodyStr = "";
        if (!isMultipart) {
            rawBodyBytes = readBodyWithLimit(request, response, clientIp, uri, method, userAgent);
            if (rawBodyBytes == null) {
                return;
            }
            rawBodyString = new String(rawBodyBytes, StandardCharsets.UTF_8);
            effectiveBodyStr = rawBodyString.trim();
            if (effectiveBodyStr.startsWith("\"") && effectiveBodyStr.endsWith("\"") && effectiveBodyStr.length() > 2) {
                effectiveBodyStr = effectiveBodyStr.substring(1, effectiveBodyStr.length() - 1);
            }
        }

        // 4. 国密 HMAC-SM3 数字签名校验（严格依赖 Redis 会话临时密钥，禁止静默回退静态主密钥）
        String signature = request.getHeader(HEADER_SIGNATURE);
        if (sm3SignEnabled) {
            if (StrUtil.isBlank(signature)) {
                if (!isPublicAuth) {
                    rejectSignature(request, response, uri, method, userAgent,
                            "缺失 X-Signature 签名头", "请求已被拒绝：缺失 X-Signature 签名头");
                    return;
                }
            } else {
                String signKey = resolveSignKey(request);
                if (StrUtil.isBlank(signKey)) {
                    if (!isPublicAuth) {
                        rejectSignature(request, response, uri, method, userAgent,
                                "签名密钥缺失或已过期",
                                "请求已被拒绝：签名密钥缺失或已过期，请重新初始化会话");
                        return;
                    }
                } else {
                    try {
                        String fullPath = buildSignedPath(normalizedServletPath, request.getQueryString());
                        String signContent = method + "\n"
                                + fullPath + "\n"
                                + StrUtil.nullToEmpty(timestampStr) + "\n"
                                + StrUtil.nullToEmpty(nonce) + "\n"
                                + effectiveBodyStr;

                        byte[] keyBytes = signKey.getBytes(StandardCharsets.UTF_8);
                        HMac hmac = SmUtil.hmacSm3(keyBytes);
                        String expectedSignature = hmac.digestHex(signContent);

                        if (!Sm3HmacUtil.constantTimeEqualsHex(expectedSignature, signature)) {
                            recordSignFailure(resolveSubject(request), 25, "SIGN_FAIL",
                                    uri, method, userAgent, "数字签名不匹配 (HMAC-SM3 digest mismatch)");
                            writeError(response, 403, "请求已被拒绝：数字签名验证失败");
                            return;
                        }
                    } catch (Exception e) {
                        log.error("签名验证异常: {}", e.getMessage());
                        writeError(response, 403, "请求已被拒绝：数字签名校验异常");
                        return;
                    }
                }
            }
        }

        // 4.1 写入 Nonce 防重放标记（在验签通过后执行，避免未持合法密钥的伪造请求写入 Redis；TTL = 660s，Fail-Closed）
        if (checkNonce && !consumeNonceOrReject(request, response, nonce, uri, method, userAgent)) {
            return;
        }

        // 5. 请求体认证解密与防明文降级校验
        byte[] dispatchBodyBytes = rawBodyBytes;
        String isEncryptedHeader = request.getHeader(HEADER_ENCRYPTED);
        String encryptedPayloadType = request.getHeader(HEADER_ENCRYPTED_PAYLOAD);
        boolean isSm2EnvelopeHeader = Sm2EnvelopeService.PROTOCOL_MODE.equalsIgnoreCase(
                StrUtil.trimToEmpty(encryptedPayloadType));
        boolean isSm2Envelope = sm2EnvelopeEnabled && isSm2EnvelopeHeader;

        if (!sm2EnvelopeEnabled && isSm2EnvelopeHeader) {
            log.warn("SM2 信封已被管理员关闭，拒绝信封请求（路径={}）", uri);
            response.setHeader(SM2_KEY_EXPIRED_HEADER, "1");
            writeError(response, 403, "服务端已关闭 SM2 信封通道，请刷新页面后重试");
            return;
        }

        boolean isRequestEncrypted = !isMultipart && (isSm2Envelope
                || "1".equals(isEncryptedHeader)
                || "true".equalsIgnoreCase(isEncryptedHeader)
                || "SM4-GCM".equalsIgnoreCase(encryptedPayloadType));

        // 5.1 高危写接口防降级：开启 SM2 信封且服务端已装配有效公钥时，
        // 即使发送空 Body（如全额退款、退款重试）也强制要求走 SM2 数字信封，堵死删 Body 绕过校验
        if (!isMultipart
                && sm2EnvelopeEnabled
                && requiresSm2Envelope(method, normalizedServletPath)
                && sm2EnvelopeService.getActivePublicKey() != null
                && (!isSm2Envelope || StrUtil.isBlank(rawBodyString))) {
            log.warn("高危接口拒绝非 SM2 信封或空密文降级请求（路径={}，clientId={}）",
                    normalizedServletPath, request.getHeader(HEADER_CLIENT_ID));
            recordCryptoRisk(request, 20, "CRYPTO_DOWNGRADE", uri, method, userAgent,
                    "高危敏感接口拒绝明文/非 SM2 数字信封降级请求");
            response.setHeader(SM2_KEY_EXPIRED_HEADER, "1");
            writeError(response, 403, "请求已被拒绝：该敏感接口必须使用 SM2 数字信封加密传输");
            return;
        }

        // 5.2 常规业务写接口防降级：开启 SM4 加密后，非公开认证的非空请求体禁止明文提交
        if (sm4EncryptEnabled && !isMultipart && !isPublicAuth
                && StrUtil.isNotBlank(rawBodyString) && !isRequestEncrypted) {
            log.warn("业务接口拒绝明文降级请求（路径={}，clientId={}）",
                    normalizedServletPath, request.getHeader(HEADER_CLIENT_ID));
            recordCryptoRisk(request, 20, "CRYPTO_DOWNGRADE", uri, method, userAgent,
                    "业务接口拒绝明文降级请求（已启用 SM4-GCM 加密）");
            writeError(response, 403, "请求已被拒绝：服务端已启用报文加密，禁止明文提交");
            return;
        }

        String requestSm4Key = null;
        Sm2EnvelopeService.EnvelopeContext envelopeContext = null;

        if (isRequestEncrypted && StrUtil.isNotBlank(rawBodyString)) {
            String cipherText = rawBodyString.trim();
            if (cipherText.startsWith("\"") && cipherText.endsWith("\"") && cipherText.length() > 2) {
                cipherText = cipherText.substring(1, cipherText.length() - 1);
            }

            if (isSm2Envelope) {
                // ---- 模式 B：SM2 信封解封 + SM4-GCM 认证解密 ----
                try {
                    envelopeContext = sm2EnvelopeService.openEnvelope(
                            request.getHeader(Sm2EnvelopeService.ENVELOPE_HEADER),
                            request.getHeader(Sm2EnvelopeService.KEY_VERSION_HEADER),
                            timestampStr,
                            nonce,
                            method,
                            buildSignedPath(normalizedServletPath, request.getQueryString()));
                    String decryptedBody = sm2EnvelopeService.decryptRequestBody(envelopeContext, cipherText);
                    dispatchBodyBytes = decryptedBody.getBytes(StandardCharsets.UTF_8);
                } catch (SecurityCryptoProperties.Sm2KeyVersionMismatchException e) {
                    log.warn("SM2 信封密钥版本失效（路径={}，原因：{}）", uri, e.getMessage());
                    response.setHeader(SM2_KEY_EXPIRED_HEADER, "1");
                    writeError(response, 403, e.getMessage());
                    return;
                } catch (IllegalStateException e) {
                    log.warn("SM2 信封校验拦截（路径={}，原因：{}）", uri, e.getMessage());
                    boolean isReplay = StrUtil.contains(e.getMessage(), "重放");
                    recordCryptoRisk(request, isReplay ? 25 : 15,
                            isReplay ? "ANTI_REPLAY" : "CRYPTO_TAMPER",
                            uri, method, userAgent, "SM2 数字信封拦截: " + e.getMessage());
                    writeError(response, 403, e.getMessage());
                    return;
                } catch (Exception e) {
                    log.warn("SM2 信封解封或认证解密失败（路径={}，原因：{}）", uri, e.getMessage());
                    recordCryptoRisk(request, 20, "CRYPTO_TAMPER", uri, method, userAgent,
                            "SM2 数字信封解封或认证解密失败");
                    response.setHeader(SM2_KEY_EXPIRED_HEADER, "1");
                    writeError(response, 403, "请求已被拒绝：SM2 数字信封校验失败");
                    return;
                }
            } else {
                // ---- 模式 A：会话 SM4 密钥（禁止静默回退静态主密钥） ----
                String sm4Key = resolveEncryptKey(request);
                if (StrUtil.isBlank(sm4Key)) {
                    log.warn("SM4 请求解密失败：会话密钥缺失或已过期（clientId={}）",
                            request.getHeader(HEADER_CLIENT_ID));
                    writeError(response, 403, "请求已被拒绝：签名密钥/加密会话密钥缺失或已过期，请重新初始化会话");
                    return;
                }
                try {
                    byte[] keyBytes = Sm4GcmUtil.resolveKeyBytes(sm4Key);
                    String decryptedBody = Sm4GcmUtil.decryptFromBase64(keyBytes, cipherText);
                    dispatchBodyBytes = decryptedBody.getBytes(StandardCharsets.UTF_8);
                    requestSm4Key = sm4Key;
                } catch (Exception e) {
                    log.warn("SM4-GCM 请求体认证解密失败（clientId={}，原因：{}）",
                            request.getHeader(HEADER_CLIENT_ID), e.getMessage());
                    recordCryptoRisk(request, 25, "CRYPTO_TAMPER", uri, method, userAgent,
                            "SM4-GCM 请求体认证解密失败（疑似密文篡改或算法降级）");
                    writeError(response, 403, "请求已被拒绝：SM4-GCM 密文认证解密失败");
                    return;
                }
            }
        }

        if (envelopeContext != null) {
            request.setAttribute(ATTR_SM2_ENVELOPE_CONTEXT, envelopeContext);
        }

        // 6. 响应加密策略判定（服务端强制防降级，不再完全听命于客户端 X-Accept-Encrypted 头）
        String acceptEncryptedHeader = request.getHeader(HEADER_ACCEPT_ENCRYPTED);
        boolean wantsEncryptedResp = "1".equals(acceptEncryptedHeader)
                || "true".equalsIgnoreCase(acceptEncryptedHeader)
                || "SM4-GCM".equalsIgnoreCase(acceptEncryptedHeader);

        // 非公开认证、非流式、非登出的常规业务请求，在 sm4EncryptEnabled=true 时一律强制加密响应
        boolean forceEncryptedResp = sm4EncryptEnabled
                && !isPublicAuth
                && !isStreamingUri(normalizedServletPath)
                && !isLogoutUri(normalizedServletPath);

        boolean shouldEncryptResponse = (forceEncryptedResp
                || (sm4EncryptEnabled && (isRequestEncrypted || wantsEncryptedResp))
                || envelopeContext != null)
                && !isStreamingUri(normalizedServletPath)
                && !isLogoutUri(normalizedServletPath);

        // 预先固定本次响应的 SM4 密钥：避免进入业务处理后再发现会话密钥缺失导致 500，
        // 同时确保业务期间轮换密钥不会造成客户端解密失败。
        if (shouldEncryptResponse && envelopeContext == null && StrUtil.isBlank(requestSm4Key)) {
            requestSm4Key = resolveEncryptKey(request);
            if (StrUtil.isBlank(requestSm4Key)) {
                log.warn("响应加密前置校验失败：会话密钥缺失或已过期（路径={}，clientId={}）",
                        normalizedServletPath, request.getHeader(HEADER_CLIENT_ID));
                writeError(response, 403, "请求已被拒绝：签名密钥/加密会话密钥缺失或已过期，请重新初始化会话");
                return;
            }
        }

        // 7. 构造传递给下游的 HttpServletRequest（multipart 原样透传；普通请求补全 Wrapper 覆写方法）
        HttpServletRequest downstreamRequest = isMultipart
                ? request
                : buildWrappedRequest(request, dispatchBodyBytes, isRequestEncrypted);

        // 8. 执行业务链并按策略加密响应
        if (shouldEncryptResponse) {
            ContentCachingResponseWrapper wrappedResponse = new ContentCachingResponseWrapper(response);
            filterChain.doFilter(downstreamRequest, wrappedResponse);

            byte[] respContent = wrappedResponse.getContentAsByteArray();
            if (respContent.length == 0 || isBinaryOrAttachmentResponse(wrappedResponse)) {
                wrappedResponse.copyBodyToResponse();
                return;
            }

            String plainResp = new String(respContent, StandardCharsets.UTF_8);

            if (envelopeContext != null) {
                try {
                    String encryptedResp = sm2EnvelopeService.encryptResponseBody(envelopeContext, plainResp);
                    byte[] respBytes = encryptedResp.getBytes(StandardCharsets.UTF_8);
                    response.setHeader(HEADER_ENCRYPTED, "1");
                    response.setHeader(HEADER_ENCRYPTED_PAYLOAD, Sm2EnvelopeService.PROTOCOL_MODE);
                    response.setHeader(Sm2EnvelopeService.KEY_VERSION_HEADER,
                            String.valueOf(envelopeContext.keyVersion()));
                    response.setContentType("application/json;charset=UTF-8");
                    response.setContentLength(respBytes.length);
                    response.getOutputStream().write(respBytes);
                } catch (Exception e) {
                    log.error("SM2-SM4 响应加密失败，按 Fail-Closed 阻断明文返回: {}", e.getMessage());
                    writeError(response, 500, "响应加密失败，已阻断明文返回");
                }
                return;
            }

            if (StrUtil.isBlank(requestSm4Key)) {
                log.error("响应加密失败：无法获取 SM4 会话密钥，已按 Fail-Closed 阻断明文返回（clientId={}）",
                        request.getHeader(HEADER_CLIENT_ID));
                writeError(response, 500, "响应加密失败：服务端密钥不可用，已阻断明文返回");
                return;
            }
            try {
                byte[] keyBytes = Sm4GcmUtil.resolveKeyBytes(requestSm4Key);
                String encryptedResp = Sm4GcmUtil.encryptToBase64(keyBytes, plainResp);
                byte[] respBytes = encryptedResp.getBytes(StandardCharsets.UTF_8);
                response.setHeader(HEADER_ENCRYPTED, "1");
                response.setHeader(HEADER_ENCRYPTED_PAYLOAD, "SM4-GCM");
                response.setContentType("application/json;charset=UTF-8");
                response.setContentLength(respBytes.length);
                response.getOutputStream().write(respBytes);
            } catch (Exception e) {
                log.error("SM4 响应加密失败，按 Fail-Closed 阻断明文返回: {}", e.getMessage());
                writeError(response, 500, "响应加密失败，已阻断明文返回");
            }
        } else {
            filterChain.doFilter(downstreamRequest, response);
        }
    }

    /**
     * 构造覆写完整的请求包装器：同步覆写 {@code getInputStream}、{@code getReader}、
     * {@code getContentLength}、{@code getContentLengthLong} 与 {@code getContentType}，
     * 避免解密后长度与原始密文不一致或下游调用 {@code getReader()} 读不到内容。
     */
    private HttpServletRequest buildWrappedRequest(HttpServletRequest request, byte[] finalBodyBytes,
                                                   boolean decryptedFromCipher) {
        return new HttpServletRequestWrapper(request) {
            @Override
            public ServletInputStream getInputStream() {
                ByteArrayInputStream bais = new ByteArrayInputStream(finalBodyBytes);
                return new ServletInputStream() {
                    @Override
                    public boolean isFinished() {
                        return bais.available() == 0;
                    }

                    @Override
                    public boolean isReady() {
                        return true;
                    }

                    @Override
                    public void setReadListener(ReadListener readListener) {
                    }

                    @Override
                    public int read() {
                        return bais.read();
                    }
                };
            }

            @Override
            public BufferedReader getReader() {
                return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
            }

            @Override
            public int getContentLength() {
                return finalBodyBytes.length;
            }

            @Override
            public long getContentLengthLong() {
                return finalBodyBytes.length;
            }

            @Override
            public String getContentType() {
                String origin = super.getContentType();
                if (decryptedFromCipher && (StrUtil.isBlank(origin)
                        || origin.toLowerCase(Locale.ROOT).startsWith("text/plain"))) {
                    return "application/json;charset=UTF-8";
                }
                return origin;
            }
        };
    }

    /**
     * 解析当前请求的签名密钥（HMAC-SM3）。
     * <p>严格按 {@code X-Client-Id} 从 Redis 查找临时会话签名密钥；
     * 缺失、非法或 Redis 未命中时返回 {@code null}（Fail-Closed），不再静默回退静态主密钥。</p>
     */
    private String resolveSignKey(HttpServletRequest request) {
        String clientId = request.getHeader(HEADER_CLIENT_ID);
        if (!isValidClientId(clientId)) {
            return null;
        }
        String sessionKey = stringRedisTemplate.opsForValue().get(SESSION_SIGN_KEY_PREFIX + clientId.trim());
        return StrUtil.isNotBlank(sessionKey) ? sessionKey : null;
    }

    /**
     * 解析当前请求的会话 SM4 加解密密钥。
     * <p>严格按 {@code X-Client-Id} 从 Redis 查找会话临时密钥；
     * 缺失、非法或已过期时返回 {@code null}（Fail-Closed），禁止静默回退静态主密钥。</p>
     */
    private String resolveEncryptKey(HttpServletRequest request) {
        String clientId = request.getHeader(HEADER_CLIENT_ID);
        if (!isValidClientId(clientId)) {
            return null;
        }
        String sessionSm4Key = stringRedisTemplate.opsForValue().get(SESSION_SM4_KEY_PREFIX + clientId.trim());
        return StrUtil.isNotBlank(sessionSm4Key) ? sessionSm4Key : null;
    }

    /** clientId 只允许字母、数字、下划线和短横线，避免拼进 Redis key 时产生注入或异常 key */
    private boolean isValidClientId(String clientId) {
        return StrUtil.isNotBlank(clientId)
                && clientId.length() >= 8
                && clientId.length() <= 128
                && clientId.matches("[A-Za-z0-9_-]+");
    }

    /**
     * 取参与签名/信封 AAD 与规则匹配的规范化路径：先规范化多斜杠与矩阵参数，再剥离容器的 {@code /api} 上下文前缀。
     */
    private String servletPathForSign(HttpServletRequest request) {
        String servletPath = request.getServletPath();
        if (StrUtil.isBlank(servletPath)) {
            servletPath = request.getRequestURI();
        }
        String normalized = normalizeRequestPath(servletPath);
        if (normalized.equals("/api")) {
            return "/";
        }
        if (normalized.startsWith("/api/")) {
            return normalized.substring(4);
        }
        return normalized;
    }

    /**
     * 拼接参与签名/信封 AAD 的完整路径（路径 + 查询串）。
     *
     * <p>使用 {@link UriUtils#decode} 替代 {@code URLDecoder.decode}，只解码 {@code %XX} 百分号编码，
     * 保留字面量 {@code +}，与前端 {@code decodeURIComponent} 严格逐字节一致。</p>
     */
    private String buildSignedPath(String path, String queryString) {
        String fullPath = path + (StrUtil.isNotBlank(queryString) ? "?" + queryString : "");
        try {
            fullPath = UriUtils.decode(fullPath, StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            // 非法编码保持原样，交由后续校验处理
        }
        return fullPath;
    }

    /** 有界读取请求体：先看 Content-Length，再按上限读取，避免超大 JSON 全量进内存 */
    private byte[] readBodyWithLimit(HttpServletRequest request, HttpServletResponse response,
                                     String clientIp, String uri, String method,
                                     String userAgent) throws IOException {
        long contentLength = request.getContentLengthLong();
        if (contentLength > MAX_BODY_BYTES) {
            rejectOversizedBody(request, clientIp, uri, method, userAgent);
            writeError(response, 413, "请求体过大，最大允许 1MB");
            return null;
        }
        try (InputStream in = request.getInputStream()) {
            byte[] bytes = in.readNBytes(MAX_BODY_BYTES + 1);
            if (bytes.length > MAX_BODY_BYTES) {
                rejectOversizedBody(request, clientIp, uri, method, userAgent);
                writeError(response, 413, "请求体过大，最大允许 1MB");
                return null;
            }
            return bytes;
        }
    }

    private void rejectOversizedBody(HttpServletRequest request, String clientIp, String uri, String method, String userAgent) {
        try {
            antiBotRiskService.addRisk(resolveSubject(request), 20, "BODY_TOO_LARGE", "BLOCKED",
                    uri, method, userAgent, "请求体超过 1MB 上限");
        } catch (Exception e) {
            log.warn("记录超大请求体风险分失败: {}", e.getMessage());
        }
    }

    private void recordCryptoRisk(HttpServletRequest request, int delta, String eventType,
                                  String uri, String method, String userAgent, String reason) {
        try {
            antiBotRiskService.addRisk(resolveSubject(request), delta, eventType, "BLOCKED",
                    uri, method, userAgent, reason);
        } catch (Exception e) {
            log.debug("记录密文安全风险分失败: type={}, error={}", eventType, e.getMessage());
        }
    }

    private void recordTimestampFailure(HttpServletRequest request, String uri, String method,
                                        String userAgent, int delta, long cooldownSeconds, String reason) {
        try {
            RiskPrincipal subject = resolveSubject(request);
            Boolean first = stringRedisTemplate.opsForValue().setIfAbsent(
                    TIMESTAMP_TRACE_COOLDOWN_PREFIX + subject.key() + ":" + (delta > 0 ? "probe" : "skew"),
                    "1",
                    cooldownSeconds, TimeUnit.SECONDS);
            if (Boolean.TRUE.equals(first)) {
                antiBotRiskService.addRisk(subject, delta, "TIMESTAMP_INVALID", "BLOCKED",
                        uri, method, userAgent, reason);
            }
        } catch (Exception e) {
            log.debug("记录时间戳失败事件异常: reason={}, error={}", reason, e.getMessage());
        }
    }

    /**
     * 处理「缺失签名头 / 会话签名密钥缺失」。
     *
     * <p>执行到此处时时间戳与 Nonce 格式校验均已通过，可判定请求来自正常协议客户端而非裸撞脚本：
     * 无有效登录态说明是会话过期/掉线，返回 401 触发前端清理会话并跳转登录页，仅记低分留痕；
     * 已登录仍缺签名说明客户端状态异常，维持 403 并正常计分。</p>
     */
    private void rejectSignature(HttpServletRequest request, HttpServletResponse response,
                                 String uri, String method, String userAgent,
                                 String reason, String clientMessage) throws IOException {
        RiskPrincipal subject = resolveSubject(request);
        if (subject.isUser()) {
            recordSignFailure(subject, 15, "SIGN_FAIL", uri, method, userAgent, reason);
            writeError(response, 403, clientMessage);
            return;
        }
        recordSignFailure(subject, SIGN_FAIL_OFFLINE_DELTA, "SIGN_FAIL_OFFLINE",
                uri, method, userAgent, reason);
        writeError(response, 401, "登录状态已失效，请重新登录");
    }

    /**
     * 记录签名失败并计分，同一主体在冷却窗口内只记一次。
     *
     * <p>避免会话掉线后页面并发发起数十个无签名请求，每次 +15 分瞬间顶满 80 分封禁阈值，
     * 把正常用户误封；持续攻击者跨过冷却期后仍会继续累积。</p>
     */
    private void recordSignFailure(RiskPrincipal subject, int delta, String eventType,
                                   String uri, String method, String userAgent, String reason) {
        try {
            Boolean first = stringRedisTemplate.opsForValue().setIfAbsent(
                    SIGN_FAIL_COOLDOWN_PREFIX + subject.key(),
                    "1",
                    SIGN_FAIL_COOLDOWN_SECONDS, TimeUnit.SECONDS);
            if (Boolean.TRUE.equals(first)) {
                antiBotRiskService.addRisk(subject, delta, eventType, "BLOCKED",
                        uri, method, userAgent, reason);
            }
        } catch (Exception e) {
            log.debug("记录签名失败事件异常: reason={}, error={}", reason, e.getMessage());
        }
    }

    private RiskPrincipal resolveSubject(HttpServletRequest request) {
        try {
            return RiskPrincipalResolver.resolve(request);
        } catch (Exception e) {
            return RiskPrincipal.ofIp(ClientIpUtils.resolve(request));
        }
    }

    /** 将已通过格式与签名检查的 Nonce 原子写入 Redis（Fail-Closed） */
    private boolean consumeNonceOrReject(HttpServletRequest request, HttpServletResponse response,
                                         String nonce, String uri, String method, String userAgent) throws IOException {
        String redisKey = "security:nonce:" + nonce;
        Boolean success;
        try {
            success = stringRedisTemplate.opsForValue()
                    .setIfAbsent(redisKey, "1", NONCE_TTL_SECONDS, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.error("Nonce 防重放 Redis 访问异常，按 Fail-Closed 拒绝请求 uri={}, err={}", uri, e.getMessage());
            writeError(response, 403, "请求已被拒绝：防重放校验服务暂不可用");
            return false;
        }
        if (Boolean.FALSE.equals(success)) {
            antiBotRiskService.addRisk(resolveSubject(request), 30, "ANTI_REPLAY", "BLOCKED",
                    uri, method, userAgent, "检测到重复请求 (Anti-Replay nonce=" + nonce + ")");
            writeError(response, 403, "请求已被拒绝：检测到重复请求 (Anti-Replay)");
            return false;
        }
        if (!Boolean.TRUE.equals(success)) {
            log.error("Nonce 防重放 Redis 写入返回异常结果，按 Fail-Closed 拒绝请求 uri={}", uri);
            writeError(response, 403, "请求已被拒绝：防重放校验服务暂不可用");
            return false;
        }
        return true;
    }

    /** 附件下载与二进制流响应不执行文本级 SM4 加密，避免破坏文件流 */
    private boolean isBinaryOrAttachmentResponse(ContentCachingResponseWrapper wrappedResponse) {
        if (wrappedResponse.getStatus() >= 400) {
            return false;
        }
        String disposition = wrappedResponse.getHeader(HttpHeaders.CONTENT_DISPOSITION);
        if (disposition != null && disposition.toLowerCase(Locale.ROOT).contains("attachment")) {
            return true;
        }
        String contentType = wrappedResponse.getContentType();
        if (StrUtil.isBlank(contentType)) {
            return false;
        }
        String lowerType = contentType.toLowerCase(Locale.ROOT);
        return lowerType.startsWith("application/octet-stream")
                || lowerType.startsWith("application/pdf")
                || lowerType.startsWith("application/zip")
                || lowerType.startsWith("application/vnd.")
                || lowerType.startsWith("image/")
                || lowerType.startsWith("video/")
                || lowerType.startsWith("audio/")
                || lowerType.startsWith("text/csv");
    }

    private void writeError(HttpServletResponse response, int status, String msg) throws IOException {
        try {
            errorResponseWriter.write(response, status, msg);
        } catch (Exception e) {
            log.error("写出安全过滤器错误响应失败: status={}, msg={}, err={}", status, msg, e.getMessage());
            if (!response.isCommitted()) {
                response.setStatus(status);
                response.setContentType("application/json;charset=UTF-8");
                CommonResult<Void> result = CommonResult.error(status, msg);
                response.getOutputStream().write(JSONUtil.toJsonStr(result).getBytes(StandardCharsets.UTF_8));
            }
        }
    }
}
