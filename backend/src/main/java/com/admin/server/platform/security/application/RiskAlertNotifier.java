package com.admin.server.platform.security.application;
import lombok.RequiredArgsConstructor;

import com.admin.server.platform.security.api.WebhookUrlValidator;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.admin.server.common.exception.BusinessException;
import com.admin.server.platform.config.api.SecurityConfigPort;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 风险告警推送。
 *
 * <p>封禁、挑战、警告三类事件在落库之外，额外推一条 webhook，
 * 让运维不用盯着后台也能第一时间知道有人在撞接口。
 * 推送失败只记日志，绝不影响主流程，更不允许因为告警阻塞而让风控放行。</p>
 *
 * <p>稳健性约束：</p>
 * <ul>
 *   <li>使用独立的有界线程池且拒绝策略为 {@link ThreadPoolExecutor.AbortPolicy}：
 *       队列打满时直接丢弃并记日志，绝不退化为在请求线程里同步发 HTTP
 *       （全局 @Async 线程池是 CallerRunsPolicy，会把风控过滤器堵死数秒）；</li>
 *   <li>显式关闭重定向，并在推送前复校验目标地址，防止 SSRF；</li>
 *   <li>调用方负责按「主体 + 事件类型」做去重，避免攻击放大成告警风暴。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RiskAlertNotifier {

    /** 告警线程池：核心 1、最大 2、队列 100，足够覆盖去重后的正常告警量 */
    private static final int CORE_THREADS = 1;
    private static final int MAX_THREADS = 2;
    private static final int QUEUE_CAPACITY = 100;

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            // 关闭重定向：校验过的公网域名也可能 302 到内网地址
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private final AtomicInteger threadSeq = new AtomicInteger();

    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            CORE_THREADS, MAX_THREADS, 60L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(QUEUE_CAPACITY),
            runnable -> {
                Thread thread = new Thread(runnable, "risk-alert-" + threadSeq.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.AbortPolicy());

    private final SecurityConfigPort securityConfigPort;

    /**
     * 提交一条告警，立即返回；线程池已满时丢弃并记日志，不阻塞调用线程。
     */
    public void notify(String eventType, String principal, String level, int totalScore,
                       String action, String reason, String uri, String ip) {
        String webhook;
        try {
            webhook = securityConfigPort.getRiskAlertWebhook();
        } catch (Exception e) {
            log.warn("读取告警 webhook 配置失败: error={}", e.getMessage());
            return;
        }
        if (StrUtil.isBlank(webhook)) {
            return;
        }
        String time = LocalDateTime.now().toString();
        try {
            executor.execute(() -> send(webhook, eventType, principal, level, totalScore,
                    action, reason, uri, ip, time));
        } catch (RejectedExecutionException e) {
            log.warn("风险告警队列已满，已丢弃本次推送: event={}, principal={}", eventType, principal);
        }
    }

    private void send(String webhook, String eventType, String principal, String level, int totalScore,
                      String action, String reason, String uri, String ip, String time) {
        try {
            // 推送前再校验一次：配置可能是旧数据，域名的解析结果也可能已经变化
            URI target = WebhookUrlValidator.validate(webhook);

            String body = buildPayloadBody(target, eventType, principal, level, totalScore, action, reason, uri, ip, time);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(target)
                    .timeout(Duration.ofSeconds(3))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<Void> response = CLIENT.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() >= 300) {
                // 3xx 也视为失败：已关闭重定向，不会跟随跳转
                log.warn("风险告警推送返回异常状态: webhook={}, status={}",
                        WebhookUrlValidator.mask(webhook), response.statusCode());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IllegalArgumentException e) {
            log.warn("风险告警推送被拒绝: webhook={}, reason={}", WebhookUrlValidator.mask(webhook), e.getMessage());
        } catch (Exception e) {
            log.warn("风险告警推送失败: webhook={}, error={}", WebhookUrlValidator.mask(webhook), e.getMessage());
        }
    }

    /**
     * 同步发送一条测试告警（用于管理员后台验证钉钉/企微/飞书/自定义 Webhook 连通性）。
     *
     * @param overrideWebhookUrl 可选临时测试地址；为空时使用当前生效配置
     */
    public void sendTestAlert(String overrideWebhookUrl) {
        String webhook = StrUtil.isNotBlank(overrideWebhookUrl)
                ? overrideWebhookUrl.trim()
                : securityConfigPort.getRiskAlertWebhook();
        if (StrUtil.isBlank(webhook)) {
            throw new BusinessException(400, "请先填写告警 Webhook 地址");
        }
        URI target;
        try {
            target = WebhookUrlValidator.validate(webhook);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(400, e.getMessage());
        }
        String body = buildPayloadBody(target, "WEBHOOK_TEST", "system:test", "测试告警", 0,
                "NOTICE", "管理员发起安全告警 Webhook 连通性测试",
                "/api/system/security/test-webhook", "127.0.0.1", LocalDateTime.now().toString());
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(target)
                    .timeout(Duration.ofSeconds(4))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<Void> response = CLIENT.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() >= 300) {
                throw new BusinessException(400, "Webhook 目标返回异常状态码 HTTP " + response.statusCode());
            }
        } catch (BusinessException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(500, "发送测试告警被中断");
        } catch (Exception e) {
            throw new BusinessException(400, "连接告警 Webhook 失败：" + e.getMessage());
        }
    }

    /**
     * 按目标 Webhook 域名自动适配主流群机器人（钉钉 / 企业微信 / 飞书），
     * 其余地址保持标准结构化 JSON，方便自建告警网关直接消费。
     */
    String buildPayloadBody(URI target, String eventType, String principal, String level, int totalScore,
                            String action, String reason, String uri, String ip, String time) {
        String host = target != null && target.getHost() != null
                ? target.getHost().toLowerCase(java.util.Locale.ROOT) : "";
        String summaryMarkdown = "### 安全风控告警（" + StrUtil.nullToEmpty(level) + "）\n"
                + "- **事件类型**：" + StrUtil.nullToEmpty(eventType) + "\n"
                + "- **风险主体**：" + StrUtil.nullToEmpty(principal) + "\n"
                + "- **来源 IP**：" + StrUtil.blankToDefault(ip, "-") + "\n"
                + "- **累计风险分**：" + totalScore + " 分（处置：" + StrUtil.nullToEmpty(action) + "）\n"
                + "- **请求路径**：" + StrUtil.blankToDefault(uri, "-") + "\n"
                + "- **触发原因**：" + StrUtil.blankToDefault(reason, "-") + "\n"
                + "- **触发时间**：" + StrUtil.nullToEmpty(time);

        if (host.contains("dingtalk.com")) {
            Map<String, Object> markdown = new LinkedHashMap<>();
            markdown.put("title", "安全风控告警：" + StrUtil.nullToEmpty(level));
            markdown.put("text", summaryMarkdown);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("msgtype", "markdown");
            payload.put("markdown", markdown);
            return JSONUtil.toJsonStr(payload);
        }
        if (host.contains("weixin.qq.com")) {
            Map<String, Object> markdown = new LinkedHashMap<>();
            markdown.put("content", summaryMarkdown);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("msgtype", "markdown");
            payload.put("markdown", markdown);
            return JSONUtil.toJsonStr(payload);
        }
        if (host.contains("feishu.cn") || host.contains("larksuite.com")) {
            Map<String, Object> content = new LinkedHashMap<>();
            content.put("text", summaryMarkdown.replace("**", "").replace("### ", ""));
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("msg_type", "text");
            payload.put("content", content);
            return JSONUtil.toJsonStr(payload);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("event", eventType);
        payload.put("principal", principal);
        payload.put("level", level);
        payload.put("score", totalScore);
        payload.put("action", action);
        payload.put("reason", reason);
        payload.put("uri", uri);
        payload.put("ip", ip);
        payload.put("time", time);
        return JSONUtil.toJsonStr(payload);
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
