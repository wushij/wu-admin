package com.admin.server.platform.config.infrastructure.crypto;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.util.Sm4GcmUtil;
import com.admin.server.platform.config.application.SystemConfigHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 系统配置分组敏感字段 SM4-GCM 加解密组件。
 *
 * <p>解决 {@code sys_config_group.config_value} 及 Redis 缓存中支付私钥、云存储 AK/SK、
 * 短信/SMTP 密钥明文落盘与缓存泄露风险：</p>
 * <ul>
 *   <li>写入数据库与写入 Redis 缓存前，对 {@link SysConfigSensitiveFields} 及自定义联网搜索
 *       {@code customProviders[].apiKey} 做 SM4-GCM 认证加密，绑定 {@code groupCode + 字段路径}
 *       作为 AAD 防止密文跨字段平移替换，密文统一带 {@code ENC:SM4:} 前缀；</li>
 *   <li>读取业务使用时在内存透明解密；对于升级前存量明文（不带前缀）原样透传，保证平滑升级零迁移；</li>
 *   <li>密文解密失败按 Fail-Closed 返回空串并打错误日志，绝不将原始密文透给下游。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SysConfigSecretCrypto {

    /** 敏感配置字段密文前缀 */
    public static final String CIPHER_PREFIX = "ENC:SM4:";

    private final SecurityCryptoProperties securityCryptoProperties;

    /** 判断字段值是否已为本组件加密格式 */
    public static boolean isEncryptedValue(String value) {
        return value != null && value.startsWith(CIPHER_PREFIX);
    }

    /**
     * 对配置分组 JSON 中的敏感字段执行 SM4-GCM 加密（返回新副本，不修改原对象）。
     *
     * <p>若未配置任何可用主密钥（例如纯单元测试环境），原样返回副本；一旦密钥存在，
     * 加密失败按 Fail-Closed 抛异常，绝不静默退回明文。</p>
     */
    public JSONObject encryptGroupJson(String groupCode, JSONObject plainJson) {
        if (plainJson == null) {
            return new JSONObject();
        }
        JSONObject copy = JSONUtil.parseObj(plainJson.toString());
        if (securityCryptoProperties == null || StrUtil.isBlank(groupCode)) {
            return copy;
        }
        String key16 = securityCryptoProperties.resolveConfigStorageKey16Quietly();
        if (StrUtil.isBlank(key16)) {
            return copy;
        }
        byte[] keyBytes = Sm4GcmUtil.resolveKeyBytes(key16);
        for (String path : SysConfigSensitiveFields.fieldsOf(groupCode)) {
            encryptJsonPath(copy, groupCode, path, keyBytes);
        }
        if (SystemConfigHelper.GROUP_THIRD_PARTY.equals(groupCode)) {
            encryptCustomWebSearchProviders(copy, groupCode, keyBytes);
        }
        return copy;
    }

    /**
     * 对配置分组 JSON 字符串执行敏感字段加密（供缓存写入前兜底加密存量明文）。
     */
    public String encryptGroupJsonString(String groupCode, String rawJson) {
        if (StrUtil.isBlank(rawJson) || !JSONUtil.isTypeJSON(rawJson)) {
            return StrUtil.nullToEmpty(rawJson);
        }
        return encryptGroupJson(groupCode, JSONUtil.parseObj(rawJson)).toString();
    }

    /**
     * 对配置分组 JSON 中的已加密敏感字段执行 SM4-GCM 解密（返回新副本，不修改原对象）。
     * <p>存量无前缀明文自动原样透传；带 {@code ENC:SM4:} 前缀但解密失败时按 Fail-Closed 置为空串。</p>
     */
    public JSONObject decryptGroupJson(String groupCode, JSONObject storedJson) {
        if (storedJson == null) {
            return new JSONObject();
        }
        JSONObject copy = JSONUtil.parseObj(storedJson.toString());
        if (securityCryptoProperties == null || StrUtil.isBlank(groupCode)) {
            return copy;
        }
        List<String> candidateKeys = securityCryptoProperties.resolveConfigStorageDecryptCandidates16();
        for (String path : SysConfigSensitiveFields.fieldsOf(groupCode)) {
            decryptJsonPath(copy, groupCode, path, candidateKeys);
        }
        if (SystemConfigHelper.GROUP_THIRD_PARTY.equals(groupCode)) {
            decryptCustomWebSearchProviders(copy, groupCode, candidateKeys);
        }
        return copy;
    }

    private void encryptJsonPath(JSONObject root, String groupCode, String path, byte[] keyBytes) {
        JSONObject current = root;
        String[] parts = path.split("\\.");
        for (int i = 0; i < parts.length - 1; i++) {
            current = current.getJSONObject(parts[i]);
            if (current == null) {
                return;
            }
        }
        String field = parts[parts.length - 1];
        if (!current.containsKey(field)) {
            return;
        }
        String val = current.getStr(field);
        if (StrUtil.isBlank(val) || isEncryptedValue(val)) {
            return;
        }
        current.set(field, encryptValue(val, keyBytes, buildAad(groupCode, path)));
    }

    private void decryptJsonPath(JSONObject root, String groupCode, String path, List<String> candidateKeys) {
        JSONObject current = root;
        String[] parts = path.split("\\.");
        for (int i = 0; i < parts.length - 1; i++) {
            current = current.getJSONObject(parts[i]);
            if (current == null) {
                return;
            }
        }
        String field = parts[parts.length - 1];
        if (!current.containsKey(field)) {
            return;
        }
        String val = current.getStr(field);
        if (!isEncryptedValue(val)) {
            return;
        }
        current.set(field, decryptValue(val, candidateKeys, buildAad(groupCode, path), groupCode, path));
    }

    private void encryptCustomWebSearchProviders(JSONObject root, String groupCode, byte[] keyBytes) {
        JSONObject webSearch = root.getJSONObject("webSearch");
        if (webSearch == null) {
            return;
        }
        JSONArray providers = webSearch.getJSONArray("customProviders");
        if (providers == null || providers.isEmpty()) {
            return;
        }
        for (int i = 0; i < providers.size(); i++) {
            JSONObject item = providers.getJSONObject(i);
            if (item == null) {
                continue;
            }
            String apiKey = item.getStr("apiKey");
            if (StrUtil.isBlank(apiKey) || isEncryptedValue(apiKey)) {
                continue;
            }
            String aadPath = customProviderAadPath(item.getStr("id"));
            item.set("apiKey", encryptValue(apiKey, keyBytes, buildAad(groupCode, aadPath)));
        }
    }

    private void decryptCustomWebSearchProviders(JSONObject root, String groupCode, List<String> candidateKeys) {
        JSONObject webSearch = root.getJSONObject("webSearch");
        if (webSearch == null) {
            return;
        }
        JSONArray providers = webSearch.getJSONArray("customProviders");
        if (providers == null || providers.isEmpty()) {
            return;
        }
        for (int i = 0; i < providers.size(); i++) {
            JSONObject item = providers.getJSONObject(i);
            if (item == null) {
                continue;
            }
            String apiKey = item.getStr("apiKey");
            if (!isEncryptedValue(apiKey)) {
                continue;
            }
            String aadPath = customProviderAadPath(item.getStr("id"));
            item.set("apiKey", decryptValue(apiKey, candidateKeys, buildAad(groupCode, aadPath), groupCode, aadPath));
        }
    }

    private String customProviderAadPath(String providerId) {
        return "webSearch.customProviders." + StrUtil.nullToEmpty(providerId) + ".apiKey";
    }

    private byte[] buildAad(String groupCode, String path) {
        return ("sys_config:" + groupCode + ":" + path).getBytes(StandardCharsets.UTF_8);
    }

    private String encryptValue(String plainText, byte[] keyBytes, byte[] aad) {
        try {
            return CIPHER_PREFIX + Sm4GcmUtil.encryptToBase64(keyBytes, plainText, aad);
        } catch (Exception e) {
            throw new IllegalStateException("系统配置敏感字段 SM4-GCM 加密失败，已拒绝明文落库", e);
        }
    }

    private String decryptValue(String cipherWithPrefix, List<String> candidateKeys, byte[] aad,
                                String groupCode, String path) {
        if (candidateKeys == null || candidateKeys.isEmpty()) {
            log.error("[国密配置] 无法解密配置敏感字段（未配置可用密钥）: group={}, field={}", groupCode, path);
            return "";
        }
        String cipherBase64 = cipherWithPrefix.substring(CIPHER_PREFIX.length());
        for (String key16 : candidateKeys) {
            try {
                byte[] keyBytes = Sm4GcmUtil.resolveKeyBytes(key16);
                return Sm4GcmUtil.decryptFromBase64(keyBytes, cipherBase64, aad);
            } catch (Exception ignored) {
                // 尝试下一把候选历史密钥
            }
        }
        log.error("[国密配置] 系统配置敏感字段 SM4-GCM 认证解密失败，已按 Fail-Closed 置空: group={}, field={}",
                groupCode, path);
        return "";
    }
}
