package com.admin.server.business.payment.domain.model;

import com.admin.server.shared.domain.exception.DomainException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * 金额（分）领域值对象与高精度换算工具。
 *
 * <p>严格基于 {@link BigDecimal} 与 {@code long} 分计算，杜绝二进制浮点精度丢失。</p>
 */
public final class MoneyCents {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final long cents;

    private MoneyCents(long cents) {
        this.cents = cents;
    }

    public static MoneyCents ofCents(long cents) {
        return new MoneyCents(cents);
    }

    public long getCents() {
        return cents;
    }

    /**
     * 将元字符串精确转换为分（四舍五入至分，拒绝超过两位小数或非法格式）。
     */
    public static long yuanToCents(String yuanStr) {
        if (yuanStr == null || yuanStr.isBlank()) {
            throw new DomainException(400, "金额不能为空");
        }
        String trimmed = yuanStr.trim();
        try {
            BigDecimal decimal = new BigDecimal(trimmed);
            BigDecimal scaled = decimal.movePointRight(2);
            if (scaled.stripTrailingZeros().scale() > 0) {
                throw new DomainException(400, "金额最多保留两位小数: " + yuanStr);
            }
            return scaled.longValueExact();
        } catch (DomainException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException(400, "金额格式不合法: " + yuanStr);
        }
    }

    /**
     * 将分格式化为两位小数的元字符串（如 1 -> "0.01"，1050 -> "10.50"）。
     */
    public static String centsToYuan(long cents) {
        return BigDecimal.valueOf(cents)
                .divide(HUNDRED, 2, RoundingMode.HALF_UP)
                .toPlainString();
    }

    /**
     * 解析历史数据中的 amount 字段：
     * 早期微信回调直接存入了分为单位的整数字符串（如 "1"），支付宝存入元（如 "0.01"）。
     */
    public static long parseLegacyAmountCents(String payType, String rawAmount) {
        if (rawAmount == null || rawAmount.isBlank()) {
            return 0L;
        }
        String trimmed = rawAmount.trim();
        if ("wechat".equalsIgnoreCase(payType) && trimmed.matches("^\\d+$")) {
            return Long.parseLong(trimmed);
        }
        try {
            BigDecimal decimal = new BigDecimal(trimmed);
            return decimal.multiply(HUNDRED).setScale(0, RoundingMode.HALF_UP).longValue();
        } catch (Exception e) {
            return 0L;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof MoneyCents that)) return false;
        return cents == that.cents;
    }

    @Override
    public int hashCode() {
        return Objects.hash(cents);
    }

    @Override
    public String toString() {
        return centsToYuan(cents);
    }
}
