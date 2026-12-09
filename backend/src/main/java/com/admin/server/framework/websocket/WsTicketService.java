package com.admin.server.framework.websocket;

import com.admin.server.framework.security.core.util.SecureRandomUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.concurrent.TimeUnit;

/**
 * WebSocket 一次性短效握手票据服务。
 *
 * <p>解决 H5 / 微信小程序无法在 WebSocket 握手请求中自定义 {@code Authorization} 请求头、
 * 此前被迫将长期会话 Token 明文拼接在 URL 查询参数中的泄露风险。
 * 客户端需先通过已登录的 HTTP 加密通道调用 {@code POST /auth/ws-ticket} 换取 30 秒有效、
 * 用后即焚的一次性随机票据，再在 WS 握手时以 {@code ?ticket=...} 提交。</p>
 */
@Service
@RequiredArgsConstructor
public class WsTicketService {

    /** 票据 Redis 前缀（归属 security: 受保护命名空间，缓存监控不可读取） */
    public static final String WS_TICKET_PREFIX = "security:ws-ticket:";
    /** 票据有效期（秒）：仅用于单次握手建连，过期自动作废 */
    public static final long TICKET_TTL_SECONDS = 30L;

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 为指定已登录用户签发 256-bit 一次性随机握手票据。
     *
     * @param userId 当前登录用户 ID
     * @return 64 位十六进制随机票据
     */
    public String issueTicket(Long userId) {
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException("无法为无效用户签发 WebSocket 票据");
        }
        String ticket = SecureRandomUtil.randomHex(64);
        stringRedisTemplate.opsForValue().set(
                WS_TICKET_PREFIX + ticket,
                String.valueOf(userId),
                TICKET_TTL_SECONDS,
                TimeUnit.SECONDS);
        return ticket;
    }

    /**
     * 原子校验并销毁一次性握手票据。
     *
     * @param ticket 客户端握手传入的票据字符串
     * @return 票据对应的用户 ID；格式非法、过期或已被消费时返回 {@code null}
     */
    public Long consumeTicket(String ticket) {
        if (!StringUtils.hasText(ticket)) {
            return null;
        }
        String trimmed = ticket.trim();
        if (!trimmed.matches("[0-9a-fA-F]{32,128}")) {
            return null;
        }
        String rawUserId = stringRedisTemplate.opsForValue().getAndDelete(WS_TICKET_PREFIX + trimmed);
        if (!StringUtils.hasText(rawUserId)) {
            return null;
        }
        try {
            return Long.parseLong(rawUserId.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
