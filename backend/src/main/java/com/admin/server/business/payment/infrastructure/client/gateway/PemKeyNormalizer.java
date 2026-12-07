package com.admin.server.business.payment.infrastructure.client.gateway;

/**
 * PEM 密钥格式归一化工具：兼容「裸 Base64」与「带 BEGIN/END 头尾的 PEM」两种后台输入习惯。
 */
public final class PemKeyNormalizer {

    private PemKeyNormalizer() {
    }

    /**
     * 确保返回带 PEM 头尾的格式（供微信支付 SDK 使用）。
     */
    public static String ensurePem(String raw, String pemType) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        if (trimmed.contains("-----BEGIN")) {
            return trimmed.replace("\\n", "\n").replace("\r\n", "\n");
        }
        String clean = trimmed.replaceAll("\\s+", "");
        StringBuilder sb = new StringBuilder();
        sb.append("-----BEGIN ").append(pemType).append("-----\n");
        for (int i = 0; i < clean.length(); i += 64) {
            int end = Math.min(i + 64, clean.length());
            sb.append(clean, i, end).append('\n');
        }
        sb.append("-----END ").append(pemType).append("-----\n");
        return sb.toString();
    }

    /**
     * 剥离 PEM 头尾与空白字符，返回纯 Base64 字符串（供支付宝 SDK 使用）。
     */
    public static String stripPemHeaders(String raw) {
        if (raw == null) {
            return "";
        }
        String normalized = raw.replace("\\n", "\n");
        String[] lines = normalized.split("\\r?\\n");
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("-----BEGIN") || trimmed.startsWith("-----END")) {
                continue;
            }
            sb.append(trimmed);
        }
        return sb.toString().replaceAll("\\s+", "");
    }
}
