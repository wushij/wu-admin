package com.admin.server.platform.security.application;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.admin.server.platform.config.api.SecurityConfigPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@DisplayName("风险告警 Webhook 报文多平台适配测试")
class RiskAlertNotifierTest {

    private final RiskAlertNotifier notifier = new RiskAlertNotifier(mock(SecurityConfigPort.class));

    @Test
    @DisplayName("钉钉 Webhook 自动输出 markdown 格式")
    void buildsDingTalkMarkdownPayload() {
        String body = notifier.buildPayloadBody(
                URI.create("https://oapi.dingtalk.com/robot/send?access_token=demo"),
                "UA_BLOCK", "ip:1.2.3.4", "警告", 55, "BLOCKED", "命中扫描器", "/api/test", "1.2.3.4", "2026-12-08T10:00:00");

        JSONObject json = JSONUtil.parseObj(body);
        assertEquals("markdown", json.getStr("msgtype"));
        assertTrue(json.getJSONObject("markdown").getStr("title").contains("警告"));
        assertTrue(json.getJSONObject("markdown").getStr("text").contains("UA_BLOCK"));
    }

    @Test
    @DisplayName("企业微信 Webhook 自动输出 markdown.content 格式")
    void buildsWeComMarkdownPayload() {
        String body = notifier.buildPayloadBody(
                URI.create("https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=demo"),
                "HONEYPOT", "ip:8.8.8.8", "高危封禁", 120, "FORBIDDEN", "命中蜜罐", "/api/system/internal/debug", "8.8.8.8", "2026-12-08T10:00:00");

        JSONObject json = JSONUtil.parseObj(body);
        assertEquals("markdown", json.getStr("msgtype"));
        assertTrue(json.getJSONObject("markdown").getStr("content").contains("HONEYPOT"));
    }

    @Test
    @DisplayName("飞书 Webhook 自动输出 text 格式")
    void buildsFeishuTextPayload() {
        String body = notifier.buildPayloadBody(
                URI.create("https://open.feishu.cn/open-apis/bot/v2/hook/demo"),
                "PATH_SCAN", "ip:9.9.9.9", "警告", 60, "WARNING", "目录扫描", "/api/admin", "9.9.9.9", "2026-12-08T10:00:00");

        JSONObject json = JSONUtil.parseObj(body);
        assertEquals("text", json.getStr("msg_type"));
        assertTrue(json.getJSONObject("content").getStr("text").contains("PATH_SCAN"));
    }

    @Test
    @DisplayName("自定义告警网关保持标准结构化 JSON 字段")
    void buildsGenericJsonPayload() {
        String body = notifier.buildPayloadBody(
                URI.create("https://alerts.example.com/hook"),
                "RATE_LIMIT", "ip:6.6.6.6", "临时封禁", 95, "BLOCKED", "触发限流", "/api/order", "6.6.6.6", "2026-12-08T10:00:00");

        JSONObject json = JSONUtil.parseObj(body);
        assertEquals("RATE_LIMIT", json.getStr("event"));
        assertEquals("ip:6.6.6.6", json.getStr("principal"));
        assertEquals(95, json.getInt("score"));
        assertEquals("6.6.6.6", json.getStr("ip"));
    }
}
