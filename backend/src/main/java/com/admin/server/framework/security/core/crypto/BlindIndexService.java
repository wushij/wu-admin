package com.admin.server.framework.security.core.crypto;

import cn.hutool.core.util.StrUtil;
import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.util.Sm3HmacUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 国密 SM3-HMAC 盲索引服务。
 *
 * <p><b>解决的问题：</b>手机号、邮箱一旦用 SM4-GCM 随机化加密落库，
 * 每次加密的 IV 都不同，同样的手机号会得到不同密文，因此无法再用
 * {@code WHERE mobile = ?} 做精确检索——而登录、绑手机去重、找回密码
 * 这些场景全都依赖精确匹配。</p>
 *
 * <p><b>盲索引的做法：</b>额外存一列 {@code mobile_hash}，值为
 * {@code HMAC-SM3(盲索引密钥, 归一化明文)}。该哈希是确定性的（同一输入必得同一输出）
 * 且不可逆（没有密钥无法从哈希反推手机号），因此既能走索引精确查询，
 * 又不会泄露明文。</p>
 *
 * <p><b>轮换支持：</b>密钥轮换过渡期内，旧哈希仍存在于历史数据中，
 * 因此查询时同时生成「当前密钥哈希」与「历史密钥哈希」做 {@code IN} 匹配，
 * 待回填完成后再下线旧密钥。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BlindIndexService {

    private final SecurityCryptoProperties securityCryptoProperties;

    /**
     * 生成当前主密钥对应的盲索引值。
     *
     * @param plainText 原始敏感明文（如手机号、邮箱）
     * @return 64 位十六进制哈希；输入为空时返回 null
     */
    public String generate(String plainText) {
        if (StrUtil.isBlank(plainText)) {
            return null;
        }
        String normalized = normalize(plainText);
        if (normalized.isEmpty()) {
            return null;
        }
        return Sm3HmacUtil.hmacHex(securityCryptoProperties.resolveSearchIndexKey(), normalized);
    }

    /**
     * 生成历史旧密钥对应的盲索引列表（轮换过渡期使用）。
     *
     * @param plainText 原始敏感明文
     * @return 历史密钥哈希列表；未配置历史密钥时返回空列表
     */
    public List<String> generateLegacy(String plainText) {
        if (StrUtil.isBlank(plainText)) {
            return List.of();
        }
        List<String> previousKeys = securityCryptoProperties.resolveSearchIndexPreviousKeys();
        if (previousKeys.isEmpty()) {
            return List.of();
        }
        String normalized = normalize(plainText);
        if (normalized.isEmpty()) {
            return List.of();
        }
        Set<String> hashes = new LinkedHashSet<>();
        for (String key : previousKeys) {
            hashes.add(Sm3HmacUtil.hmacHex(key, normalized));
        }
        return new ArrayList<>(hashes);
    }

    /**
     * 生成全部候选盲索引（当前主密钥在前，历史密钥在后）。
     *
     * <p>查询时用 {@code IN (候选...)} 即可同时命中新旧哈希，
     * 使密钥轮换期间不出现「老用户查不到」的空窗。</p>
     *
     * @param plainText 原始敏感明文
     * @return 候选哈希列表；输入为空时返回空列表
     */
    public List<String> generateCandidates(String plainText) {
        String primary = generate(plainText);
        if (primary == null) {
            return List.of();
        }
        Set<String> all = new LinkedHashSet<>();
        all.add(primary);
        all.addAll(generateLegacy(plainText));
        return new ArrayList<>(all);
    }

    /**
     * 判断明文是否与目标盲索引匹配（含轮换期历史密钥）。
     *
     * @param plainText  明文
     * @param blindIndex 待比对的盲索引
     * @return 匹配返回 true
     */
    public boolean matches(String plainText, String blindIndex) {
        if (StrUtil.isBlank(plainText) || StrUtil.isBlank(blindIndex)) {
            return false;
        }
        String target = blindIndex.trim().toLowerCase(Locale.ROOT);
        String primary = generate(plainText);
        if (primary != null && Sm3HmacUtil.constantTimeEqualsHex(primary, target)) {
            return true;
        }
        for (String legacy : generateLegacy(plainText)) {
            if (Sm3HmacUtil.constantTimeEqualsHex(legacy, target)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 归一化敏感明文，保证「同一手机号的不同书写形式」得到同一哈希。
     *
     * <p>手机号去掉空格、短横线与括号；邮箱统一小写并去空格。
     * 归一化规则一旦变更，存量哈希全部失效，因此必须谨慎演进。</p>
     */
    private String normalize(String raw) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        // 邮箱：统一小写
        if (trimmed.contains("@")) {
            return trimmed.toLowerCase(Locale.ROOT);
        }
        // 手机号：仅保留数字与前导 + 号
        String digits = trimmed.replaceAll("[\\s\\-()]", "");
        if (digits.startsWith("+86")) {
            digits = digits.substring(3);
        }
        return digits;
    }
}
