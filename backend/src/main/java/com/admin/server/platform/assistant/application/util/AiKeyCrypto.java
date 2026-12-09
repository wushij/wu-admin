package com.admin.server.platform.assistant.application.util;
import lombok.RequiredArgsConstructor;

import cn.hutool.core.util.HexUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.Mode;
import cn.hutool.crypto.Padding;
import cn.hutool.crypto.symmetric.SM4;
import com.admin.server.common.exception.BusinessException;
import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.util.Sm4GcmUtil;
import com.admin.server.platform.config.api.AssistantConfigPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * AI 模块 API Key 加解密组件
 * <p>
 * 新写入的数据用 AI 模块<b>专用密钥</b>做 SM4-GCM 认证加密（12 字节随机 IV + 16 字节 GMAC Tag），
 * 密文带 {@code sm4-gcm-v2:} 前缀。专用密钥来自部署环境
 * （{@code app.security.crypto.ai-model-key}，生产由环境变量 {@code WU_SECURITY_AI_MODEL_KEY} 注入），
 * 与传输加密、数据库字段加密、文件落盘加密所用的密钥互不复用。
 * </p>
 * <p>
 * <b>保存失败而不是降级：</b>此前加密密钥取自系统配置的 sm4SecretKey，而该字段没有任何写入入口，
 * 于是默认走 {@code plain:} 明文落库，加密异常时同样回落明文，
 * 与「密钥经国密 SM4-GCM 加密」的承诺不符。现在未配置专用密钥或加密失败一律拒绝保存。
 * </p>
 * <p>
 * 历史数据只保留读取兼容，按前缀选择密钥：
 * <ul>
 *   <li>{@code sm4-gcm:}：由 sm4SecretKey 加密的存量密文；</li>
 *   <li>{@code sm4:}：更早的 SM4-CBC 密文；</li>
 *   <li>{@code plain:} 与无前缀：历史明文，原样返回。</li>
 * </ul>
 * 存量明文不会自动迁移：管理员在后台重新保存一次该模型的 API Key 后才会变成密文。
 * </p>
 */
@Component
@RequiredArgsConstructor
public class AiKeyCrypto {

    private static final Logger log = LoggerFactory.getLogger(AiKeyCrypto.class);

    /** 专用密钥加密的密文前缀（当前写入格式） */
    private static final String PREFIX_SM4_GCM_V2 = "sm4-gcm-v2:";
    /** 存量：由 sm4SecretKey 加密的 SM4-GCM 密文，仅读取 */
    private static final String PREFIX_SM4_GCM = "sm4-gcm:";
    /** 存量：SM4-CBC 密文，仅读取 */
    private static final String PREFIX_SM4 = "sm4:";
    /** 存量：明文，仅读取 */
    private static final String PREFIX_PLAIN = "plain:";

    private final SecurityCryptoProperties securityCryptoProperties;
    /** 仅为解密存量 sm4-gcm: / sm4: 密文而保留，新数据不再依赖 sm4SecretKey */
    private final AssistantConfigPort assistantConfigPort;

    /**
     * 加密明文 API Key 用于入库（专用密钥 + SM4-GCM 认证加密），空串原样返回。
     *
     * @param plainKey 明文 API Key
     * @return 带 {@code sm4-gcm-v2:} 前缀的密文
     * @throws BusinessException     未配置专用加密密钥
     * @throws IllegalStateException 加密过程失败
     */
    public String encrypt(String plainKey) {
        if (StrUtil.isBlank(plainKey)) {
            return "";
        }
        String sm4Key = securityCryptoProperties.resolveAiModelKey16();
        if (sm4Key == null) {
            // 无密钥时宁可拒绝保存，也不能悄悄把明文写进数据库
            throw new BusinessException("未配置 AI 模型密钥的加密密钥，无法保存 API Key："
                    + "请在部署环境注入 WU_SECURITY_AI_MODEL_KEY 后重试");
        }
        try {
            return PREFIX_SM4_GCM_V2 + Sm4GcmUtil.encryptToBase64(Sm4GcmUtil.resolveKeyBytes(sm4Key), plainKey);
        } catch (Exception e) {
            // 加密失败同样不得回落明文，否则「以为加密了」比直接报错更危险
            log.error("AI API Key SM4-GCM 加密失败，已拒绝保存: {}", e.getMessage());
            throw new IllegalStateException("AI 模型 API Key 加密失败，已拒绝保存", e);
        }
    }

    /**
     * 解密库中密文，返回明文 API Key；解密失败返回空串。
     *
     * <p>按前缀选择密钥：新格式用专用密钥，存量格式用 sm4SecretKey。</p>
     *
     * @param storedKey 库中存储值
     * @return 明文 API Key；无法解密返回空串
     */
    public String decrypt(String storedKey) {
        if (StrUtil.isBlank(storedKey)) {
            return "";
        }
        if (storedKey.startsWith(PREFIX_PLAIN)) {
            return storedKey.substring(PREFIX_PLAIN.length());
        }

        boolean isV2Cipher = storedKey.startsWith(PREFIX_SM4_GCM_V2);
        boolean isGcmCipher = storedKey.startsWith(PREFIX_SM4_GCM);
        boolean isCbcCipher = !isV2Cipher && !isGcmCipher && storedKey.startsWith(PREFIX_SM4);
        if (!isV2Cipher && !isGcmCipher && !isCbcCipher) {
            // 历史无前缀明文：不依赖任何密钥，避免未配置密钥时把可用 Key 读成空串
            return storedKey;
        }

        String sm4Key = isV2Cipher
                ? securityCryptoProperties.resolveAiModelKey16()
                : assistantConfigPort.getSm4SecretKey();
        if (StrUtil.isBlank(sm4Key)) {
            log.error("AI API Key 解密失败：{} 密文对应的密钥未配置",
                    isV2Cipher ? "专用加密密钥（WU_SECURITY_AI_MODEL_KEY）" : "sm4SecretKey");
            return "";
        }
        byte[] keyBytes = Sm4GcmUtil.resolveKeyBytes(sm4Key);

        // 认证失败直接返回空串，绝不降级为其他模式
        if (isV2Cipher || isGcmCipher) {
            String prefix = isV2Cipher ? PREFIX_SM4_GCM_V2 : PREFIX_SM4_GCM;
            try {
                return Sm4GcmUtil.decryptFromBase64(keyBytes, storedKey.substring(prefix.length()));
            } catch (Exception e) {
                log.error("AI API Key SM4-GCM 认证解密失败（前缀 {}）: {}", prefix, e.getMessage());
                return "";
            }
        }

        // 历史数据 SM4-CBC 格式 (sm4: 前缀) 只读兼容
        String cipherText = storedKey.substring(PREFIX_SM4.length());
        if (cipherText.length() <= 32) {
            log.error("AI API Key 解密失败：CBC 密文格式非法");
            return "";
        }
        try {
            byte[] ivBytes = HexUtil.decodeHex(cipherText.substring(0, 32));
            SM4 sm4 = new SM4(Mode.CBC, Padding.PKCS5Padding, keyBytes, ivBytes);
            return sm4.decryptStr(cipherText.substring(32));
        } catch (Exception e) {
            log.error("AI API Key SM4-CBC 解密失败: {}", e.getMessage());
            return "";
        }
    }
}
