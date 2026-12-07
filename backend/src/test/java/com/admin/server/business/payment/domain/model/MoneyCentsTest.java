package com.admin.server.business.payment.domain.model;

import com.admin.server.shared.domain.exception.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("MoneyCents 金额精度测试")
class MoneyCentsTest {

    @Test
    @DisplayName("元字符串精确转分")
    void yuanToCents_parsesValidAmounts() {
        assertEquals(1L, MoneyCents.yuanToCents("0.01"));
        assertEquals(100L, MoneyCents.yuanToCents("1"));
        assertEquals(1050L, MoneyCents.yuanToCents("10.5"));
        assertEquals(1999L, MoneyCents.yuanToCents(" 19.99 "));
    }

    @Test
    @DisplayName("超过两位小数或非法格式抛出 DomainException")
    void yuanToCents_rejectsInvalidScaleOrFormat() {
        assertThrows(DomainException.class, () -> MoneyCents.yuanToCents("0.001"));
        assertThrows(DomainException.class, () -> MoneyCents.yuanToCents(""));
        assertThrows(DomainException.class, () -> MoneyCents.yuanToCents("abc"));
    }

    @Test
    @DisplayName("分格式化为两位小数元字符串")
    void centsToYuan_formatsWithTwoDecimals() {
        assertEquals("0.00", MoneyCents.centsToYuan(0L));
        assertEquals("0.01", MoneyCents.centsToYuan(1L));
        assertEquals("10.50", MoneyCents.centsToYuan(1050L));
    }

    @Test
    @DisplayName("历史 amount 字段兼容解析：微信旧整数按分，支付宝按元")
    void parseLegacyAmountCents_handlesWechatAndAlipay() {
        assertEquals(1L, MoneyCents.parseLegacyAmountCents("wechat", "1"));
        assertEquals(100L, MoneyCents.parseLegacyAmountCents("wechat", "1.00"));
        assertEquals(1L, MoneyCents.parseLegacyAmountCents("alipay", "0.01"));
        assertEquals(100L, MoneyCents.parseLegacyAmountCents("alipay", "1"));
    }
}
