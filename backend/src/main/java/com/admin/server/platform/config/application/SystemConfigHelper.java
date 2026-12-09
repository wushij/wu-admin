package com.admin.server.platform.config.application;
import lombok.RequiredArgsConstructor;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import com.admin.server.framework.security.core.Sm2KeyManager;
import com.admin.server.framework.security.core.util.Sm2Util;
import com.admin.server.platform.config.infrastructure.cache.SysConfigCacheService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

@Service
@RequiredArgsConstructor
public class SystemConfigHelper implements com.admin.server.platform.config.api.ConfigFacade {

    public static final String GROUP_SITE = "site";
    public static final String GROUP_SESSION = "session";
    public static final String GROUP_FILE = "file";
    public static final String GROUP_RATE_LIMIT = "rateLimit";
    public static final String GROUP_LOGIN = "login";
    public static final String GROUP_REGISTER = "register";
    public static final String GROUP_SECURITY = "security";
    public static final String GROUP_THIRD_PARTY = "thirdParty";
    public static final String GROUP_PAYMENT = "payment";
    public static final String GROUP_SMS = "sms";
    public static final String GROUP_EMAIL = "email";
    public static final String GROUP_AI = "ai";
    public static final String CAPTCHA_TYPE_IMAGE = "image";
    public static final String CAPTCHA_TYPE_SLIDER = "slider";
    public static final String CAPTCHA_TYPE_SMS = "sms";
    /** @deprecated 服务端已不再接受 slider_verified，须传 uuid + offsetX */
    public static final String SLIDER_VERIFIED_CODE = "slider_verified";
    public static final String LOGIN_TYPE_ACCOUNT = "account";
    public static final String LOGIN_TYPE_SMS = "sms";
    public static final String LOGIN_TYPE_EMAIL = "email";

    /** 平台级上传上限（MB），与 spring.servlet.multipart 一致，后台配置不得超过此值 */
    public static final int PLATFORM_MAX_FILE_MB = 500;

    private final SysConfigCacheService sysConfigCacheService;

    private final Sm2KeyManager sm2KeyManager;

    /**
     * 配置文件中的国密密钥（app.security.crypto.*）。
     * <p>SM2 公私钥优先从这里取，与 {@code Sm2EnvelopeService} 保持同源，
     * 避免两个接口下发不同公钥导致登录加解密错配。</p>
     */
    private final com.admin.server.framework.security.config.SecurityCryptoProperties securityCryptoProperties;

    @Value("${auth.security.captcha-enabled:true}")
    private boolean defaultCaptchaEnabled;

    @Value("${file.storage.max-size-mb:50}")
    private int defaultMaxSizeMb;

    @Value("${file.storage.local-path:./data/uploads}")
    private String defaultLocalPath;

    @Value("${file.storage.allowed-extensions:jpg,jpeg,png,gif,webp}")
    private String defaultAllowedExtensions;

    @Value("${auth.security.captcha-per-ip-minute:40}")
    private int defaultCaptchaPerIpMinute;

    @Value("${auth.security.login-per-ip-minute:30}")
    private int defaultLoginPerIpMinute;

    @Value("${auth.security.register-per-ip-minute:10}")
    private int defaultRegisterPerIpMinute;

    public JSONObject getGroupJson(String groupCode) {
        return sysConfigCacheService.getGroupJson(groupCode);
    }

    // ---------- 基础信息 ----------
    public String getPlatformName() {
        return getGroupJson(GROUP_SITE).getStr("platformName", "Admin Platform");
    }

    public String getPlatformSubtitle() {
        return getGroupJson(GROUP_SITE).getStr("platformSubtitle", "统一运维 · 高效管控");
    }

    public String getLoginWelcome() {
        return getGroupJson(GROUP_SITE).getStr("loginWelcome", "Welcome");
    }

    public String getRegisterTitle() {
        return getGroupJson(GROUP_SITE).getStr("registerTitle", "Sign Up");
    }

    public String getCopyright() {
        return getGroupJson(GROUP_SITE).getStr("copyright", "");
    }

    public boolean isIcpEnabled() {
        return getGroupJson(GROUP_SITE).getBool("icpEnabled", true);
    }

    public String getIcpNumber() {
        return getGroupJson(GROUP_SITE).getStr("icpNumber", "粤ICP备XXXXXXXX号-1");
    }

    public String getIcpUrl() {
        return getGroupJson(GROUP_SITE).getStr("icpUrl", "https://beian.miit.gov.cn");
    }

    // ---------- 会话 ----------
    public int getTokenExpireHours() {
        int hours = getGroupJson(GROUP_SESSION).getInt("tokenExpireHours", 24);
        return Math.max(1, Math.min(hours, 720));
    }

    public long getTokenExpirationMs() {
        return getTokenExpireHours() * 3600_000L;
    }

    /**
     * 会话签名密钥（SM3 签名 / SM4 加密）在 Redis 中的有效期，单位：小时。
     * 默认 24 小时，与会话 Token 有效期（tokenExpireHours）保持完全一致的单位与设计。
     * 范围 1～120 小时（即 1 小时 ～ 5 天）。
     */
    public int getSessionSignExpireHours() {
        int hours = getGroupJson(GROUP_SESSION).getInt("sessionSignExpireHours", 24);
        return Math.max(1, Math.min(hours, 120));
    }

    /**
     * 会话签名密钥在 Redis 中的实际 TTL（分钟），由小时换算而来，供底层存储使用。
     */
    public long getSessionSignTtlMinutes() {
        return (long) getSessionSignExpireHours() * 60;
    }

    // ---------- 文件 ----------
    public int getFileMaxSizeMb() {
        int n = getGroupJson(GROUP_FILE).getInt("maxSizeMb", defaultMaxSizeMb);
        return n < 1 ? defaultMaxSizeMb : Math.min(n, PLATFORM_MAX_FILE_MB);
    }

    public String getFileAllowedExtensions() {
        String ext = getGroupJson(GROUP_FILE).getStr("allowedExtensions", defaultAllowedExtensions);
        return StrUtil.isBlank(ext) ? defaultAllowedExtensions : ext.trim();
    }

    /**
     * 获取完整的文件与对象存储引擎配置模型
     */
    public com.admin.server.framework.storage.StorageConfig getStorageConfig() {
        return parseStorageConfig(getGroupJson(GROUP_FILE));
    }

    /**
     * 将 file 配置 JSON 解析为存储配置模型。
     * <p>localPath 为空时必须回退到 yml 中的 file.storage.local-path，
     * 不能让空串把绝对存储目录覆盖成相对进程工作目录的 ./data/uploads。</p>
     */
    public com.admin.server.framework.storage.StorageConfig parseStorageConfig(JSONObject file) {
        JSONObject source = file == null ? new JSONObject() : file;
        String localPath = source.getStr("localPath", "");
        if (StrUtil.isBlank(localPath)) {
            localPath = defaultLocalPath;
        }
        String type = source.getStr("type", "local");
        if (StrUtil.isBlank(type)) {
            type = "local";
        }
        return com.admin.server.framework.storage.StorageConfig.builder()
                .type(type)
                .localPath(localPath)
                .localDomain(source.getStr("localDomain", ""))
                .minioDomain(source.getStr("minioDomain", ""))
                .minioEndpoint(source.getStr("minioEndpoint", ""))
                .minioAccessKey(source.getStr("minioAccessKey", source.getStr("accessKey", "")))
                .minioSecretKey(source.getStr("minioSecretKey", source.getStr("secretKey", "")))
                .minioBucket(source.getStr("minioBucket", "wu-admin"))
                .cosSecretId(source.getStr("cosSecretId", ""))
                .cosSecretKey(source.getStr("cosSecretKey", ""))
                .cosRegion(source.getStr("cosRegion", ""))
                .cosBucket(source.getStr("cosBucket", ""))
                .cosDomain(source.getStr("cosDomain", ""))
                .ossEndpoint(source.getStr("ossEndpoint", ""))
                .ossAccessKeyId(source.getStr("ossAccessKeyId", source.getStr("accessKeyId", "")))
                .ossAccessKeySecret(source.getStr("ossAccessKeySecret", source.getStr("accessKeySecret", "")))
                .ossBucket(source.getStr("ossBucket", ""))
                .ossDomain(source.getStr("ossDomain", ""))
                .build();
    }

    // ---------- 接口限流 ----------
    public int getCaptchaPerIpMinute() {
        return clampRate(getGroupJson(GROUP_RATE_LIMIT).getInt("captchaPerIpMinute", defaultCaptchaPerIpMinute));
    }

    public int getLoginPerIpMinute() {
        return clampRate(getGroupJson(GROUP_RATE_LIMIT).getInt("loginPerIpMinute", defaultLoginPerIpMinute));
    }

    public int getRegisterPerIpMinute() {
        return clampRate(getGroupJson(GROUP_RATE_LIMIT).getInt("registerPerIpMinute", defaultRegisterPerIpMinute));
    }

    /** 短信发送：同一 IP 每分钟上限 */
    public int getSmsPerIpMinute() {
        return clampRate(getGroupJson(GROUP_RATE_LIMIT).getInt("smsPerIpMinute", 5));
    }

    /** 短信发送：同一手机号两次发送最小间隔（秒） */
    public int getSmsSendIntervalSeconds() {
        int sec = getGroupJson(GROUP_RATE_LIMIT).getInt("smsSendIntervalSeconds", 60);
        if (sec < 30) {
            return 30;
        }
        return Math.min(sec, 300);
    }

    /** 短信发送：同一手机号每日上限（0 表示不限制） */
    public int getSmsPerPhoneDaily() {
        return clampDaily(getGroupJson(GROUP_RATE_LIMIT).getInt("smsPerPhoneDaily", 10));
    }

    /** 短信发送：同一 IP 每日上限（0 表示不限制） */
    public int getSmsPerIpDaily() {
        return clampDaily(getGroupJson(GROUP_RATE_LIMIT).getInt("smsPerIpDaily", 30));
    }

    /** AI 对话：单用户每分钟请求次数上限（0 表示不限制），归属限流分组 */
    public int getAiChatPerUserMinute() {
        return clampRate(getGroupJson(GROUP_RATE_LIMIT).getInt("aiChatPerUserMinute", 8));
    }

    /** 通用业务 API：单 IP 每分钟请求上限（应用层滑动窗口兜底，0 表示不限制） */
    public int getApiPerIpMinute() {
        return clampRate(getGroupJson(GROUP_RATE_LIMIT).getInt("apiPerIpMinute", 240), 2000);
    }

    /** 认证接口：单 IP 每分钟请求上限（应用层滑动窗口兜底，0 表示不限制） */
    public int getAuthPerIpMinute() {
        return clampRate(getGroupJson(GROUP_RATE_LIMIT).getInt("authPerIpMinute", 60), 600);
    }

    /** 文件访问：单 IP 每分钟请求上限（应用层滑动窗口兜底，0 表示不限制） */
    public int getFilesPerIpMinute() {
        return clampRate(getGroupJson(GROUP_RATE_LIMIT).getInt("filesPerIpMinute", 600), 5000);
    }

    private int clampRate(int n) {
        return clampRate(n, 200);
    }

    private int clampRate(int n, int max) {
        if (n <= 0) {
            return 0;
        }
        return Math.min(n, max);
    }

    private int clampDaily(int n) {
        if (n < 0) {
            return 0;
        }
        return Math.min(n, 500);
    }

    // ---------- 登录 / 注册 ----------
    public boolean isCaptchaEnabled() {
        JSONObject login = getGroupJson(GROUP_LOGIN);
        if (login.containsKey("captchaEnabled")) {
            return login.getBool("captchaEnabled", true);
        }
        return defaultCaptchaEnabled;
    }

    public String getCaptchaType() {
        JSONObject login = getGroupJson(GROUP_LOGIN);
        String type = login.getStr("captchaType", CAPTCHA_TYPE_IMAGE);
        if (StrUtil.isBlank(type) || CAPTCHA_TYPE_SMS.equals(type)) {
            return CAPTCHA_TYPE_IMAGE;
        }
        return CAPTCHA_TYPE_SLIDER.equals(type) ? CAPTCHA_TYPE_SLIDER : CAPTCHA_TYPE_IMAGE;
    }

    /** 是否开启短信验证码登录（与图形/滑块验证码独立） */
    public boolean isSmsLoginEnabled() {
        JSONObject login = getGroupJson(GROUP_LOGIN);
        if (login.containsKey("smsLoginEnabled")) {
            return login.getBool("smsLoginEnabled", false);
        }
        return CAPTCHA_TYPE_SMS.equals(login.getStr("captchaType", ""));
    }

    /** 短信登录获取验证码前是否需滑块验证 */
    public boolean isSmsLoginSliderCaptchaEnabled() {
        JSONObject login = getGroupJson(GROUP_LOGIN);
        if (!isSmsLoginEnabled()) {
            return false;
        }
        return login.getBool("smsLoginSliderCaptchaEnabled", false);
    }

    /** 是否开启邮箱验证码快捷登录 */
    public boolean isEmailLoginEnabled() {
        if (!isEmailEnabled()) {
            return false;
        }
        JSONObject login = getGroupJson(GROUP_LOGIN);
        return login.getBool("emailLoginEnabled", false);
    }

    /** 邮箱登录获取验证码前是否需滑块验证 */
    public boolean isEmailLoginSliderCaptchaEnabled() {
        JSONObject login = getGroupJson(GROUP_LOGIN);
        if (!isEmailLoginEnabled()) {
            return false;
        }
        return login.getBool("emailLoginSliderCaptchaEnabled", false);
    }

    public boolean isRememberMeEnabled() {
        return getGroupJson(GROUP_LOGIN).getBool("rememberMe", true);
    }

    public int getMaxRetryCount() {
        int n = getGroupJson(GROUP_LOGIN).getInt("maxRetryCount", 5);
        return n < 1 ? 5 : Math.min(n, 20);
    }

    /** IP 登录失败锁定阈值（可与账号分开配置，默认更宽松） */
    public int getMaxRetryCountIp() {
        int n = getGroupJson(GROUP_LOGIN).getInt("maxRetryCountIp", 20);
        return n < 1 ? 20 : Math.min(n, 50);
    }

    public int getLockTimeMinutes() {
        int n = getGroupJson(GROUP_LOGIN).getInt("lockTime", 10);
        return n < 1 ? 10 : Math.min(n, 120);
    }

    public boolean isRegisterEnabled() {
        return getGroupJson(GROUP_REGISTER).getBool("enabled", true);
    }

    public boolean isRegisterCaptchaEnabled() {
        JSONObject reg = getGroupJson(GROUP_REGISTER);
        if (reg.containsKey("captchaEnabled")) {
            return reg.getBool("captchaEnabled", true);
        }
        return isCaptchaEnabled();
    }

    public String getRegisterCaptchaType() {
        JSONObject reg = getGroupJson(GROUP_REGISTER);
        if (reg.containsKey("captchaType")) {
            String type = reg.getStr("captchaType", CAPTCHA_TYPE_IMAGE);
            return StrUtil.isBlank(type) ? CAPTCHA_TYPE_IMAGE : type;
        }
        return getCaptchaType();
    }

    public String getRegisterDefaultRoleCode() {
        String code = getGroupJson(GROUP_REGISTER).getStr("defaultRoleCode", "user");
        return StrUtil.isBlank(code) ? "user" : code.trim();
    }

    public boolean isRegisterNeedAudit() {
        return getGroupJson(GROUP_REGISTER).getBool("needAudit", false);
    }

    /** 注册审核通知人；为空时由业务层回退至超级管理员 */
    public List<Long> getRegisterAuditorUserIds() {
        JSONArray arr = getGroupJson(GROUP_REGISTER).getJSONArray("auditorUserIds");
        if (arr == null || arr.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> ids = new ArrayList<>();
        for (Object o : arr) {
            if (o == null) {
                continue;
            }
            long id;
            if (o instanceof Number) {
                id = ((Number) o).longValue();
            } else {
                // 配置是自由 JSON：JSON null 会被迭代为字符串 "null"，
                // 手工编辑也可能混入空串或非数字内容，单条脏数据不应让整份配置读取失败
                String text = String.valueOf(o).trim();
                if (StrUtil.isBlank(text) || "null".equalsIgnoreCase(text)) {
                    continue;
                }
                try {
                    id = Long.parseLong(text);
                } catch (NumberFormatException e) {
                    continue;
                }
            }
            if (id > 0 && !ids.contains(id)) {
                ids.add(id);
            }
        }
        return ids;
    }

    public int getRegisterMinPasswordLength() {
        int n = getGroupJson(GROUP_REGISTER).getInt("minPasswordLength", 6);
        return n < 6 ? 6 : Math.min(n, 32);
    }

    // ---------- 前端与 API 安全 ----------
    public boolean isDisableDevtool() {
        return getGroupJson(GROUP_SECURITY).getBool("disableDevtool", true);
    }

    /** Sa-Token is-concurrent，默认 false（禁止多端同时在线） */
    public boolean isConcurrentLogin() {
        return getGroupJson(GROUP_SECURITY).getBool("isConcurrent", false);
    }

    /** SM4 数据加密开启状态 */
    public boolean isSm4EncryptEnabled() {
        return getGroupJson(GROUP_SECURITY).getBool("sm4EncryptEnabled", false);
    }

    /**
     * SM4 数据加密是否生效。
     *
     * 注意：自从引入 session-sign-init 会话随机密钥机制后，SM4 密钥由后端随机生成并存入 Redis，
     * 不再依赖 DB 中配置的静态 sm4SecretKey。只要管理员将加密开关打开即生效。
     */
    public boolean isSm4EncryptEffective() {
        return isSm4EncryptEnabled();
    }

    /**
     * 国密 HMAC-SM3 接口签名开关（管理后台「数字签名」开关）。
     *
     * <p>配置 key 沿用历史命名 {@code sm2SignEnabled}：该开关从引入起控制的就是
     * HMAC-SM3 请求签名，与 SM2 非对称加密无关。这里只修正方法名，
     * 配置 key 保持原样，避免存量数据读不到导致签名校验被静默关闭。</p>
     */
    public boolean isSm3SignEnabled() {
        return getGroupJson(GROUP_SECURITY).getBool("sm2SignEnabled", false);
    }

    /** 国密 HMAC-SM3 签名 Key (未配置时优先回退使用 SM4 对称密钥) */
    public String getSm3SignKey() {
        String key = getGroupJson(GROUP_SECURITY).getStr("sm3SignKey", "");
        if (StrUtil.isNotBlank(key)) return key.trim();
        return getSm4SecretKey();
    }

    /**
     * HMAC-SM3 接口签名是否生效（方法名沿用历史命名）。
     *
     * 注意：自从引入 session-sign-init 会话随机密钥机制后，签名密钥由后端随机生成并存入 Redis，
     * 不再依赖 DB 中配置的静态 sm3SignKey / sm4SecretKey。
     * 因此，只要管理员在后台将签名开关打开，签名功能即生效，无需额外配置静态密钥字段。
     */
    public boolean isSm2SignEffective() {
        return isSm3SignEnabled() || getGroupJson(GROUP_SECURITY).getBool("sm3SignEnabled", false);
    }

    /**
     * SM2 数字信封（模式 B）是否生效。
     *
     * <p>必须同时满足两点：管理员开关打开 + 服务端确实配置了 SM2 私钥。
     * 只开开关却没有私钥时，客户端会拿到 {@code enabled=false} 的响应并自动降级到
     * 会话密钥模式，因此这里不要求私钥存在（否则开关在未配密钥的环境下等于永久关闭，
     * 与后台页面显示不一致）。</p>
     *
     * <p>该开关用于让管理员在信封链路出现兼容问题时紧急关闭：
     * 关闭后 {@link com.admin.server.framework.security.core.filter.ApiSecurityFilter}
     * 会拒绝 {@code X-Encrypted-Payload: SM2-SM4-GCM} 的请求，客户端随即回退模式 A。</p>
     */
    public boolean isSm2EnvelopeEnabled() {
        return getGroupJson(GROUP_SECURITY).getBool("sm2EnvelopeEnabled", true);
    }

    /** 时间戳校验开启状态（默认开启） */
    public boolean isTimestampEnabled() {
        return getGroupJson(GROUP_SECURITY).getBool("timestampEnabled", true);
    }

    /** Nonce 随机数防重放校验开启状态（默认开启） */
    public boolean isNonceEnabled() {
        return getGroupJson(GROUP_SECURITY).getBool("nonceEnabled", true);
    }

    /** 风控总开关，默认开启 */
    public boolean isRiskEnabled() {
        return getGroupJson(GROUP_SECURITY).getBool("riskEnabled", true);
    }

    /** 风险分滑动窗口（分钟），默认 60；窗口外的分值自动失效，相当于自然衰减 */
    public int getRiskWindowMinutes() {
        int n = getGroupJson(GROUP_SECURITY).getInt("riskWindowMinutes", 60);
        return Math.max(5, Math.min(n, 1440));
    }

    /** 关注阈值，默认 30 */
    public int getRiskNoticeScore() {
        int n = getGroupJson(GROUP_SECURITY).getInt("riskNoticeScore", 30);
        return Math.max(10, Math.min(n, 2000));
    }

    /** 警告阈值，默认 50，必须高于关注阈值 */
    public int getRiskWarnScore() {
        int n = getGroupJson(GROUP_SECURITY).getInt("riskWarnScore", 50);
        return Math.max(getRiskNoticeScore() + 1, Math.min(n, 3000));
    }

    /** 挑战阈值，默认 70，必须高于警告阈值 */
    public int getRiskChallengeScore() {
        int n = getGroupJson(GROUP_SECURITY).getInt("riskChallengeScore", 70);
        return Math.max(getRiskWarnScore() + 1, Math.min(n, 4000));
    }

    /** 风险分触发临时封禁的阈值，默认 90，必须高于挑战阈值 */
    public int getRiskBlockScore() {
        int n = getGroupJson(GROUP_SECURITY).getInt("riskBlockScore", 90);
        return Math.max(getRiskChallengeScore() + 1, Math.min(n, 5000));
    }

    /** 风险分触发最高档封禁的阈值，默认 120，且必须高于临时封禁阈值 */
    public int getRiskBanScore() {
        int n = getGroupJson(GROUP_SECURITY).getInt("riskBanScore", 120);
        return Math.max(getRiskBlockScore() + 1, Math.min(n, 10000));
    }

    /** 临时封禁时长（秒），默认 1 小时 */
    public long getRiskBlockSeconds() {
        int n = getGroupJson(GROUP_SECURITY).getInt("riskBlockSeconds", 3600);
        return Math.max(60, Math.min(n, 604800));
    }

    /** 最高档封禁时长（秒），默认 24 小时 */
    public long getRiskBanSeconds() {
        int n = getGroupJson(GROUP_SECURITY).getInt("riskBanSeconds", 86400);
        return Math.max(getRiskBlockSeconds(), Math.min(n, 2592000));
    }

    /** 是否需要风控二次验证（挑战），默认关闭：开启后高风险主体的写操作会被要求先验证 */
    public boolean isRiskChallengeEnabled() {
        return getGroupJson(GROUP_SECURITY).getBool("riskChallengeEnabled", false);
    }

    /** 风险告警 webhook 地址，为空表示不推送 */
    public String getRiskAlertWebhook() {
        return StrUtil.trimToEmpty(getGroupJson(GROUP_SECURITY).getStr("riskAlertWebhook", ""));
    }

    /** 行为识别开关，默认开启：翻页遍历、批量导出、越权探测 */
    public boolean isRiskBehaviorEnabled() {
        return getGroupJson(GROUP_SECURITY).getBool("riskBehaviorEnabled", true);
    }

    /** 翻页扫描阈值：窗口内不同页码数达到该值判定为遍历，默认 8 */
    public int getRiskPageScanThreshold() {
        int n = getGroupJson(GROUP_SECURITY).getInt("riskPageScanThreshold", 8);
        return Math.max(3, Math.min(n, 200));
    }

    /** 批量导出阈值：窗口内导出/下载次数达到该值判定为批量拉取，默认 5 */
    public int getRiskExportThreshold() {
        int n = getGroupJson(GROUP_SECURITY).getInt("riskExportThreshold", 5);
        return Math.max(2, Math.min(n, 100));
    }

    /** 404 路径扫描阈值：60 秒内不同 404 路径数达到该值判定为目录/漏洞扫描，默认 15 */
    public int getRiskPathScanThreshold() {
        int n = getGroupJson(GROUP_SECURITY).getInt("riskPathScanThreshold", 15);
        return Math.max(5, Math.min(n, 200));
    }

    /** 风控 IP/CIDR 白名单（逗号或换行分隔），为空表示未配置 */
    public String getRiskIpWhitelist() {
        return StrUtil.trimToEmpty(getGroupJson(GROUP_SECURITY).getStr("riskIpWhitelist", ""));
    }

    /** 自定义爬虫/扫描器 UA 关键字（逗号或换行分隔），叠加于内置指纹库 */
    public String getRiskCustomUaKeywords() {
        return StrUtil.trimToEmpty(getGroupJson(GROUP_SECURITY).getStr("riskCustomUaKeywords", ""));
    }

    /** 蜜罐诱捕总开关，默认关闭：蜜罐路径匿名可达，上线前必须确认该前缀下没有真实接口 */
    public boolean isHoneypotEnabled() {
        return getGroupJson(GROUP_SECURITY).getBool("honeypotEnabled", false);
    }

    /** 蜜罐命中时追加的风险分，默认 80，范围 20～500 */
    public int getHoneypotRiskDelta() {
        int n = getGroupJson(GROUP_SECURITY).getInt("honeypotRiskDelta", 80);
        return Math.max(20, Math.min(n, 500));
    }

    /** 蜜罐命中后的封禁时长（秒），默认 24 小时，范围 60～604800 */
    public long getHoneypotBlockSeconds() {
        int n = getGroupJson(GROUP_SECURITY).getInt("honeypotBlockSeconds", 86400);
        return Math.max(60, Math.min(n, 604800));
    }

    /** 蜜罐响应随机延迟上限（毫秒），默认 300，范围 0～3000；用于消耗扫描器并发 */
    public int getHoneypotTarpitMs() {
        int n = getGroupJson(GROUP_SECURITY).getInt("honeypotTarpitMs", 300);
        return Math.max(0, Math.min(n, 3000));
    }

    /** SM4 对称秘钥（16 字节密钥），未配置时返回空串（不提供硬编码兜底密钥） */
    public String getSm4SecretKey() {
        String key = getGroupJson(GROUP_SECURITY).getStr("sm4SecretKey", "");
        return StrUtil.isBlank(key) ? "" : key.trim();
    }

    /** 是否启用 SM2 密码与凭证非对称加密传输（默认开启） */
    public boolean isSm2EncryptEnabled() {
        return getGroupJson(GROUP_SECURITY).getBool("sm2EncryptEnabled", true);
    }

    /**
     * 获取 SM2 椭圆公钥（用于下发给前端进行密码加密）。
     *
     * <p>密钥优先级（必须与 {@link #getSm2PrivateKey()} 完全一致，
     * 否则会出现「用 A 公钥加密、用 B 私钥解密」导致登录必然失败）：</p>
     * <ol>
     *   <li><b>配置文件</b> {@code app.security.crypto.sm2.public-key}：生产标准路径；</li>
     *   <li>数据库 {@code security.sm2PublicKey}：后台手工配置的兼容路径；</li>
     *   <li>运行时托管的密钥对：仅在前两者都未配置时兜底，用于老部署平滑过渡。</li>
     * </ol>
     */
    public String getSm2PublicKey() {
        // ① 优先使用配置文件持久化密钥（与信封服务同源，保证两处下发的公钥一致）
        String configured = securityCryptoProperties.getActiveSm2PublicKey();
        if (StrUtil.isNotBlank(configured)) {
            return configured.trim();
        }
        // ② 后台手工配置
        String key = getGroupJson(GROUP_SECURITY).getStr("sm2PublicKey", "");
        if (StrUtil.isNotBlank(key)) {
            return key.trim();
        }
        // ③ 运行时兜底
        return sm2KeyManager.getPublicKey();
    }

    /**
     * 获取 SM2 椭圆私钥（仅存服务端，用于解密前端密文密码）。
     *
     * <p>优先级与 {@link #getSm2PublicKey()} 严格对应，确保加解密使用同一对密钥。
     * 私钥不会出现在任何接口响应中。</p>
     */
    public String getSm2PrivateKey() {
        // ① 优先使用配置文件持久化密钥
        String configured = securityCryptoProperties.getActiveSm2PrivateKey();
        if (StrUtil.isNotBlank(configured)) {
            return configured.trim();
        }
        // ② 后台手工配置
        String key = getGroupJson(GROUP_SECURITY).getStr("sm2PrivateKey", "");
        if (StrUtil.isNotBlank(key)) {
            return key.trim();
        }
        // ③ 运行时兜底
        return sm2KeyManager.getPrivateKey();
    }

    /**
     * 轮换运行时 SM2 密钥对。仅在未显式配置固定密钥时生效。
     */
    public void rotateRuntimeSm2KeyPair() {
        sm2KeyManager.rotate();
    }

    /**
     * 解析并解密客户端提交的用户口令（密码）。
     * <p>若客户端采用国密 SM2 满血标准公钥加密（支持 sm2: 前缀或标准十六进制密文），
     * 使用系统 SM2 椭圆私钥解密为原始明文；
     * 若未加密或非 SM2 密文格式，安全原样返回，确保向后兼容与绝对零回归。</p>
     *
     * @param rawPassword 原始传入密码字符串
     * @return 解密后的明文密码
     */
    public String decryptPasswordIfEncrypted(String rawPassword) {
        String priKey = getSm2PrivateKey();
        return Sm2Util.decryptPasswordIfEncrypted(priKey, rawPassword);
    }

    // ---------- 短信配置 ----------
    public boolean isSmsEnabled() {
        return getGroupJson(GROUP_SMS).getBool("enabled", false);
    }

    public String getSmsProvider() {
        String provider = getGroupJson(GROUP_SMS).getStr("provider", "aliyunAuth");
        if (StrUtil.isBlank(provider)) {
            return "aliyunAuth";
        }
        provider = provider.trim();
        // 旧值 aliyun 已切换为短信认证方案
        if ("aliyun".equals(provider)) {
            return "aliyunAuth";
        }
        return provider;
    }

    public String getSmsAccessKeyId() {
        return getGroupJson(GROUP_SMS).getStr("accessKeyId", "");
    }

    public String getSmsAccessKeySecret() {
        return getGroupJson(GROUP_SMS).getStr("accessKeySecret", "");
    }

    public String getSmsSignName() {
        return getGroupJson(GROUP_SMS).getStr("signName", "");
    }

    public String getSmsTencentAppId() {
        return getGroupJson(GROUP_SMS).getStr("tencentAppId", "");
    }

    public String getSmsTemplateVerifyCode() {
        return getGroupJson(GROUP_SMS).getStr("templateVerifyCode", "");
    }

    public String getSmsTemplateResetPassword() {
        return getGroupJson(GROUP_SMS).getStr("templateResetPassword", "");
    }

    public String getSmsTemplateModifyPhone() {
        return getGroupJson(GROUP_SMS).getStr("templateModifyPhone", "");
    }

    public String getSmsTemplateBindPhone() {
        return getGroupJson(GROUP_SMS).getStr("templateBindPhone", "");
    }

    public String getSmsTemplateVerifyBindPhone() {
        return getGroupJson(GROUP_SMS).getStr("templateVerifyBindPhone", "");
    }

    /** @deprecated 短信认证不支持通知模板，保留读取兼容旧 JSON */
    public String getSmsTemplateNotice() {
        return getGroupJson(GROUP_SMS).getStr("templateNotice", "");
    }

    /** 短信认证方案名称（CheckSmsVerifyCode），可为空 */
    public String getSmsSchemeName() {
        return getGroupJson(GROUP_SMS).getStr("schemeName", "");
    }

    /** 验证码有效期（分钟），用于短信认证模板参数 min */
    public int getSmsCodeExpireMinutes() {
        int minutes = getGroupJson(GROUP_SMS).getInt("codeExpireMinutes", 5);
        return minutes < 1 ? 5 : Math.min(minutes, 30);
    }

    public boolean isAliyunAuthSmsProvider() {
        return "aliyunAuth".equals(getSmsProvider());
    }

    // ---------- 邮件配置 ----------
    public boolean isEmailEnabled() {
        return getGroupJson(GROUP_EMAIL).getBool("enabled", true);
    }

    public String getEmailProvider() {
        return getGroupJson(GROUP_EMAIL).getStr("provider", "qq");
    }

    public String getEmailHost() {
        return getGroupJson(GROUP_EMAIL).getStr("host", "smtp.qq.com");
    }

    public int getEmailPort() {
        return getGroupJson(GROUP_EMAIL).getInt("port", 465);
    }

    public String getEmailUsername() {
        return getGroupJson(GROUP_EMAIL).getStr("username", "");
    }

    public String getEmailPassword() {
        return getGroupJson(GROUP_EMAIL).getStr("password", "");
    }

    public String getEmailFromName() {
        return getGroupJson(GROUP_EMAIL).getStr("fromName", "wu-admin 系统团队");
    }

    public boolean isEmailAuthEnabled() {
        return getGroupJson(GROUP_EMAIL).getBool("authEnabled", true);
    }

    public String getEmailSecurityType() {
        return getGroupJson(GROUP_EMAIL).getStr("securityType", "SSL");
    }

    public int getEmailConnectionTimeoutMs() {
        int ms = getGroupJson(GROUP_EMAIL).getInt("connectionTimeoutMs", 5000);
        return ms < 1000 ? 5000 : Math.min(ms, 30000);
    }

    public int getEmailTimeoutMs() {
        int ms = getGroupJson(GROUP_EMAIL).getInt("timeoutMs", 5000);
        return ms < 1000 ? 5000 : Math.min(ms, 30000);
    }

    public int getEmailWriteTimeoutMs() {
        int ms = getGroupJson(GROUP_EMAIL).getInt("writeTimeoutMs", 5000);
        return ms < 1000 ? 5000 : Math.min(ms, 30000);
    }

    public String getEmailEncoding() {
        String enc = getGroupJson(GROUP_EMAIL).getStr("encoding", "UTF-8");
        return StrUtil.isBlank(enc) ? "UTF-8" : enc.trim();
    }

    public boolean isEmailDebug() {
        return getGroupJson(GROUP_EMAIL).getBool("debug", false);
    }

    public int getEmailCodeExpireMinutes() {
        int m = getGroupJson(GROUP_EMAIL).getInt("codeExpireMinutes", 5);
        return m < 1 ? 5 : Math.min(m, 30);
    }

    public int getEmailCodeLength() {
        int len = getGroupJson(GROUP_EMAIL).getInt("codeLength", 6);
        return len < 4 ? 6 : Math.min(len, 8);
    }

    public int getEmailDailyLimitPerEmail() {
        int limit = getGroupJson(GROUP_EMAIL).getInt("dailyLimitPerEmail", 20);
        return limit < 1 ? 20 : Math.min(limit, 100);
    }

    public int getEmailSendIntervalSeconds() {
        int s = getGroupJson(GROUP_EMAIL).getInt("sendIntervalSeconds", 60);
        return s < 10 ? 60 : Math.min(s, 300);
    }

    public JavaMailSenderImpl buildDynamicMailSender() {
        JavaMailSenderImpl impl = new JavaMailSenderImpl();
        impl.setHost(getEmailHost());
        impl.setPort(getEmailPort());
        impl.setUsername(getEmailUsername());
        impl.setPassword(getEmailPassword());
        impl.setDefaultEncoding(getEmailEncoding());

        Properties props = impl.getJavaMailProperties();
        props.put("mail.smtp.auth", String.valueOf(isEmailAuthEnabled()));

        String secType = getEmailSecurityType();
        if ("SSL".equalsIgnoreCase(secType)) {
            props.put("mail.smtp.ssl.enable", "true");
            props.put("mail.smtp.socketFactory.class", "javax.net.ssl.SSLSocketFactory");
            props.put("mail.smtp.socketFactory.port", String.valueOf(getEmailPort()));
        } else if ("TLS".equalsIgnoreCase(secType) || "STARTTLS".equalsIgnoreCase(secType)) {
            props.put("mail.smtp.starttls.enable", "true");
            props.put("mail.smtp.starttls.required", "true");
        }

        int connTimeout = getEmailConnectionTimeoutMs();
        int timeout = getEmailTimeoutMs();
        int writeTimeout = getEmailWriteTimeoutMs();

        props.put("mail.smtp.connectiontimeout", String.valueOf(connTimeout));
        props.put("mail.smtp.timeout", String.valueOf(timeout));
        props.put("mail.smtp.writetimeout", String.valueOf(writeTimeout));

        if (isEmailDebug()) {
            props.put("mail.debug", "true");
        }

        return impl;
    }

    /** 工作台统计：每组配置只读一次 Redis，避免重复 getGroupJson */
    public void fillDashboardConfigFields(Map<String, Object> stats) {
        JSONObject site = getGroupJson(GROUP_SITE);
        stats.put("platformName", site.getStr("platformName", "Admin Platform"));
        stats.put("platformSubtitle", site.getStr("platformSubtitle", "统一运维 · 高效管控"));

        JSONObject file = getGroupJson(GROUP_FILE);
        int maxMb = file.getInt("maxSizeMb", defaultMaxSizeMb);
        stats.put("fileMaxSizeMb", maxMb < 1 ? defaultMaxSizeMb : Math.min(maxMb, PLATFORM_MAX_FILE_MB));
        String ext = file.getStr("allowedExtensions", defaultAllowedExtensions);
        stats.put("fileAllowedExtensions", StrUtil.isBlank(ext) ? defaultAllowedExtensions : ext.trim());

        JSONObject session = getGroupJson(GROUP_SESSION);
        int hours = session.getInt("tokenExpireHours", 24);
        stats.put("tokenExpireHours", Math.max(1, Math.min(hours, 720)));

        JSONObject login = getGroupJson(GROUP_LOGIN);
        stats.put("loginCaptchaEnabled", isCaptchaEnabled());
        stats.put("loginCaptchaType", getCaptchaType());
        stats.put("loginRememberMe", login.getBool("rememberMe", true));
        int maxRetry = login.getInt("maxRetryCount", 5);
        stats.put("loginMaxRetryCount", maxRetry < 1 ? 5 : Math.min(maxRetry, 20));
        int lockMin = login.getInt("lockTime", 10);
        stats.put("loginLockTimeMinutes", lockMin < 1 ? 10 : Math.min(lockMin, 120));

        JSONObject register = getGroupJson(GROUP_REGISTER);
        stats.put("registerEnabled", register.getBool("enabled", true));
        stats.put("registerNeedAudit", register.getBool("needAudit", false));
    }

    public Map<String, Object> buildPublicConfig() {
        Map<String, Object> result = new HashMap<>();

        Map<String, Object> site = new HashMap<>();
        site.put("platformName", getPlatformName());
        site.put("platformSubtitle", getPlatformSubtitle());
        site.put("loginWelcome", getLoginWelcome());
        site.put("registerTitle", getRegisterTitle());
        site.put("copyright", getCopyright());
        site.put("icpEnabled", isIcpEnabled());
        site.put("icpNumber", getIcpNumber());
        site.put("icpUrl", getIcpUrl());
        result.put("site", site);

        JSONObject loginJson = getGroupJson(GROUP_LOGIN);
        Map<String, Object> login = new HashMap<>();
        login.put("captchaEnabled", isCaptchaEnabled());
        login.put("captchaType", getCaptchaType());
        login.put("smsLoginEnabled", isSmsLoginEnabled());
        login.put("smsLoginSliderCaptchaEnabled", isSmsLoginSliderCaptchaEnabled());
        login.put("emailLoginEnabled", isEmailLoginEnabled());
        login.put("emailLoginSliderCaptchaEnabled", isEmailLoginSliderCaptchaEnabled());
        login.put("rememberMe", loginJson.getBool("rememberMe", true));
        login.put("maxRetryCount", getMaxRetryCount());
        login.put("maxRetryCountIp", getMaxRetryCountIp());
        login.put("lockTime", getLockTimeMinutes());
        login.put("smsEnabled", isSmsEnabled());
        login.put("emailEnabled", isEmailEnabled());
        result.put("login", login);

        Map<String, Object> register = new HashMap<>();
        register.put("enabled", isRegisterEnabled());
        register.put("captchaEnabled", isRegisterCaptchaEnabled());
        register.put("captchaType", getRegisterCaptchaType());
        register.put("defaultRoleCode", getRegisterDefaultRoleCode());
        register.put("needAudit", isRegisterNeedAudit());
        register.put("minPasswordLength", getRegisterMinPasswordLength());
        result.put("register", register);

        Map<String, Object> security = new HashMap<>();
        security.put("disableDevtool", isDisableDevtool());

        // 【安全加固 P0】接口签名/加密密钥不再通过公开接口明文下发给客户端。
        // 客户端须调用 POST /auth/session-sign-init（携带 clientId）换取一次性会话临时密钥。
        // 此处仅告知客户端「服务端是否已启用签名/加密」，不暴露任何密钥材料。
        boolean sm3SignActive = isSm2SignEffective();
        boolean sm4Active = isSm4EncryptEffective();
        security.put("sm3SignEnabled", sm3SignActive);
        security.put("sm2SignEnabled", sm3SignActive);
        security.put("sm4EncryptEnabled", sm4Active);
        security.put("sm2EncryptEnabled", isSm2EncryptEnabled());
        security.put("sm2PublicKey", getSm2PublicKey());
        // SM2 数字信封开关：管理后台可切换，关闭后过滤器拒绝信封请求、客户端回退模式 A。
        // 必须下发，否则前端配置页的开关会显示默认值而非服务端真实状态。
        security.put("sm2EnvelopeEnabled", isSm2EnvelopeEnabled());

        // 以下三项是「服务端配置文件控制、页面只读展示」的运行时真实状态。
        // 管理后台把它们显示成开关，但开关本体在服务器环境变量里，
        // 因此这里如实下发，让页面能反映真实值而不是写死的假状态。
        security.put("dbEncryptEnabled", securityCryptoProperties.isDbEncryptEnabled());
        security.put("blindIndexEnabled", StrUtil.isNotBlank(securityCryptoProperties.resolveSearchIndexKeyQuietly()));
        security.put("sm2KeyVersion", securityCryptoProperties.getSm2().getKeyVersion());
        // 严禁输出：sm4Key / sm3SignKey / sm2PrivateKey 等任何私钥或对称会话材料

        result.put("security", security);

        Map<String, Object> ai = new HashMap<>();
        ai.put("assistantEnabled", isAiAssistantEnabled());
        result.put("ai", ai);

        return result;
    }

    // ---------- AI 助手 ----------

    /** AI 助手悬浮小窗/全局 AI 功能开关（true 开启，false 关闭） */
    public boolean isAiAssistantEnabled() {
        return getGroupJson(GROUP_AI).getBool("assistantEnabled", true);
    }

    /** AI 助手全局项目知识块（Markdown，注入 system 提示词），未配置时返回空串 */
    public String getAiGlobalKnowledge() {
        return getGroupJson(GROUP_AI).getStr("globalKnowledge", "");
    }

    /** AI 助手回答边界策略：focus(聚焦本系统，默认) / open(开放问答) */
    public String getAiAnswerScope() {
        String scope = getGroupJson(GROUP_AI).getStr("answerScope", "focus");
        return "open".equalsIgnoreCase(scope) ? "open" : "focus";
    }

    /** AI 对话：单用户每日 token 兜底配额（0 表示不限制），未命中角色规则时生效 */
    public long getAiTokensPerUserDaily() {
        return clampTokenQuota(getGroupJson(GROUP_AI).getLong("tokensPerUserDaily", 100000L));
    }

    /**
     * AI 对话：角色级每日 token 配额映射 roleId -&gt; tokensDaily（已 clamp）。
     * 配置缺失或解析异常时返回空映射，由调用方回退兜底配额。
     */
    public Map<Long, Long> getAiRoleTokenQuotas() {
        Map<Long, Long> result = new HashMap<>();
        try {
            JSONArray arr = getGroupJson(GROUP_AI).getJSONArray("roleTokenQuotas");
            if (arr == null) {
                return result;
            }
            for (int i = 0; i < arr.size(); i++) {
                JSONObject item = arr.getJSONObject(i);
                if (item == null) {
                    continue;
                }
                Long roleId = item.getLong("roleId");
                if (roleId == null || roleId <= 0) {
                    continue;
                }
                result.put(roleId, clampTokenQuota(item.getLong("tokensDaily", 0L)));
            }
        } catch (Exception e) {
            return new HashMap<>();
        }
        return result;
    }

    /** token 配额收敛：非正数归零（表示不限制），上限 1000 万 */
    private long clampTokenQuota(long n) {
        if (n <= 0) {
            return 0L;
        }
        return Math.min(n, 10_000_000L);
    }

    // ---------- ConfigFacade：通用键值读取 ----------

    @Override
    public String getString(String groupCode, String field, String defaultValue) {
        String value = getGroupJson(groupCode).getStr(field);
        return value != null ? value : defaultValue;
    }

    @Override
    public int getInt(String groupCode, String field, int defaultValue) {
        Integer value = getGroupJson(groupCode).getInt(field);
        return value != null ? value : defaultValue;
    }

    @Override
    public boolean getBoolean(String groupCode, String field, boolean defaultValue) {
        Boolean value = getGroupJson(groupCode).getBool(field);
        return value != null ? value : defaultValue;
    }

    @Override
    public List<String> getStringList(String groupCode, String field) {
        JSONArray arr = getGroupJson(groupCode).getJSONArray(field);
        if (arr == null || arr.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> values = new ArrayList<>();
        for (Object o : arr) {
            if (o != null) {
                values.add(String.valueOf(o));
            }
        }
        return values;
    }

    @Override
    public Map<String, Object> getGroupMap(String groupCode) {
        JSONObject json = getGroupJson(groupCode);
        return json == null ? Collections.emptyMap() : new LinkedHashMap<>(json);
    }
}
