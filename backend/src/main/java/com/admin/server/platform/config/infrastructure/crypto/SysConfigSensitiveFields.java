package com.admin.server.platform.config.infrastructure.crypto;

import com.admin.server.platform.config.application.SystemConfigHelper;

import java.util.List;
import java.util.Map;

/**
 * 系统配置分组中的敏感字段单一事实源。
 *
 * <p>供脱敏展示（{@code SysConfigGroupController}）与落库/缓存字段级加密
 * （{@code SysConfigSecretCrypto}）共同引用，避免两份清单各自维护导致漏加密或漏脱敏。</p>
 */
public final class SysConfigSensitiveFields {

    /**
     * 各配置分组需要加密与脱敏的密钥字段路径（支持点号嵌套路径）。
     */
    public static final Map<String, List<String>> SENSITIVE_FIELDS = Map.of(
            SystemConfigHelper.GROUP_FILE, List.of(
                    "minioSecretKey", "minioAccessKey", "cosSecretKey", "cosSecretId",
                    "ossAccessKeySecret", "ossAccessKeyId",
                    "accessKey", "secretKey", "accessKeyId", "accessKeySecret"),
            SystemConfigHelper.GROUP_SMS, List.of(
                    "accessKeySecret"),
            SystemConfigHelper.GROUP_PAYMENT, List.of(
                    "wechatPay.apiV3Key", "wechatPay.privateKey",
                    "alipay.privateKey"),
            SystemConfigHelper.GROUP_EMAIL, List.of(
                    "password"),
            SystemConfigHelper.GROUP_THIRD_PARTY, List.of(
                    "wechat.appSecret", "alipay.privateKey",
                    "github.clientSecret", "google.clientSecret",
                    "tavily.apiKey"),
            SystemConfigHelper.GROUP_SECURITY, List.of(
                    "sm4SecretKey", "sm3SignKey", "sm2PrivateKey")
    );

    private SysConfigSensitiveFields() {
    }

    /** 获取指定分组的敏感字段路径列表（无敏感字段返回空列表） */
    public static List<String> fieldsOf(String groupCode) {
        if (groupCode == null) {
            return List.of();
        }
        return SENSITIVE_FIELDS.getOrDefault(groupCode, List.of());
    }
}
