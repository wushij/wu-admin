package com.admin.server.framework.security.core;

import cn.hutool.core.util.StrUtil;
import com.admin.server.common.util.ClientIpUtils;

/**
 * 风险主体。
 *
 * <p>风控的计分和封禁都挂在主体上。当前支持两类：</p>
 * <ul>
 *   <li>{@code user:{id}} —— 已登录账号，登录用户换 IP 也能累计风险；</li>
 *   <li>{@code ip:{ip}} —— 真实客户端 IP，覆盖未登录请求，也是封禁实际生效的维度。</li>
 * </ul>
 *
 * <p>之所以保留 IP 作为封禁维度，是因为账号可以被换、设备标识可以被伪造，
 * 只有真实 IP 是过滤器链上最稳定的一个锚点。</p>
 *
 * @param key    Redis 中的主体标识，例如 {@code user:12}、{@code ip:1.2.3.4}
 * @param type   主体类型，{@code user} 或 {@code ip}
 * @param ip     真实客户端 IP，可能为空
 * @param userId 登录用户 ID，未登录时为 {@code null}
 */
public record RiskPrincipal(String key, String type, String ip, Long userId) {

    public static final String TYPE_USER = "user";
    public static final String TYPE_IP = "ip";

    /** 未知 IP 的占位主体，避免空串写进 Redis */
    private static final String UNKNOWN_IP = "unknown";

    public RiskPrincipal {
        if (StrUtil.isBlank(key)) {
            throw new IllegalArgumentException("risk principal key must not be blank");
        }
    }

    public static RiskPrincipal ofIp(String ip) {
        String normalizedIp = normalizeIpOrUnknown(ip);
        return new RiskPrincipal(TYPE_IP + ":" + normalizedIp, TYPE_IP, normalizedIp, null);
    }

    public static RiskPrincipal ofUser(Long userId, String ip) {
        String normalizedIp = StrUtil.isBlank(ip) ? null : ClientIpUtils.normalizeIp(ip);
        return new RiskPrincipal(TYPE_USER + ":" + userId, TYPE_USER, normalizedIp, userId);
    }

    /**
     * 校验手动封禁/解封目标主体格式是否合法：
     * 仅允许正整数 {@code user:<id>}、合法 IPv4/IPv6 或 {@code ip:<合法IP>}，拒绝向 Redis 写入任意垃圾键。
     */
    public static boolean isValidManualTarget(String rawPrincipal) {
        if (StrUtil.isBlank(rawPrincipal)) {
            return false;
        }
        String trimmed = rawPrincipal.trim();
        if (trimmed.startsWith(TYPE_USER + ":")) {
            Long uid = parsePositiveId(trimmed.substring(TYPE_USER.length() + 1));
            return uid != null;
        }
        if (trimmed.startsWith(TYPE_IP + ":")) {
            return ClientIpUtils.isValidIpLiteral(trimmed.substring(TYPE_IP.length() + 1).trim());
        }
        return ClientIpUtils.isValidIpLiteral(trimmed);
    }

    /**
     * 兼容历史调用：接受裸 IP、{@code ip:} 前缀或 {@code user:} 前缀，并将等价 IPv6/回环地址归一化。
     */
    public static RiskPrincipal normalize(String principal, String ip) {
        String raw = StrUtil.isBlank(principal) ? "" : principal.trim();
        if (raw.startsWith(TYPE_USER + ":")) {
            Long userId = parsePositiveId(raw.substring(TYPE_USER.length() + 1));
            if (userId != null) {
                String normalizedIp = StrUtil.isBlank(ip) ? null : ClientIpUtils.normalizeIp(ip);
                return new RiskPrincipal(TYPE_USER + ":" + userId, TYPE_USER, normalizedIp, userId);
            }
            return ofIp(ip);
        }
        if (raw.startsWith(TYPE_IP + ":")) {
            String rawIp = raw.substring(TYPE_IP.length() + 1);
            return ofIp(StrUtil.isBlank(rawIp) ? ip : rawIp);
        }
        if (StrUtil.isNotBlank(raw)) {
            return ofIp(raw);
        }
        return ofIp(ip);
    }

    private static String normalizeIpOrUnknown(String ip) {
        if (StrUtil.isBlank(ip)) {
            return UNKNOWN_IP;
        }
        String normalized = ClientIpUtils.normalizeIp(ip);
        return StrUtil.isBlank(normalized) ? UNKNOWN_IP : normalized;
    }

    private static Long parsePositiveId(String raw) {
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        try {
            long id = Long.parseLong(raw.trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public boolean isUser() {
        return TYPE_USER.equals(type);
    }

    /** 运营面板展示用的短标识：用户显示 ID，IP 直接显示地址 */
    public String displayId() {
        if (isUser() && userId != null) {
            return String.valueOf(userId);
        }
        return StrUtil.blankToDefault(ip, key.substring(key.indexOf(':') + 1));
    }
}
