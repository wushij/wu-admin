package com.admin.server.business.payment.domain.model;

/**
 * 支付渠道类型枚举。
 */
public enum PayChannelType {

    WECHAT("wechat", "微信支付"),
    ALIPAY("alipay", "支付宝");

    private final String code;
    private final String label;

    PayChannelType(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static PayChannelType fromCode(String code) {
        if (code == null) {
            return null;
        }
        String normalized = code.trim().toLowerCase();
        for (PayChannelType type : values()) {
            if (type.code.equals(normalized)) {
                return type;
            }
        }
        return null;
    }
}
