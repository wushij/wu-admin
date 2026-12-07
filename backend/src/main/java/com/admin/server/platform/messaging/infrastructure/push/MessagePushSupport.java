package com.admin.server.platform.messaging.infrastructure.push;

import com.admin.server.framework.websocket.MessageWebSocketHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 消息推送载荷组装。
 *
 * <p>WebSocket 通道只提供 {@code sendToUser}/{@code broadcast}，
 * 公告、聊天、正在输入等业务语义在本类拼装，框架层不感知。</p>
 *
 * <p>迁移到 {@code platform/messaging} 后本类位置不变，仅包名调整。</p>
 */
@Slf4j
@Component
public class MessagePushSupport {

    private final MessageWebSocketHandler webSocketHandler;
    private final ObjectMapper objectMapper;

    public MessagePushSupport(MessageWebSocketHandler webSocketHandler, ObjectMapper objectMapper) {
        this.webSocketHandler = webSocketHandler;
        this.objectMapper = objectMapper;
    }

    /**
     * 推送公告通知。{@code userId} 为 {@code null} 时广播。
     */
    public void sendNotice(Long userId, Long announceId, String title, String content) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("type", "notice");
            payload.put("title", title != null ? title : "");
            payload.put("content", content != null ? content : "");
            payload.put("time", System.currentTimeMillis());
            if (announceId != null) {
                payload.put("announceId", announceId);
            }
            String json = objectMapper.writeValueAsString(payload);
            if (userId == null) {
                webSocketHandler.broadcast(json);
            } else {
                webSocketHandler.sendToUser(userId, json);
            }
        } catch (Exception e) {
            log.error("sendNotice failed", e);
        }
    }

    public void sendChatPayload(Long receiverId, Map<String, Object> payload) {
        try {
            payload.put("type", "chat");
            payload.put("time", System.currentTimeMillis());
            webSocketHandler.sendToUser(receiverId, objectMapper.writeValueAsString(payload));
        } catch (Exception e) {
            log.error("sendChatPayload failed", e);
        }
    }

    public void sendGroupChatPayload(Long userId, Map<String, Object> payload) {
        try {
            if (!payload.containsKey("type")) {
                payload.put("type", "groupChat");
            }
            payload.put("time", System.currentTimeMillis());
            webSocketHandler.sendToUser(userId, objectMapper.writeValueAsString(payload));
        } catch (Exception e) {
            log.error("sendGroupChatPayload failed", e);
        }
    }

    public void sendTypingPayload(Long toUserId, Long fromUserId) {
        sendTypingPayload(toUserId, fromUserId, true);
    }

    /** active=false 时通知对方停止显示「正在输入」 */
    public void sendTypingStopPayload(Long toUserId, Long fromUserId) {
        sendTypingPayload(toUserId, fromUserId, false);
    }

    private void sendTypingPayload(Long toUserId, Long fromUserId, boolean active) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("type", "typing");
            payload.put("fromUserId", fromUserId);
            payload.put("active", active);
            payload.put("time", System.currentTimeMillis());
            webSocketHandler.sendToUser(toUserId, objectMapper.writeValueAsString(payload));
        } catch (Exception e) {
            log.error("sendTypingPayload failed", e);
        }
    }

    public boolean isOnline(Long userId) {
        return webSocketHandler.isOnline(userId);
    }
}
