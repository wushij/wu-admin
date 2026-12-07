package com.admin.server.business.payment.infrastructure.client.gateway;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;

/**
 * 支付与退款异步回调防伪造及防重放守护组件。
 *
 * <p>职责边界：
 * <ul>
 *   <li>微信回调：校验 {@code Wechatpay-Timestamp} 5 分钟时间窗口，拦截同一 {@code (serial, timestamp, nonce)} 的原包重放，并基于 {@code event.id} 做已成功事件幂等快速应答；</li>
 *   <li>支付宝回调：校验 {@code notify_time} 合法性与最大保留窗口，并基于 {@code notify_id} 实现并发互斥与已成功通知幂等去重；</li>
 *   <li>异常策略：防重放键校验坚持 Fail-Closed，避免缓存异常时绕过保护直接冲击账务逻辑。</li>
 * </ul></p>
 */
@Slf4j
@Component
public class PayNotifyReplayGuard {

    static final long WECHAT_MAX_SKEW_SECONDS = 300L;
    static final long WECHAT_REPLAY_TTL_MINUTES = 10L;
    static final long WECHAT_DONE_TTL_HOURS = 24L;

    static final long ALIPAY_FUTURE_SKEW_SECONDS = 300L;
    static final long ALIPAY_MAX_AGE_SECONDS = 25L * 3600L;
    static final long ALIPAY_LOCK_TTL_SECONDS = 60L;
    static final long ALIPAY_DONE_TTL_HOURS = 26L;

    private static final String WECHAT_REQ_PREFIX = "pay:notify:wechat:req:";
    private static final String WECHAT_DONE_PREFIX = "pay:notify:wechat:done:";
    private static final String ALIPAY_LOCK_PREFIX = "pay:notify:alipay:lock:";
    private static final String ALIPAY_DONE_PREFIX = "pay:notify:alipay:done:";

    private static final ZoneId ALIPAY_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter ALIPAY_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final StringRedisTemplate stringRedisTemplate;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public PayNotifyReplayGuard(StringRedisTemplate stringRedisTemplate) {
        this(stringRedisTemplate, Clock.systemUTC());
    }

    PayNotifyReplayGuard(StringRedisTemplate stringRedisTemplate, Clock clock) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.clock = clock;
    }

    /**
     * 校验微信回调头中的秒级时间戳是否在允许时间窗口（±5 分钟）内。
     */
    public void validateWechatTimestamp(String timestampHeader) {
        if (!StringUtils.hasText(timestampHeader)) {
            throw new IllegalArgumentException("缺少微信回调时间戳 Wechatpay-Timestamp");
        }
        long tsSeconds;
        try {
            tsSeconds = Long.parseLong(timestampHeader.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("微信回调时间戳格式非法", e);
        }
        if (tsSeconds <= 0L) {
            throw new IllegalArgumentException("微信回调时间戳必须为正数");
        }
        long nowSeconds = clock.instant().getEpochSecond();
        long diff = Math.abs(nowSeconds - tsSeconds);
        if (diff > WECHAT_MAX_SKEW_SECONDS) {
            throw new IllegalArgumentException("微信回调时间戳已过期或偏差过大");
        }
    }

    /**
     * 校验支付宝通知发送时间 {@code notify_time}（允许未来 5 分钟偏差，历史不超过 25 小时以兼容官方重发周期）。
     */
    public void validateAlipayTimestamp(String notifyTime) {
        if (!StringUtils.hasText(notifyTime)) {
            throw new IllegalArgumentException("缺少支付宝通知时间 notify_time");
        }
        Instant parsed;
        try {
            LocalDateTime ldt = LocalDateTime.parse(notifyTime.trim(), ALIPAY_TIME_FORMAT);
            parsed = ldt.atZone(ALIPAY_ZONE).toInstant();
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("支付宝通知时间 notify_time 格式非法", e);
        }
        long notifySeconds = parsed.getEpochSecond();
        long nowSeconds = clock.instant().getEpochSecond();
        if (notifySeconds > nowSeconds + ALIPAY_FUTURE_SKEW_SECONDS) {
            throw new IllegalArgumentException("支付宝通知时间超前当前服务器时间过多");
        }
        if (nowSeconds - notifySeconds > ALIPAY_MAX_AGE_SECONDS) {
            throw new IllegalArgumentException("支付宝通知时间已超出最大保留窗口");
        }
    }

    /**
     * 抢占微信原包防重放锁：相同 {@code (serial, timestamp, nonce)} 在窗口期内仅允许通过一次。
     */
    public boolean tryAcquireWechatRequest(String serial, String timestamp, String nonce) {
        if (!StringUtils.hasText(serial) || !StringUtils.hasText(timestamp) || !StringUtils.hasText(nonce)) {
            return false;
        }
        String key = WECHAT_REQ_PREFIX + sha256Hex(serial.trim() + ":" + timestamp.trim() + ":" + nonce.trim());
        Boolean acquired = stringRedisTemplate.opsForValue()
                .setIfAbsent(key, "1", WECHAT_REPLAY_TTL_MINUTES, TimeUnit.MINUTES);
        return Boolean.TRUE.equals(acquired);
    }

    /**
     * 微信回调遇到短暂系统异常返回 500 时释放原包键。
     */
    public void releaseWechatRequest(String serial, String timestamp, String nonce) {
        if (!StringUtils.hasText(serial) || !StringUtils.hasText(timestamp) || !StringUtils.hasText(nonce)) {
            return;
        }
        try {
            String key = WECHAT_REQ_PREFIX + sha256Hex(serial.trim() + ":" + timestamp.trim() + ":" + nonce.trim());
            stringRedisTemplate.delete(key);
        } catch (Exception e) {
            log.warn("释放微信回调防重放键失败: {}", e.getMessage());
        }
    }

    public boolean isWechatEventDone(String eventId) {
        if (!StringUtils.hasText(eventId)) {
            return false;
        }
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(WECHAT_DONE_PREFIX + eventId.trim()));
    }

    public void markWechatEventDone(String eventId) {
        if (!StringUtils.hasText(eventId)) {
            return;
        }
        try {
            stringRedisTemplate.opsForValue()
                    .set(WECHAT_DONE_PREFIX + eventId.trim(), "1", Duration.ofHours(WECHAT_DONE_TTL_HOURS));
        } catch (Exception e) {
            log.warn("写入微信回调完成幂等标记失败 eventId={}: {}", eventId, e.getMessage());
        }
    }

    public boolean isAlipayNotifyDone(String notifyId) {
        if (!StringUtils.hasText(notifyId)) {
            return false;
        }
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(ALIPAY_DONE_PREFIX + notifyId.trim()));
    }

    public void markAlipayNotifyDone(String notifyId) {
        if (!StringUtils.hasText(notifyId)) {
            return;
        }
        try {
            stringRedisTemplate.opsForValue()
                    .set(ALIPAY_DONE_PREFIX + notifyId.trim(), "1", Duration.ofHours(ALIPAY_DONE_TTL_HOURS));
        } catch (Exception e) {
            log.warn("写入支付宝回调完成幂等标记失败 notifyId={}: {}", notifyId, e.getMessage());
        }
    }

    public boolean tryAcquireAlipayLock(String notifyId) {
        if (!StringUtils.hasText(notifyId)) {
            return false;
        }
        Boolean acquired = stringRedisTemplate.opsForValue()
                .setIfAbsent(ALIPAY_LOCK_PREFIX + notifyId.trim(), "1", ALIPAY_LOCK_TTL_SECONDS, TimeUnit.SECONDS);
        return Boolean.TRUE.equals(acquired);
    }

    public void releaseAlipayLock(String notifyId) {
        if (!StringUtils.hasText(notifyId)) {
            return;
        }
        try {
            stringRedisTemplate.delete(ALIPAY_LOCK_PREFIX + notifyId.trim());
        } catch (Exception e) {
            log.warn("释放支付宝回调并发锁失败 notifyId={}: {}", notifyId, e.getMessage());
        }
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM 缺少 SHA-256 算法", e);
        }
    }
}
