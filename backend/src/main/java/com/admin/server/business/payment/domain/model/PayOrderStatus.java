package com.admin.server.business.payment.domain.model;

/**
 * 支付订单状态枚举。
 */
public enum PayOrderStatus {

    PENDING("PENDING", "待支付"),
    PAID("PAID", "已支付"),
    REFUNDING("REFUNDING", "退款中"),
    PARTIAL_REFUNDED("PARTIAL_REFUNDED", "部分退款"),
    REFUNDED("REFUNDED", "已退款"),
    CLOSED("CLOSED", "已关闭");

    private final String code;
    private final String label;

    PayOrderStatus(String code, String label) {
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
     * 当前状态是否允许发起原路退款。
     */
    public boolean allowsRefund() {
        return this == PAID || this == PARTIAL_REFUNDED;
    }

    public static PayOrderStatus fromCode(String code) {
        if (code == null) {
            return null;
        }
        for (PayOrderStatus item : values()) {
            if (item.code.equalsIgnoreCase(code.trim())) {
                return item;
            }
        }
        return null;
    }
}
