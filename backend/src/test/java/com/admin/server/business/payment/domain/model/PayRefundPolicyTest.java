package com.admin.server.business.payment.domain.model;

import com.admin.server.shared.domain.exception.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("PayRefundPolicy 退款领域规则测试")
class PayRefundPolicyTest {

    @Test
    @DisplayName("已支付全额退款与部分退款校验通过")
    void validate_acceptsFullAndPartialRefund() {
        assertEquals(100L, PayRefundPolicy.validateAndResolveRefundCents("PAID", "wechat", 100L, 0L, null));
        assertEquals(40L, PayRefundPolicy.validateAndResolveRefundCents("PAID", "alipay", 100L, 0L, 40L));
        assertEquals(60L, PayRefundPolicy.validateAndResolveRefundCents("PARTIAL_REFUNDED", "alipay", 100L, 40L, null));
    }

    @Test
    @DisplayName("超额退款、非正数退款均拒绝")
    void validate_rejectsOverRefundOrNonPositive() {
        assertThrows(DomainException.class,
                () -> PayRefundPolicy.validateAndResolveRefundCents("PAID", "wechat", 100L, 0L, 101L));
        assertThrows(DomainException.class,
                () -> PayRefundPolicy.validateAndResolveRefundCents("PARTIAL_REFUNDED", "wechat", 100L, 60L, 50L));
        assertThrows(DomainException.class,
                () -> PayRefundPolicy.validateAndResolveRefundCents("PAID", "wechat", 100L, 0L, 0L));
    }

    @Test
    @DisplayName("待支付、退款中、已全额退款或不支持渠道禁止发起退款")
    void validate_rejectsInvalidStateOrChannel() {
        DomainException pendingEx = assertThrows(DomainException.class,
                () -> PayRefundPolicy.validateAndResolveRefundCents("PENDING", "wechat", 100L, 0L, 100L));
        assertEquals(400, pendingEx.getCode());

        DomainException refundingEx = assertThrows(DomainException.class,
                () -> PayRefundPolicy.validateAndResolveRefundCents("REFUNDING", "wechat", 100L, 0L, 100L));
        assertEquals(409, refundingEx.getCode());

        assertThrows(DomainException.class,
                () -> PayRefundPolicy.validateAndResolveRefundCents("REFUNDED", "alipay", 100L, 100L, 1L));
        assertThrows(DomainException.class,
                () -> PayRefundPolicy.validateAndResolveRefundCents("PAID", "mock", 100L, 0L, 100L));
    }

    @Test
    @DisplayName("退款原因规范化与网关 80 字符截断")
    void reasonNormalizationAndTruncation() {
        assertEquals("后台管理员发起原路退款", PayRefundPolicy.normalizeReason("   "));
        assertThrows(DomainException.class, () -> PayRefundPolicy.normalizeReason("太"));
        String longReason = "原因".repeat(60);
        assertEquals(80, PayRefundPolicy.truncateGatewayReason(longReason).length());
    }
}
