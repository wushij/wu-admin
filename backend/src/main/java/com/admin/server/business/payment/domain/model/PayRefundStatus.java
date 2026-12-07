package com.admin.server.business.payment.domain.model;

/**
 * 支付退款单状态枚举。
 */
public enum PayRefundStatus {

    PROCESSING("PROCESSING", "退款中"),
    SUCCESS("SUCCESS", "退款成功"),
    FAILED("FAILED", "退款失败"),
    CLOSED("CLOSED", "退款关闭"),
    ABNORMAL("ABNORMAL", "退款异常");

    private final String code;
    private final String label;

    PayRefundStatus(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    /**
     * 是否为仍在通道处理中（可继续轮询/查单收敛）。
     */
    public boolean isInProgress() {
        return this == PROCESSING;
    }

    /**
     * 是否允许重试发起退款（失败或关闭/异常时可重推或核查）。
     */
    public boolean allowsRetry() {
        return this == FAILED;
    }

    public static PayRefundStatus fromCode(String code) {
        if (code == null) {
            return null;
        }
        for (PayRefundStatus item : values()) {
            if (item.code.equalsIgnoreCase(code.trim())) {
                return item;
            }
        }
        return null;
    }
}
