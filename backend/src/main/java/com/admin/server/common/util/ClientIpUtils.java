package com.admin.server.common.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.util.StringUtils;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 解析真实客户端 IP。
 *
 * <p>只有在请求确实来自可信代理（默认回环与内网网段）时，才读取
 * {@code X-Real-IP} / {@code X-Forwarded-For} / {@code CF-Connecting-IP}，
 * 否则一律使用 TCP 连接的对端地址。这样即使攻击者直连应用端口并伪造
 * 代理头，也无法伪装成任意 IP 绕过封禁、登录锁定和限流。</p>
 *
 * <p>可信代理可通过 JVM 参数覆盖：
 * {@code -Dapp.security.trusted-proxies=127.0.0.1/32,10.0.0.0/8}，
 * 或环境变量 {@code APP_SECURITY_TRUSTED_PROXIES}。</p>
 */
public final class ClientIpUtils {

    private static final String TRUSTED_PROXIES_PROPERTY = "app.security.trusted-proxies";
    private static final String TRUSTED_PROXIES_ENV = "APP_SECURITY_TRUSTED_PROXIES";

    private static final List<Cidr> TRUSTED_PROXIES = loadTrustedProxies();

    private ClientIpUtils() {
    }

    public static String resolve(HttpServletRequest request) {
        String remote = normalizeIp(request.getRemoteAddr());
        if (!isTrustedProxy(remote)) {
            return StringUtils.hasText(remote) ? remote : "unknown";
        }

        // Nginx 应使用 proxy_set_header X-Real-IP $remote_addr 覆盖该头
        String realIp = normalizeIp(firstValue(request.getHeader("X-Real-IP")));
        if (isValidIp(realIp)) {
            return realIp;
        }

        // 取 X-Forwarded-For 最右侧非空段：这是直连代理看到的客户端地址
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(forwardedFor)) {
            String[] parts = forwardedFor.split(",");
            for (int i = parts.length - 1; i >= 0; i--) {
                String candidate = normalizeIp(parts[i].trim());
                if (isValidIp(candidate)) {
                    return candidate;
                }
            }
        }

        // Cloudflare 回源场景：Nginx 的 real_ip 模块会把 $remote_addr 还原成真实 IP，
        // 因此 X-Real-IP 已经足够；这里保留 CF 头仅作兜底，且只在可信代理来源下读取。
        String cfIp = normalizeIp(firstValue(request.getHeader("CF-Connecting-IP")));
        if (isValidIp(cfIp)) {
            return cfIp;
        }
        return remote;
    }

    private static String firstValue(String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        int comma = value.indexOf(',');
        return (comma > 0 ? value.substring(0, comma) : value).trim();
    }

    /**
     * 规范化 IP 地址：剥离 IPv4-mapped IPv6 前缀、统一回环地址为 {@code 127.0.0.1}，
     * 并按 RFC 5952 对普通 IPv6 做小写最短零压缩（消除 {@code 2001:0db8::1} 与 {@code 2001:db8::1} 分裂成两把 Redis Key）。
     */
    public static String normalizeIp(String ip) {
        if (!StringUtils.hasText(ip)) {
            return "";
        }
        String trimmed = ip.trim();
        if (trimmed.regionMatches(true, 0, "::ffff:", 0, 7) && trimmed.indexOf('.') > 0) {
            trimmed = trimmed.substring(7);
        }
        if (isValidIp(trimmed)) {
            if (isLoopback(trimmed)) {
                return "127.0.0.1";
            }
            if (trimmed.indexOf(':') >= 0) {
                byte[] addr = toBytes(trimmed);
                if (addr != null && addr.length == 16) {
                    return formatCanonicalIpv6(addr);
                }
            }
        }
        return trimmed;
    }

    /** RFC 5952 IPv6 规范化输出：小写十六进制 + 压缩最长连续全 0 块（至少 2 个块） */
    private static String formatCanonicalIpv6(byte[] addr) {
        int[] hextets = new int[8];
        for (int i = 0; i < 8; i++) {
            hextets[i] = ((addr[2 * i] & 0xFF) << 8) | (addr[2 * i + 1] & 0xFF);
        }
        int bestStart = -1;
        int bestLen = 0;
        int curStart = -1;
        int curLen = 0;
        for (int i = 0; i < 8; i++) {
            if (hextets[i] == 0) {
                if (curStart == -1) {
                    curStart = i;
                    curLen = 1;
                } else {
                    curLen++;
                }
                if (curLen > bestLen) {
                    bestStart = curStart;
                    bestLen = curLen;
                }
            } else {
                curStart = -1;
                curLen = 0;
            }
        }
        if (bestLen < 2) {
            bestStart = -1;
            bestLen = 0;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            if (i == bestStart) {
                sb.append("::");
                i += bestLen - 1;
                continue;
            }
            if (i > 0 && sb.charAt(sb.length() - 1) != ':') {
                sb.append(':');
            }
            sb.append(Integer.toHexString(hextets[i]));
        }
        return sb.toString();
    }

    private static boolean isLoopback(String ip) {
        try {
            return InetAddress.getByName(ip).isLoopbackAddress();
        } catch (Exception e) {
            return "127.0.0.1".equals(ip) || "::1".equals(ip);
        }
    }

    /** 判断字符串是否为语法合法的 IPv4 或 IPv6 字面量 */
    public static boolean isValidIpLiteral(String ip) {
        return isValidIp(ip);
    }

    private static boolean isValidIp(String ip) {
        if (!StringUtils.hasText(ip)) {
            return false;
        }
        if (ip.indexOf(':') >= 0) {
            // 只接受 IPv6 字面量，避免把域名交给 getByName 触发 DNS 解析
            if (!ip.matches("[0-9a-fA-F:.]+")) {
                return false;
            }
        } else {
            String[] parts = ip.split("\\.");
            if (parts.length != 4) {
                return false;
            }
            for (String part : parts) {
                if (!part.matches("\\d{1,3}")) {
                    return false;
                }
                int value = Integer.parseInt(part);
                if (value > 255) {
                    return false;
                }
            }
        }
        try {
            return InetAddress.getByName(ip) != null;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 判断客户端 IP 是否命中任意一条 IP 或 CIDR 白名单规则（如 {@code 1.2.3.4}、{@code 10.0.0.0/8}、{@code ::1/128}）。
     *
     * <p>非法规则项会被安静跳过，不会因单条配置格式错误影响整体匹配。</p>
     */
    public static boolean matchesAnyRule(String ip, Collection<String> rules) {
        if (!StringUtils.hasText(ip) || rules == null || rules.isEmpty()) {
            return false;
        }
        String normalized = normalizeIp(ip);
        byte[] address = toBytes(normalized);
        if (address == null) {
            return false;
        }
        for (String rule : rules) {
            if (!StringUtils.hasText(rule)) {
                continue;
            }
            Cidr cidr = Cidr.parse(rule.trim());
            if (cidr != null && cidr.matches(address)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 校验单条 IP 或 CIDR 规则语法是否合法（供配置保存校验使用）。
     */
    public static boolean isValidIpOrCidr(String rule) {
        return StringUtils.hasText(rule) && Cidr.parse(rule.trim()) != null;
    }

    private static boolean isTrustedProxy(String ip) {
        byte[] address = toBytes(ip);
        if (address == null) {
            return false;
        }
        for (Cidr cidr : TRUSTED_PROXIES) {
            if (cidr.matches(address)) {
                return true;
            }
        }
        return false;
    }

    private static byte[] toBytes(String ip) {
        if (!isValidIp(ip)) {
            return null;
        }
        try {
            return InetAddress.getByName(ip).getAddress();
        } catch (Exception e) {
            return null;
        }
    }

    private static List<Cidr> loadTrustedProxies() {
        String configured = System.getProperty(TRUSTED_PROXIES_PROPERTY);
        if (!StringUtils.hasText(configured)) {
            configured = System.getenv(TRUSTED_PROXIES_ENV);
        }
        List<Cidr> result = new ArrayList<>();
        if (StringUtils.hasText(configured)) {
            for (String item : configured.split(",")) {
                Cidr cidr = Cidr.parse(item.trim());
                if (cidr != null) {
                    result.add(cidr);
                }
            }
        }
        if (!result.isEmpty()) {
            return List.copyOf(result);
        }
        List<Cidr> defaults = new ArrayList<>();
        for (String item : List.of("127.0.0.0/8", "::1/128", "10.0.0.0/8",
                "172.16.0.0/12", "192.168.0.0/16", "169.254.0.0/16")) {
            Cidr cidr = Cidr.parse(item);
            if (cidr != null) {
                defaults.add(cidr);
            }
        }
        return List.copyOf(defaults);
    }

    private record Cidr(byte[] network, int prefix) {

        static Cidr parse(String value) {
            if (!StringUtils.hasText(value)) {
                return null;
            }
            String[] parts = value.split("/", 2);
            byte[] address = toBytes(parts[0].trim());
            if (address == null) {
                return null;
            }
            int prefix = address.length * 8;
            if (parts.length == 2) {
                try {
                    prefix = Integer.parseInt(parts[1].trim());
                } catch (NumberFormatException e) {
                    return null;
                }
            }
            if (prefix < 0 || prefix > address.length * 8) {
                return null;
            }
            return new Cidr(address, prefix);
        }

        boolean matches(byte[] candidate) {
            if (candidate == null || candidate.length != network.length) {
                return false;
            }
            int fullBytes = prefix / 8;
            int remainingBits = prefix % 8;
            for (int i = 0; i < fullBytes; i++) {
                if (candidate[i] != network[i]) {
                    return false;
                }
            }
            if (remainingBits == 0) {
                return true;
            }
            int mask = 0xFF << (8 - remainingBits);
            return (candidate[fullBytes] & mask) == (network[fullBytes] & mask);
        }
    }
}
