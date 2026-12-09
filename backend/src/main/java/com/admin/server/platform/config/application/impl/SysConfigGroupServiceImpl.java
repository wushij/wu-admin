package com.admin.server.platform.config.application.impl;
import lombok.RequiredArgsConstructor;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.admin.server.common.exception.BusinessException;
import com.admin.server.common.util.ClientIpUtils;
import com.admin.server.platform.config.infrastructure.persistence.po.SysConfigGroupDO;
import com.admin.server.platform.config.infrastructure.persistence.mapper.SysConfigGroupMapper;
import com.admin.server.platform.config.infrastructure.cache.SysConfigCacheService;
import com.admin.server.platform.config.infrastructure.crypto.SysConfigSecretCrypto;
import com.admin.server.platform.config.application.SysConfigGroupService;
import com.admin.server.platform.config.application.SystemConfigHelper;
import com.admin.server.platform.config.api.WebhookValidatorPort;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.admin.server.framework.log.core.OperLogContext;

@Service
@RequiredArgsConstructor
public class SysConfigGroupServiceImpl implements SysConfigGroupService {

    private static final Set<String> LOGIN_CAPTCHA_TYPES = Set.of(
            SystemConfigHelper.CAPTCHA_TYPE_IMAGE,
            SystemConfigHelper.CAPTCHA_TYPE_SLIDER);

    private static final Set<String> REGISTER_CAPTCHA_TYPES = Set.of(
            SystemConfigHelper.CAPTCHA_TYPE_IMAGE,
            SystemConfigHelper.CAPTCHA_TYPE_SLIDER);

    private final SysConfigGroupMapper configGroupMapper;
    private final SysConfigCacheService sysConfigCacheService;
    private final SystemConfigHelper systemConfigHelper;
    private final WebhookValidatorPort webhookValidatorPort;
    private final SysConfigSecretCrypto sysConfigSecretCrypto;

    @Override
    public List<SysConfigGroupDO> listAll() {
        return configGroupMapper.selectList(
                new LambdaQueryWrapper<SysConfigGroupDO>().orderByAsc(SysConfigGroupDO::getId));
    }

    @Override
    public SysConfigGroupDO getByGroupCode(String groupCode) {
        return configGroupMapper.selectOne(
                new LambdaQueryWrapper<SysConfigGroupDO>().eq(SysConfigGroupDO::getGroupCode, groupCode));
    }

    @Override
    public void updateConfig(String groupCode, String configValue) {
        if (!JSONUtil.isTypeJSON(configValue)) {
            throw new BusinessException("配置内容必须是合法 JSON");
        }
        JSONObject json = JSONUtil.parseObj(configValue);
        validateGroupConfig(groupCode, json);
        SysConfigGroupDO row = getByGroupCode(groupCode);
        if (row == null) {
            throw new BusinessException("配置分组不存在: " + groupCode);
        }

        JSONObject oldJson;
        if (StrUtil.isNotBlank(row.getConfigValue()) && JSONUtil.isTypeJSON(row.getConfigValue())) {
            JSONObject storedOld = JSONUtil.parseObj(row.getConfigValue());
            oldJson = sysConfigSecretCrypto != null
                    ? sysConfigSecretCrypto.decryptGroupJson(groupCode, storedOld)
                    : storedOld;
        } else {
            oldJson = new JSONObject();
        }

        List<String> diffItems = buildConfigDiffs(groupCode, oldJson, json);
        if (diffItems.isEmpty()) {
            // 未发生任何实际配置改动：跳过生成无意义的操作日志与 DB 更新
            OperLogContext.setSkipLog(true);
            return;
        }

        String groupTitle = getGroupTitle(groupCode);
        OperLogContext.setTitle("系统配置 - " + groupTitle);
        OperLogContext.setDiffItems(diffItems);
        // 摘要只展示前 6 项，完整变更仍保留在「变更明细」中，避免一行日志被几十个字段淹没
        int summaryLimit = 6;
        String summary = diffItems.size() <= summaryLimit
                ? String.join("；", diffItems)
                : String.join("；", diffItems.subList(0, summaryLimit)) + "；等 " + diffItems.size() + " 项";
        OperLogContext.setAction("修改系统配置「" + groupTitle + "」: " + summary);

        JSONObject persistedJson = sysConfigSecretCrypto != null
                ? sysConfigSecretCrypto.encryptGroupJson(groupCode, json)
                : json;
        row.setConfigValue(persistedJson.toString());
        configGroupMapper.updateById(row);
        sysConfigCacheService.refreshAll();
    }

    private String getGroupTitle(String groupCode) {
        if (groupCode == null) return "未知分组";
        switch (groupCode) {
            case SystemConfigHelper.GROUP_SITE: return "基础信息";
            case SystemConfigHelper.GROUP_SESSION: return "会话令牌";
            case SystemConfigHelper.GROUP_FILE: return "文件存储";
            case SystemConfigHelper.GROUP_RATE_LIMIT: return "接口限流";
            case SystemConfigHelper.GROUP_LOGIN: return "登录认证";
            case SystemConfigHelper.GROUP_REGISTER: return "注册认证";
            case SystemConfigHelper.GROUP_SMS: return "短信配置";
            case SystemConfigHelper.GROUP_EMAIL: return "邮件配置";
            case SystemConfigHelper.GROUP_THIRD_PARTY: return "第三方配置";
            case SystemConfigHelper.GROUP_PAYMENT: return "支付配置";
            case SystemConfigHelper.GROUP_SECURITY: return "安全防刷";
            case SystemConfigHelper.GROUP_AI: return "AI助手配置";
            default: return groupCode;
        }
    }

    private static final Set<String> SENSITIVE_KEY_NAMES = Set.of(
            "password", "oldpassword", "newpassword", "confirmpassword",
            "secret", "secretkey", "accesskey", "accesskeyid", "accesskeysecret",
            "privatekey", "publickey", "apiv3key", "certserialno",
            "appsecret", "clientsecret", "sm4secretkey", "sm3signkey",
            "token", "apikey"
    );

    private boolean isSensitiveKey(String key) {
        if (key == null) return false;
        String lower = key.toLowerCase();
        if (SENSITIVE_KEY_NAMES.contains(lower)) {
            return true;
        }
        return lower.endsWith("secret") || lower.endsWith("key") || lower.endsWith("password")
                || lower.endsWith("token") || lower.contains("privatekey") || lower.contains("apiv3key")
                || lower.contains("webhook");
    }

    private Object sanitizeForLog(Object obj) {
        if (obj == null) return null;
        if (obj instanceof JSONObject json) {
            JSONObject clean = new JSONObject();
            for (String k : json.keySet()) {
                Object val = json.get(k);
                if (isSensitiveKey(k)) {
                    clean.set(k, (val != null && StrUtil.isNotBlank(String.valueOf(val))) ? "******" : "");
                } else {
                    clean.set(k, sanitizeForLog(val));
                }
            }
            return clean;
        }
        if (obj instanceof JSONArray arr) {
            JSONArray cleanArr = new JSONArray();
            for (Object item : arr) {
                cleanArr.add(sanitizeForLog(item));
            }
            return cleanArr;
        }
        return obj;
    }

    private List<String> buildConfigDiffs(String groupCode, JSONObject oldJson, JSONObject newJson) {
        List<String> diffs = new java.util.ArrayList<>();
        if (oldJson == null) oldJson = new JSONObject();
        if (newJson == null) newJson = new JSONObject();

        Set<String> allKeys = new java.util.LinkedHashSet<>();
        allKeys.addAll(oldJson.keySet());
        allKeys.addAll(newJson.keySet());

        for (String key : allKeys) {
            Object oldVal = oldJson.get(key);
            Object newVal = newJson.get(key);
            if (java.util.Objects.equals(oldVal, newVal)) {
                continue;
            }
            // null 与空白字符串等价：首次保存时前端会提交整组字段，未填写的空字段不应产生「无 -> 」噪音
            if (!isSensitiveKey(key) && isBlankConfigValue(oldVal) && isBlankConfigValue(newVal)) {
                continue;
            }
            String label = getFieldLabel(groupCode, key);
            if (isSensitiveKey(key)) {
                boolean hadOld = oldVal != null && StrUtil.isNotBlank(String.valueOf(oldVal));
                boolean hasNew = newVal != null && StrUtil.isNotBlank(String.valueOf(newVal));
                if (!hadOld && hasNew) {
                    diffs.add(label + ": 未配置 -> 已配置");
                } else if (hadOld && !hasNew) {
                    diffs.add(label + ": 已配置 -> 已清空");
                } else {
                    diffs.add(label + ": [凭据已更新]");
                }
            } else {
                String oldStr = formatConfigValue(sanitizeForLog(oldVal));
                String newStr = formatConfigValue(sanitizeForLog(newVal));
                diffs.add(label + ": " + oldStr + " -> " + newStr);
            }
        }
        return diffs;
    }

    /** 配置值为空：null 或空白字符串（数字 0、布尔 false 不算空） */
    private boolean isBlankConfigValue(Object val) {
        return val == null || (val instanceof String && StrUtil.isBlank((String) val));
    }

    private String getFieldLabel(String groupCode, String key) {
        if (SystemConfigHelper.GROUP_FILE.equals(groupCode)) {
            switch (key) {
                case "type": return "存储引擎";
                case "localPath": return "本地存储路径";
                case "localDomain": return "本地访问域名";
                case "minioEndpoint": return "MinIO 地址";
                case "minioDomain": return "MinIO 访问域名";
                case "minioAccessKey": return "MinIO AccessKey";
                case "minioSecretKey": return "MinIO SecretKey";
                case "minioBucket": return "MinIO 存储桶";
                case "cosRegion": return "腾讯云地域";
                case "cosBucket": return "腾讯云存储桶";
                case "cosSecretId": return "腾讯云 SecretId";
                case "cosSecretKey": return "腾讯云 SecretKey";
                case "cosDomain": return "腾讯云访问域名";
                case "ossEndpoint": return "阿里云 Endpoint";
                case "ossBucket": return "阿里云存储桶";
                case "ossAccessKeyId": return "阿里云 AccessKeyId";
                case "ossAccessKeySecret": return "阿里云 AccessKeySecret";
                case "ossDomain": return "阿里云访问域名";
                default: break;
            }
        }
        if (SystemConfigHelper.GROUP_LOGIN.equals(groupCode)) {
            switch (key) {
                case "captchaEnabled": return "登录人机校检";
                case "captchaType": return "验证码类型";
                case "smsLoginEnabled": return "短信验证码登录";
                case "smsLoginSliderCaptchaEnabled": return "短信发送前滑块";
                case "emailLoginEnabled": return "邮箱验证码登录";
                case "emailLoginSliderCaptchaEnabled": return "邮箱发送前滑块";
                case "rememberMe": return "记住我";
                case "maxRetryCount": return "账号最大重试";
                case "maxRetryCountIp": return "IP最大重试";
                case "lockTime": return "锁定时长";
                default: break;
            }
        } else if (SystemConfigHelper.GROUP_SITE.equals(groupCode)) {
            switch (key) {
                case "platformName": return "系统名称";
                case "platformSubtitle": return "系统副标题";
                case "loginWelcome": return "登录页欢迎语";
                case "registerTitle": return "注册页标题";
                case "copyright": return "版权信息";
                case "icpEnabled": return "ICP备案展示";
                case "icpNumber": return "ICP备案号";
                case "icpUrl": return "工信部链接";
                default: break;
            }
        } else if (SystemConfigHelper.GROUP_REGISTER.equals(groupCode)) {
            switch (key) {
                case "enabled": return "开放注册";
                case "captchaEnabled": return "注册验证码";
                case "captchaType": return "验证码类型";
                case "needAudit": return "注册审核";
                default: break;
            }
        } else if (SystemConfigHelper.GROUP_SMS.equals(groupCode)) {
            switch (key) {
                case "enabled": return "启用短信";
                case "provider": return "短信服务商";
                default: break;
            }
        } else if (SystemConfigHelper.GROUP_EMAIL.equals(groupCode)) {
            switch (key) {
                case "enabled": return "启用邮件";
                case "fromEmail": return "发件人邮箱";
                case "host": return "SMTP 服务器";
                default: break;
            }
        } else if (SystemConfigHelper.GROUP_SECURITY.equals(groupCode)) {
            switch (key) {
                case "disableDevtool": return "禁用开发者工具";
                case "isConcurrent": return "并发登录";
                case "sm2EncryptEnabled": return "SM2密码加密";
                case "sm4EncryptEnabled": return "SM4数据加密";
                case "sm2SignEnabled":
                case "sm3SignEnabled": return "数字签名验签";
                case "sm2EnvelopeEnabled": return "SM2数字信封";
                case "timestampEnabled": return "时间戳校验";
                case "nonceEnabled": return "Nonce校验";
                case "riskEnabled": return "启用风控";
                case "riskWindowMinutes": return "风控滑动窗口";
                case "riskNoticeScore": return "关注阈值";
                case "riskWarnScore": return "警告阈值";
                case "riskChallengeScore": return "挑战阈值";
                case "riskBlockScore": return "临时封禁阈值";
                case "riskBanScore": return "最高档阈值";
                case "riskBlockSeconds": return "临时封禁时长";
                case "riskBanSeconds": return "最高档封禁时长";
                case "riskChallengeEnabled": return "启用风控挑战";
                case "riskBehaviorEnabled": return "行为识别";
                case "riskPageScanThreshold": return "翻页遍历阈值";
                case "riskExportThreshold": return "批量导出阈值";
                case "riskPathScanThreshold": return "404路径扫描阈值";
                case "riskIpWhitelist": return "风控IP白名单";
                case "riskCustomUaKeywords": return "自定义拦截UA关键字";
                case "riskAlertWebhook": return "告警Webhook";
                case "honeypotEnabled": return "蜜罐诱捕开关";
                case "honeypotRiskDelta": return "蜜罐命中风险分";
                case "honeypotBlockSeconds": return "蜜罐封禁时长";
                case "honeypotTarpitMs": return "蜜罐响应延迟";
                default: break;
            }
        }
        return key;
    }

    private String formatConfigValue(Object val) {
        if (val == null) return "无";
        if (val instanceof Boolean) {
            return ((Boolean) val) ? "开启" : "关闭";
        }
        if ("image".equals(val)) return "图片";
        if ("slider".equals(val)) return "滑块";
        String s = val.toString();
        if (s.length() > 20) {
            return s.substring(0, 17) + "...";
        }
        return s;
    }

    private void validateGroupConfig(String groupCode, JSONObject json) {
        switch (groupCode) {
            case SystemConfigHelper.GROUP_SITE:
                validateSiteConfig(json);
                break;
            case SystemConfigHelper.GROUP_SESSION:
                validateSessionConfig(json);
                break;
            case SystemConfigHelper.GROUP_FILE:
                validateFileConfig(json);
                break;
            case SystemConfigHelper.GROUP_RATE_LIMIT:
                validateRateLimitConfig(json);
                break;
            case SystemConfigHelper.GROUP_LOGIN:
                validateLoginConfig(json);
                break;
            case SystemConfigHelper.GROUP_REGISTER:
                validateRegisterConfig(json);
                break;
            case SystemConfigHelper.GROUP_SMS:
                validateSmsConfig(json);
                break;
            case SystemConfigHelper.GROUP_AI:
                validateAiConfig(json);
                break;
            case SystemConfigHelper.GROUP_THIRD_PARTY:
                validateThirdPartyConfig(json);
                break;
            case SystemConfigHelper.GROUP_SECURITY:
                validateSecurityConfig(json);
                break;
            default:
                break;
        }
    }

    private void validateSiteConfig(JSONObject json) {
        if (StrUtil.isBlank(json.getStr("platformName"))) {
            throw new BusinessException("平台名称不能为空");
        }
    }

    private void validateSessionConfig(JSONObject json) {
        int hours = json.getInt("tokenExpireHours", 24);
        if (hours < 1 || hours > 720) {
            throw new BusinessException("Token 有效期须在 1～720 小时之间");
        }
        int signHours = json.getInt("sessionSignExpireHours", 24);
        if (signHours < 1 || signHours > 120) {
            throw new BusinessException("会话签名密钥有效期须在 1～120 小时之间");
        }
    }

    private void validateFileConfig(JSONObject json) {
        int mb = json.getInt("maxSizeMb", 50);
        if (mb < 1 || mb > SystemConfigHelper.PLATFORM_MAX_FILE_MB) {
            throw new BusinessException(
                    "文件大小上限须在 1～" + SystemConfigHelper.PLATFORM_MAX_FILE_MB + " MB 之间");
        }
        if (StrUtil.isBlank(json.getStr("allowedExtensions"))) {
            throw new BusinessException("允许扩展名不能为空");
        }
    }

    private void validateRateLimitConfig(JSONObject json) {
        validateRate(json.getInt("captchaPerIpMinute", 40), "验证码接口");
        validateRate(json.getInt("loginPerIpMinute", 30), "登录接口");
        validateRate(json.getInt("registerPerIpMinute", 10), "注册接口");
        validateRate(json.getInt("smsPerIpMinute", 5), "短信发送");
        int interval = json.getInt("smsSendIntervalSeconds", 60);
        if (interval < 30 || interval > 300) {
            throw new BusinessException("短信发送间隔须在 30～300 秒之间");
        }
        validateDailyLimit(json.getInt("smsPerPhoneDaily", 10), "手机号每日短信");
        validateDailyLimit(json.getInt("smsPerIpDaily", 30), "IP 每日短信");
        validateRate(json.getInt("aiChatPerUserMinute", 8), "AI 对话每分钟");
        validateRateWithMax(json.getInt("apiPerIpMinute", 240), "业务 API", 2000);
        validateRateWithMax(json.getInt("authPerIpMinute", 60), "认证接口", 600);
        validateRateWithMax(json.getInt("filesPerIpMinute", 600), "文件访问", 5000);
    }

    private void validateSecurityConfig(JSONObject json) {
        int notice = json.getInt("riskNoticeScore", 30);
        int warn = json.getInt("riskWarnScore", 50);
        int challenge = json.getInt("riskChallengeScore", 70);
        int block = json.getInt("riskBlockScore", 90);
        int ban = json.getInt("riskBanScore", 120);
        if (notice < 10 || notice > 2000) {
            throw new BusinessException("关注阈值须在 10～2000 之间");
        }
        if (warn < 10 || warn > 3000) {
            throw new BusinessException("警告阈值须在 10～3000 之间");
        }
        if (challenge < 20 || challenge > 4000) {
            throw new BusinessException("挑战阈值须在 20～4000 之间");
        }
        if (block < 20 || block > 5000) {
            throw new BusinessException("临时封禁阈值须在 20～5000 之间");
        }
        if (ban < 40 || ban > 10000) {
            throw new BusinessException("最高档封禁阈值须在 40～10000 之间");
        }
        if (!(notice < warn && warn < challenge && challenge < block && block < ban)) {
            throw new BusinessException("风控阈值必须严格递增：关注 < 警告 < 挑战 < 临时封禁 < 最高档封禁");
        }
        int windowMinutes = json.getInt("riskWindowMinutes", 60);
        if (windowMinutes < 5 || windowMinutes > 1440) {
            throw new BusinessException("风险分滑动窗口须在 5～1440 分钟之间");
        }
        int blockSeconds = json.getInt("riskBlockSeconds", 3600);
        if (blockSeconds < 60 || blockSeconds > 604800) {
            throw new BusinessException("临时封禁时长须在 60～604800 秒之间");
        }
        int banSeconds = json.getInt("riskBanSeconds", 86400);
        if (banSeconds < 60 || banSeconds > 2592000) {
            throw new BusinessException("最高档封禁时长须在 60～2592000 秒之间");
        }
        if (banSeconds < blockSeconds) {
            throw new BusinessException("最高档封禁时长不能短于临时封禁时长");
        }
        String webhook = json.getStr("riskAlertWebhook", "");
        if (StrUtil.isNotBlank(webhook)) {
            try {
                // 含 SSRF 防护：禁止回环、私网、链路本地（云元数据）地址，并校验 DNS 解析后的实际 IP
                webhookValidatorPort.validate(webhook);
            } catch (IllegalArgumentException e) {
                throw new BusinessException(e.getMessage());
            }
        }
        int honeyDelta = json.getInt("honeypotRiskDelta", 80);
        if (honeyDelta < 20 || honeyDelta > 500) {
            throw new BusinessException("蜜罐风险分须在 20～500 之间");
        }
        int honeyBlock = json.getInt("honeypotBlockSeconds", 86400);
        if (honeyBlock < 60 || honeyBlock > 604800) {
            throw new BusinessException("蜜罐封禁时长须在 60～604800 秒之间");
        }
        int honeyTarpit = json.getInt("honeypotTarpitMs", 300);
        if (honeyTarpit < 0 || honeyTarpit > 3000) {
            throw new BusinessException("蜜罐响应延迟须在 0～3000 毫秒之间");
        }
        int pageScanThreshold = json.getInt("riskPageScanThreshold", 8);
        if (pageScanThreshold < 3 || pageScanThreshold > 200) {
            throw new BusinessException("翻页遍历阈值须在 3～200 之间");
        }
        int exportThreshold = json.getInt("riskExportThreshold", 5);
        if (exportThreshold < 2 || exportThreshold > 100) {
            throw new BusinessException("批量导出阈值须在 2～100 之间");
        }
        int pathScanThreshold = json.getInt("riskPathScanThreshold", 15);
        if (pathScanThreshold < 5 || pathScanThreshold > 200) {
            throw new BusinessException("404 路径扫描阈值须在 5～200 之间");
        }
        String ipWhitelist = json.getStr("riskIpWhitelist", "");
        if (StrUtil.isNotBlank(ipWhitelist)) {
            String[] rules = ipWhitelist.split("[,;\\r\\n]+");
            int validCount = 0;
            for (String rule : rules) {
                String clean = rule.trim();
                if (clean.isEmpty()) {
                    continue;
                }
                if (++validCount > 100) {
                    throw new BusinessException("风控 IP 白名单最多配置 100 条规则");
                }
                if (!ClientIpUtils.isValidIpOrCidr(clean)) {
                    throw new BusinessException("风控 IP 白名单包含非法 IP 或 CIDR 规则：" + clean);
                }
            }
        }
        String customUa = json.getStr("riskCustomUaKeywords", "");
        if (StrUtil.isNotBlank(customUa)) {
            String[] keywords = customUa.split("[,;\\r\\n]+");
            int validCount = 0;
            for (String keyword : keywords) {
                String clean = keyword.trim();
                if (clean.isEmpty()) {
                    continue;
                }
                if (++validCount > 100) {
                    throw new BusinessException("自定义拦截 UA 关键字最多配置 100 条");
                }
                if (clean.length() < 2 || clean.length() > 64) {
                    throw new BusinessException("自定义拦截 UA 关键字长度须在 2～64 字符之间：" + clean);
                }
            }
        }
    }

    private void validateAiConfig(JSONObject json) {
        validateTokenQuota(json.getLong("tokensPerUserDaily", 100000L), "每用户每日 token 配额");
        JSONArray quotas = json.getJSONArray("roleTokenQuotas");
        if (quotas == null) {
            return;
        }
        if (quotas.size() > 50) {
            throw new BusinessException("角色配额最多配置 50 条");
        }
        Set<Long> seenRoleIds = new HashSet<>();
        for (int i = 0; i < quotas.size(); i++) {
            JSONObject item = quotas.getJSONObject(i);
            if (item == null) {
                throw new BusinessException("角色配额格式非法");
            }
            Long roleId = item.getLong("roleId");
            if (roleId == null || roleId <= 0) {
                throw new BusinessException("角色配额存在非法的角色");
            }
            if (!seenRoleIds.add(roleId)) {
                throw new BusinessException("角色配额存在重复配置的角色");
            }
            validateTokenQuota(item.getLong("tokensDaily", 0L), "角色配额");
        }
    }

    private void validateTokenQuota(long n, String label) {
        if (n < 0 || n > 10_000_000L) {
            throw new BusinessException(label + "须在 0～10,000,000 之间（0 表示不限制）");
        }
    }

    private void validateDailyLimit(int n, String label) {
        if (n < 0 || n > 500) {
            throw new BusinessException(label + "上限须在 0～500 之间（0 表示不限制）");
        }
    }

    private void validateRate(int n, String label) {
        if (n < 0 || n > 200) {
            throw new BusinessException(label + "每分钟限流须在 0～200 之间（0 表示不限制）");
        }
    }

    private void validateRateWithMax(int n, String label, int max) {
        if (n < 0 || n > max) {
            throw new BusinessException(label + "每分钟限流须在 0～" + max + " 之间（0 表示不限制）");
        }
    }

    private void validateLoginConfig(JSONObject json) {
        boolean captchaEnabled = json.getBool("captchaEnabled", true);
        if (captchaEnabled) {
            String type = json.getStr("captchaType", SystemConfigHelper.CAPTCHA_TYPE_IMAGE);
            if (SystemConfigHelper.CAPTCHA_TYPE_SMS.equals(type)) {
                throw new BusinessException("短信登录请使用「短信验证码登录」开关，验证码类型仅支持 image 或 slider");
            }
            if (StrUtil.isBlank(type) || !LOGIN_CAPTCHA_TYPES.contains(type)) {
                throw new BusinessException("验证码类型仅支持 image 或 slider");
            }
        }
        boolean smsLoginEnabled = json.getBool("smsLoginEnabled", false);
        if (smsLoginEnabled && !systemConfigHelper.isSmsEnabled()) {
            throw new BusinessException("启用短信验证码登录须先在短信配置中开启短信功能");
        }
        boolean smsLoginSliderCaptchaEnabled = json.getBool("smsLoginSliderCaptchaEnabled", false);
        if (smsLoginSliderCaptchaEnabled && !smsLoginEnabled) {
            throw new BusinessException("启用短信发送前滑块验证须先开启短信验证码登录");
        }
        int maxRetry = json.getInt("maxRetryCount", 5);
        if (maxRetry < 1 || maxRetry > 20) {
            throw new BusinessException("账号最大重试次数须在 1～20 之间");
        }
        int maxRetryIp = json.getInt("maxRetryCountIp", 20);
        if (maxRetryIp < 1 || maxRetryIp > 50) {
            throw new BusinessException("IP 最大重试次数须在 1～50 之间");
        }
        int lockTime = json.getInt("lockTime", 10);
        if (lockTime < 1 || lockTime > 120) {
            throw new BusinessException("锁定时长须在 1～120 分钟之间");
        }
    }

    private void validateRegisterConfig(JSONObject json) {
        boolean captchaEnabled = json.getBool("captchaEnabled", true);
        if (captchaEnabled) {
            String type = json.getStr("captchaType", SystemConfigHelper.CAPTCHA_TYPE_IMAGE);
            if (StrUtil.isBlank(type) || !REGISTER_CAPTCHA_TYPES.contains(type)) {
                throw new BusinessException("注册验证码类型仅支持 image 或 slider");
            }
        }
        if (json.containsKey("defaultRoleCode")) {
            String code = json.getStr("defaultRoleCode");
            if (StrUtil.isBlank(code)) {
                throw new BusinessException("默认角色编码不能为空");
            }
        }
        int minLen = json.getInt("minPasswordLength", 6);
        if (minLen < 6 || minLen > 32) {
            throw new BusinessException("密码最小长度须在 6～32 之间");
        }
    }

    private void validateSmsConfig(JSONObject json) {
        String provider = json.getStr("provider", "aliyunAuth");
        if ("aliyun".equals(provider)) {
            json.set("provider", "aliyunAuth");
            provider = "aliyunAuth";
        }
        if (StrUtil.isBlank(provider) || (!"aliyunAuth".equals(provider) && !"tencent".equals(provider))) {
            throw new BusinessException("短信服务商仅支持 aliyunAuth 或 tencent");
        }
    }

    /** 校验第三方配置中的 Tavily 与自定义联网搜索引擎参数合法性及 SSRF 安全边界。 */
    private void validateThirdPartyConfig(JSONObject json) {
        JSONObject tavily = json.getJSONObject("tavily");
        if (tavily != null && tavily.containsKey("maxResults")) {
            int maxResults = tavily.getInt("maxResults", 5);
            if (maxResults < 1 || maxResults > 10) {
                throw new BusinessException("Tavily 返回条数须在 1～10 之间");
            }
        }
        JSONObject webSearch = json.getJSONObject("webSearch");
        if (webSearch == null) {
            return;
        }
        JSONArray customProviders = webSearch.getJSONArray("customProviders");
        if (customProviders == null) {
            return;
        }
        if (customProviders.size() > 20) {
            throw new BusinessException("自定义联网搜索引擎最多配置 20 个");
        }
        for (int i = 0; i < customProviders.size(); i++) {
            JSONObject item = customProviders.getJSONObject(i);
            if (item == null) {
                throw new BusinessException("自定义联网搜索引擎配置项格式非法");
            }
            if (StrUtil.isBlank(item.getStr("name"))) {
                throw new BusinessException("自定义联网搜索引擎名称不能为空");
            }
            String endpointUrl = item.getStr("endpointUrl");
            if (StrUtil.isNotBlank(endpointUrl)) {
                try {
                    webhookValidatorPort.validateAllowingProxyDns(endpointUrl);
                } catch (IllegalArgumentException e) {
                    String msg = e.getMessage() != null ? e.getMessage().replace("告警 webhook", "接口地址") : "接口地址非法";
                    throw new BusinessException("引擎「" + item.getStr("name") + "」" + msg);
                }
            } else if (Boolean.TRUE.equals(item.getBool("enabled"))) {
                throw new BusinessException("启用的自定义搜索引擎「" + item.getStr("name") + "」接口地址不能为空");
            }
            String extraBodyJson = item.getStr("extraBodyJson");
            if (StrUtil.isNotBlank(extraBodyJson)) {
                try {
                    String trimmed = extraBodyJson.trim();
                    if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
                        throw new IllegalArgumentException("not object");
                    }
                    JSONUtil.parseObj(trimmed);
                } catch (Exception ex) {
                    throw new BusinessException("引擎「" + item.getStr("name") + "」扩展请求体必须是合法的 JSON 对象");
                }
            }
            int timeoutMs = item.getInt("timeoutMs", 15000);
            if (timeoutMs < 1000 || timeoutMs > 30000) {
                throw new BusinessException("引擎「" + item.getStr("name") + "」超时时间须在 1000～30000 毫秒之间");
            }
        }
    }
}
