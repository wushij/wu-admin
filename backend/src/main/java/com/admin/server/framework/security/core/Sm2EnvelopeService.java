package com.admin.server.framework.security.core;
import lombok.RequiredArgsConstructor;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.util.Sm2Util;
import com.admin.server.framework.security.core.util.Sm3HmacUtil;
import com.admin.server.framework.security.core.util.Sm4GcmUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

/**
 * 国密 SM2 + SM4-GCM 混合数字信封服务（模式 B）。
 *
 * <p><b>解决的问题：</b>wu-admin 原有的 SM4 会话密钥由服务端随机下发并存在 Redis 中，
 * 密钥在服务端是可读的。这在「防网络嗅探」层面够用，但在「服务端被入侵」场景下，
 * 攻击者可以直接从 Redis 取出密钥，历史流量与后续流量一起失守。</p>
 *
 * <p><b>模式 B 的做法：</b>密钥不再由服务端生成与持有，而是客户端每次请求现场生成一次性随机种子：
 * <ol>
 *   <li>客户端生成 32 字节随机种子 {@code k}，把 {@code {k, ts, nonce}} 用平台 SM2 公钥加密，
 *       放入请求头 {@code X-Sm2-Envelope}；</li>
 *   <li>双方用 {@code HMAC-SM3(k, 盐)} 派生两个<b>方向隔离</b>的子密钥：
 *       请求解密子密钥与响应加密子密钥，即使其中一个泄露也不会危及另一个方向；</li>
 *   <li>SM4-GCM 的 AAD 绑定 {@code 方法 + 路径 + 时间戳 + Nonce + 密钥版本}，
 *       使密文无法被挪用至其它接口、其它时间点或其它会话；</li>
 *   <li>服务端用 SM2 私钥解封种子后立刻丢弃，不落 Redis、不落日志。</li>
 * </ol></p>
 *
 * <p><b>与模式 A（会话密钥）的关系：</b>两者并存，按 {@code X-Encrypted-Payload} 分流。
 * 模式 B 用于登录、注册、改密等高危路径；模式 A 保留给已登录后的常规业务请求，
 * 避免每个请求都做一次 SM2 解密带来的性能开销。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Sm2EnvelopeService {

    /** 数字信封请求头 */
    public static final String ENVELOPE_HEADER = "X-Sm2-Envelope";
    /** 密钥版本请求头 */
    public static final String KEY_VERSION_HEADER = "X-Sm2-Key-Version";
    /** 协议标识，用于 X-Encrypted-Payload 分流 */
    public static final String PROTOCOL_MODE = "SM2-SM4-GCM";

    /** 请求方向子密钥派生盐 */
    public static final String REQUEST_KEY_SALT = "WuAdmin#SM2EnvReq@2026";
    /** 响应方向子密钥派生盐（与请求盐必须不同，保证双向密钥隔离） */
    public static final String RESPONSE_KEY_SALT = "WuAdmin#SM2EnvResp@2026";

    /** 信封 nonce 在 Redis 中的键前缀，与全局 nonce 隔离避免相互碰撞 */
    private static final String ENVELOPE_NONCE_PREFIX = "security:sm2-envelope:nonce:";

    /** 会话种子允许的最小 / 最大字节数 */
    private static final int MIN_SEED_BYTES = 16;
    private static final int MAX_SEED_BYTES = 64;

    private final SecurityCryptoProperties securityCryptoProperties;

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 对外下发的公钥快照。
     *
     * @param keyVersion 密钥版本号，客户端需在后续请求中回传
     * @param publicKeyHex 130 位未压缩公钥 hex
     */
    public record PublicKeySnapshot(int keyVersion, String publicKeyHex) {}

    /**
     * 解封后的信封上下文，绑定到当前请求供响应加密复用。
     *
     * @param keyVersion 客户端使用的密钥版本
     * @param timestamp 信封内时间戳
     * @param nonce 一次性随机数
     * @param requestKey16 请求解密子密钥
     * @param responseKey16 响应加密子密钥
     * @param requestAad 请求侧 AAD
     * @param responseAad 响应侧 AAD
     */
    public record EnvelopeContext(
            int keyVersion,
            long timestamp,
            String nonce,
            String requestKey16,
            String responseKey16,
            byte[] requestAad,
            byte[] responseAad
    ) {}

    /**
     * 获取当前对外下发的活跃 SM2 公钥与版本号。
     *
     * @return 公钥快照；未配置私钥时返回 null（表示模式 B 不可用）
     */
    public PublicKeySnapshot getActivePublicKey() {
        String privateKey = securityCryptoProperties.getActiveSm2PrivateKey();
        if (StrUtil.isBlank(privateKey)) {
            return null;
        }
        String publicKey = securityCryptoProperties.getActiveSm2PublicKey();
        if (StrUtil.isBlank(publicKey)) {
            // 启动期已做推导，这里属于防御性兜底
            publicKey = Sm2Util.derivePublicKeyHex(privateKey.trim());
        }
        return new PublicKeySnapshot(securityCryptoProperties.getSm2().getKeyVersion(), publicKey);
    }

    /**
     * 解封并校验客户端提交的数字信封。
     *
     * <p>依次校验：密钥版本有效性、SM2 解密、字段完整性、与请求头一致性、
     * 时间窗口、Redis 防重放。任一步失败都抛出异常，由调用方转成 4xx 拒绝，
     * 不存在「校验失败仍放行」的分支。</p>
     *
     * @param envelopeHex 请求头中的 SM2 密文
     * @param keyVersionHeader 请求头中的密钥版本（可为空，空则用活跃版本）
     * @param headerTimestamp 请求头 X-Timestamp
     * @param headerNonce 请求头 X-Nonce
     * @param method HTTP 方法
     * @param signedPath 参与签名的完整路径（含查询串）
     * @return 信封上下文
     */
    public EnvelopeContext openEnvelope(
            String envelopeHex,
            String keyVersionHeader,
            String headerTimestamp,
            String headerNonce,
            String method,
            String signedPath) {
        if (StrUtil.isBlank(envelopeHex)) {
            throw new IllegalArgumentException("缺少 SM2 数字信封载荷 (" + ENVELOPE_HEADER + ")");
        }

        int keyVersion = parseKeyVersion(keyVersionHeader);
        String privateKeyHex = securityCryptoProperties.resolveSm2PrivateKey(keyVersion);

        // 1. SM2 解封信封
        String plainJson;
        try {
            plainJson = Sm2Util.decryptHex(privateKeyHex, envelopeHex.trim());
        } catch (Exception e) {
            throw new IllegalArgumentException("SM2 数字信封解封失败：密文损坏或密钥版本不匹配", e);
        }

        JSONObject envelope;
        try {
            envelope = JSONUtil.parseObj(plainJson);
        } catch (Exception e) {
            throw new IllegalArgumentException("SM2 数字信封内部载荷格式无效", e);
        }
        if (envelope == null) {
            throw new IllegalArgumentException("SM2 数字信封内容不能为空");
        }

        String seedBase64 = envelope.getStr("k");
        Long tsObj = envelope.getLong("ts");
        String nonce = envelope.getStr("nonce");
        if (StrUtil.isBlank(seedBase64) || tsObj == null || StrUtil.isBlank(nonce)) {
            throw new IllegalArgumentException("SM2 数字信封缺少关键安全字段 (k / ts / nonce)");
        }

        String cleanNonce = nonce.trim();
        if (cleanNonce.length() < 16 || cleanNonce.length() > 128 || !cleanNonce.matches("^[0-9a-zA-Z_-]+$")) {
            throw new IllegalArgumentException("SM2 数字信封 Nonce 格式非法");
        }

        // 2. 与请求头交叉校验：防止攻击者用 A 请求的信封去加密 B 请求的载荷
        if (StrUtil.isNotBlank(headerTimestamp)) {
            long headerTs;
            try {
                headerTs = Long.parseLong(headerTimestamp.trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("请求头 X-Timestamp 格式非法");
            }
            if (headerTs != tsObj) {
                throw new IllegalArgumentException("SM2 信封时间戳与请求头 X-Timestamp 不一致");
            }
        }
        if (StrUtil.isNotBlank(headerNonce) && !cleanNonce.equalsIgnoreCase(headerNonce.trim())) {
            throw new IllegalArgumentException("SM2 信封 Nonce 与请求头 X-Nonce 不一致");
        }

        // 3. 时间窗口校验
        long now = System.currentTimeMillis();
        long windowMs = resolveEnvelopeWindowMs();
        if (tsObj <= 0 || tsObj < now - windowMs || tsObj > now + windowMs) {
            throw new IllegalStateException("SM2 数字信封已过期，请刷新页面后重新提交");
        }

        // 4. 独立防重放：信封 nonce 单独占一个命名空间，避免与全局 nonce 互相干扰
        if (!consumeEnvelopeNonce(cleanNonce, windowMs)) {
            throw new IllegalStateException("检测到 SM2 数字信封重放请求（Nonce 已被使用）");
        }

        // 5. 解析种子并派生双向子密钥
        byte[] seedBytes;
        try {
            seedBytes = Base64.getDecoder().decode(seedBase64.trim());
        } catch (Exception e) {
            throw new IllegalArgumentException("SM2 数字信封会话密钥编码非法", e);
        }
        if (seedBytes.length < MIN_SEED_BYTES || seedBytes.length > MAX_SEED_BYTES) {
            throw new IllegalArgumentException("SM2 数字信封会话密钥长度非法");
        }

        String requestKey16 = deriveSubKey16(seedBytes, REQUEST_KEY_SALT);
        String responseKey16 = deriveSubKey16(seedBytes, RESPONSE_KEY_SALT);
        byte[] requestAad = buildRequestAad(method, signedPath, tsObj, cleanNonce, keyVersion);
        byte[] responseAad = buildResponseAad(method, signedPath, tsObj, cleanNonce, keyVersion);

        return new EnvelopeContext(keyVersion, tsObj, cleanNonce,
                requestKey16, responseKey16, requestAad, responseAad);
    }

    /**
     * 用信封上下文解密请求体。
     *
     * @param context 信封上下文
     * @param cipherBase64 Base64(IV + Ciphertext + Tag)
     * @return 明文
     */
    public String decryptRequestBody(EnvelopeContext context, String cipherBase64) throws Exception {
        byte[] keyBytes = Sm4GcmUtil.resolveKeyBytes(context.requestKey16());
        return Sm4GcmUtil.decryptFromBase64(keyBytes, cipherBase64, context.requestAad());
    }

    /**
     * 用信封上下文加密响应体。
     *
     * @param context 信封上下文
     * @param plainText 明文
     * @return Base64(IV + Ciphertext + Tag)
     */
    public String encryptResponseBody(EnvelopeContext context, String plainText) throws Exception {
        byte[] keyBytes = Sm4GcmUtil.resolveKeyBytes(context.responseKey16());
        return Sm4GcmUtil.encryptToBase64(keyBytes, plainText, context.responseAad());
    }

    /**
     * 构建请求侧 AAD。
     *
     * <p>把方法、路径、时间戳、Nonce、密钥版本全部纳入认证范围：
     * 攻击者即使截获密文，也无法把它重放到另一个接口，或改动路径参数后仍通过认证。</p>
     */
    public byte[] buildRequestAad(String method, String signedPath, long timestamp, String nonce, int keyVersion) {
        String canonical = normalizeMethod(method) + "\n"
                + normalizePath(signedPath) + "\n"
                + timestamp + "\n"
                + nonce + "\n"
                + keyVersion;
        return canonical.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * 构建响应侧 AAD。
     *
     * <p>额外附加 {@code RESP} 方向标识，使请求密文与响应密文在认证层面也完全不可互换。</p>
     */
    public byte[] buildResponseAad(String method, String signedPath, long timestamp, String nonce, int keyVersion) {
        String canonical = normalizeMethod(method) + "\n"
                + normalizePath(signedPath) + "\n"
                + timestamp + "\n"
                + nonce + "\n"
                + keyVersion + "\nRESP";
        return canonical.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * 派生 16 字节子密钥（Latin-1 单字节映射，保证 16 字节承载完整字节范围）。
     */
    private String deriveSubKey16(byte[] seedBytes, String salt) {
        if (seedBytes == null || seedBytes.length < MIN_SEED_BYTES) {
            throw new IllegalArgumentException("SM2 信封会话种子密钥长度不得低于 " + MIN_SEED_BYTES + " 字节");
        }
        byte[] mac = Sm3HmacUtil.hmac(seedBytes, salt.getBytes(StandardCharsets.UTF_8));
        return new String(Arrays.copyOf(mac, 16), StandardCharsets.ISO_8859_1);
    }

    /** 解析密钥版本，空值取活跃版本 */
    private int parseKeyVersion(String keyVersionHeader) {
        if (StrUtil.isBlank(keyVersionHeader)) {
            return securityCryptoProperties.getSm2().getKeyVersion();
        }
        try {
            int version = Integer.parseInt(keyVersionHeader.trim());
            if (version <= 0) {
                throw new IllegalArgumentException("SM2 密钥版本号必须为正整数");
            }
            return version;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("非法的 SM2 密钥版本号格式: " + keyVersionHeader);
        }
    }

    /** 信封时间窗口 */
    private long resolveEnvelopeWindowMs() {
        long ttl = securityCryptoProperties.getSm2().getEnvelopeTtlMs();
        return ttl > 0 ? ttl : 5 * 60 * 1000L;
    }

    /**
     * 消费信封 nonce。
     *
     * <p>Redis 不可用时不静默放行：抛异常让请求失败。
     * 防重放是安全底线，宁可短暂不可用，也不能在故障期间允许重放。</p>
     *
     * <p><b>TTL 必须严格大于 2 倍时间窗口：</b>时间校验允许 {@code now ± windowMs}
     * （总跨度 {@code 2 × windowMs}），若 Nonce 仅保存 {@code 1 × windowMs}，
     * 攻击者可构造未来时间戳信封并在 Nonce 过期后二次重放。这里统一采用
     * {@code 2 × windowMs + 60 秒} 作为 Nonce 留存时长。</p>
     */
    private boolean consumeEnvelopeNonce(String nonce, long windowMs) {
        long ttlSeconds = Math.max(1L, (windowMs * 2L + 999L) / 1000L + 60L);
        Boolean success = stringRedisTemplate.opsForValue()
                .setIfAbsent(ENVELOPE_NONCE_PREFIX + nonce, "1", ttlSeconds, TimeUnit.SECONDS);
        return Boolean.TRUE.equals(success);
    }

    private String normalizeMethod(String method) {
        return StrUtil.isNotBlank(method) ? method.trim().toUpperCase() : "POST";
    }

    private String normalizePath(String path) {
        return StrUtil.isNotBlank(path) ? path : "/";
    }
}
