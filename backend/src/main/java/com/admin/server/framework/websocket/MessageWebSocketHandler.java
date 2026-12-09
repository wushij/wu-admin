package com.admin.server.framework.websocket;

import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.framework.security.core.RiskScoringApi;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WebSocket 通道处理器。
 *
 * <p><b>只负责通道能力</b>：连接管理、心跳、上下线广播、按用户投递。
 * 公告、聊天、正在输入等业务载荷由 {@code platform/messaging} 自己拼 JSON 后调用
 * {@link #sendToUser} / {@link #broadcast}，框架层不包含任何业务语义。</p>
 */
@Slf4j
@Component
public class MessageWebSocketHandler extends TextWebSocketHandler {

    private static final Map<Long, java.util.Set<WebSocketSession>> ONLINE_SESSIONS = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final WebSocketCryptoSupport cryptoSupport;
    private final ObjectProvider<RiskScoringApi> riskScoringApiProvider;

    @Autowired
    public MessageWebSocketHandler(WebSocketCryptoSupport cryptoSupport,
                                   ObjectProvider<RiskScoringApi> riskScoringApiProvider) {
        this.cryptoSupport = cryptoSupport;
        // 延迟获取风控门面，避免与 AntiBotRiskServiceImpl 互相在构造期实例化导致循环依赖
        this.riskScoringApiProvider = riskScoringApiProvider;
    }

    /** 兼容既有 1 参单测构造器 */
    public MessageWebSocketHandler(WebSocketCryptoSupport cryptoSupport) {
        this.cryptoSupport = cryptoSupport;
        this.riskScoringApiProvider = null;
    }

    @Override
    public void afterConnectionEstablished(@NonNull WebSocketSession session) {
        Long userId = getUserId(session);
        if (userId == null) {
            return;
        }
        boolean isFirstSession = false;
        java.util.Set<WebSocketSession> sessions = ONLINE_SESSIONS.computeIfAbsent(userId, k -> ConcurrentHashMap.newKeySet());
        synchronized (sessions) {
            if (sessions.isEmpty()) {
                isFirstSession = true;
            }
            sessions.add(session);
        }
        sendJson(session, Map.of("type", "connected", "content", "ok"));
        if (isFirstSession) {
            broadcastPresence(userId, true);
        }
        log.info("WS connected userId={}, clientId={}, encrypted={}, userSessions={}, onlineUsers={}",
                userId,
                session.getAttributes().get("clientId"),
                session.getAttributes().get(WebSocketCryptoSupport.ATTR_SM4_KEY) != null,
                sessions.size(), ONLINE_SESSIONS.size());
    }

    @Override
    protected void handleTextMessage(@NonNull WebSocketSession session, @NonNull TextMessage message) {
        try {
            Long currentUserId = getUserId(session);
            RiskScoringApi riskScoringApi = riskScoringApiProvider != null
                    ? riskScoringApiProvider.getIfAvailable() : null;
            if (currentUserId != null && riskScoringApi != null
                    && riskScoringApi.isBlocked(RiskPrincipal.ofUser(currentUserId, null))) {
                closeUserSessions(currentUserId, "账号已被安全风控限制");
                return;
            }
            // 入站信封消息先解密；解密失败返回 null，直接丢弃，不回退明文解析
            String decryptedPayload = cryptoSupport.decrypt(session.getAttributes(), message.getPayload());
            if (decryptedPayload == null) {
                return;
            }
            var node = objectMapper.readTree(decryptedPayload);
            String type = node.path("type").asText();
            if ("ping".equals(type)) {
                sendJson(session, Map.of("type", "pong"));
                return;
            }
            if ("typing".equals(type)) {
                // typing 属于通道层协议（心跳类），直接在此拼装，避免框架反向依赖业务模块
                Long fromUserId = getUserId(session);
                long toUserId = node.path("toUserId").asLong(0);
                if (fromUserId != null && toUserId > 0 && !fromUserId.equals(toUserId)) {
                    Map<String, Object> payload = new LinkedHashMap<>();
                    payload.put("type", "typing");
                    payload.put("fromUserId", fromUserId);
                    payload.put("active", true);
                    payload.put("time", System.currentTimeMillis());
                    sendToUser(toUserId, objectMapper.writeValueAsString(payload));
                }
            }
        } catch (Exception e) {
            log.warn("WS message parse failed", e);
        }
    }

    @Override
    public void afterConnectionClosed(@NonNull WebSocketSession session, @NonNull CloseStatus status) {
        Long userId = getUserId(session);
        if (userId != null) {
            java.util.Set<WebSocketSession> sessions = ONLINE_SESSIONS.get(userId);
            boolean isLastSession = false;
            if (sessions != null) {
                synchronized (sessions) {
                    sessions.remove(session);
                    if (sessions.isEmpty()) {
                        ONLINE_SESSIONS.remove(userId);
                        isLastSession = true;
                    }
                }
            }
            if (isLastSession) {
                broadcastPresence(userId, false);
            }
        }
    }

    /**
     * 向指定用户的所有在线会话投递消息。
     */
    public void sendToUser(Long userId, String json) {
        java.util.Set<WebSocketSession> sessions = ONLINE_SESSIONS.get(userId);
        if (sessions != null && !sessions.isEmpty()) {
            for (WebSocketSession session : sessions) {
                if (session != null && session.isOpen()) {
                    sendRaw(session, json);
                }
            }
        }
    }

    /**
     * 向全部在线用户广播。
     */
    public void broadcast(String json) {
        ONLINE_SESSIONS.values().forEach(sessions -> {
            if (sessions != null) {
                sessions.forEach(s -> sendRaw(s, json));
            }
        });
    }

    /**
     * 强制断开指定账号的全部在线 WebSocket 长连接（用于风控封禁、管理员强退等场景）。
     *
     * @return 实际关闭的会话数量
     */
    public int closeUserSessions(Long userId, String closeReason) {
        if (userId == null) {
            return 0;
        }
        java.util.Set<WebSocketSession> sessions = ONLINE_SESSIONS.remove(userId);
        if (sessions == null || sessions.isEmpty()) {
            return 0;
        }
        int closed = 0;
        CloseStatus status = new CloseStatus(4003, closeReason == null ? "会话已被系统强制下线" : closeReason);
        synchronized (sessions) {
            for (WebSocketSession session : sessions) {
                if (session != null && session.isOpen()) {
                    try {
                        session.close(status);
                        closed++;
                    } catch (IOException e) {
                        log.debug("关闭被踢用户 WebSocket 会话异常: userId={}, error={}", userId, e.getMessage());
                    }
                }
            }
            sessions.clear();
        }
        if (closed > 0) {
            broadcastPresence(userId, false);
            log.warn("已强制断开用户 WebSocket 长连接: userId={}, closedSessions={}, reason={}",
                    userId, closed, closeReason);
        }
        return closed;
    }

    public boolean isOnline(Long userId) {
        java.util.Set<WebSocketSession> sessions = ONLINE_SESSIONS.get(userId);
        if (sessions == null || sessions.isEmpty()) {
            return false;
        }
        for (WebSocketSession session : sessions) {
            if (session != null && session.isOpen()) {
                return true;
            }
        }
        return false;
    }

    /** 通知其他在线用户：某人上线/下线（企业 IM 联系人列表实时状态） */
    private void broadcastPresence(Long userId, boolean online) {
        try {
            String json = objectMapper.writeValueAsString(Map.of(
                    "type", "presence",
                    "userId", userId,
                    "online", online
            ));
            ONLINE_SESSIONS.forEach((uid, sessions) -> {
                if (!uid.equals(userId) && sessions != null) {
                    sessions.forEach(s -> sendRaw(s, json));
                }
            });
        } catch (Exception e) {
            log.warn("broadcastPresence failed userId={}", userId, e);
        }
    }

    private void sendJson(WebSocketSession session, Map<String, ?> map) {
        try {
            sendRaw(session, objectMapper.writeValueAsString(map));
        } catch (Exception e) {
            log.warn("WS sendJson failed userId={}", getUserId(session), e);
        }
    }

    private void sendRaw(WebSocketSession session, String json) {
        if (session == null || !session.isOpen() || json == null) {
            return;
        }
        // 加密失败时 encrypt 返回 null：宁可丢弃这一帧，也不把本应加密的内容明文发到网络上
        String payload = cryptoSupport.encrypt(session.getAttributes(), json);
        if (payload == null) {
            log.warn("WS 消息未发送：加密失败 userId={}", getUserId(session));
            return;
        }
        try {
            session.sendMessage(new TextMessage(payload));
        } catch (IOException e) {
            log.warn("WS send failed", e);
        }
    }

    private Long getUserId(WebSocketSession session) {
        Object v = session.getAttributes().get("userId");
        if (v instanceof Long l) {
            return l;
        }
        if (v != null) {
            return Long.parseLong(v.toString());
        }
        return null;
    }
}
