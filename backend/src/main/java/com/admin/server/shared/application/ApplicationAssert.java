package com.admin.server.shared.application;

import com.admin.server.shared.domain.exception.DomainException;

/**
 * 应用层断言工具。
 *
 * <p>用于用例编排过程中的前置条件检查，失败时抛出 {@link DomainException}。
 * 业务规则本身仍应放在聚合根或领域策略中，这里只处理「用例级」的守卫。</p>
 */
public final class ApplicationAssert {

    private ApplicationAssert() {
    }

    public static void notNull(Object value, String message) {
        if (value == null) {
            throw new DomainException(400, message);
        }
    }

    public static void hasText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new DomainException(400, message);
        }
    }

    public static void isTrue(boolean condition, String message) {
        if (!condition) {
            throw new DomainException(400, message);
        }
    }

    public static void isTrue(boolean condition, int code, String message) {
        if (!condition) {
            throw new DomainException(code, message);
        }
    }
}
