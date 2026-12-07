package com.admin.server.shared.domain.model;

/**
 * 值对象标记接口。
 *
 * <p>值对象没有身份标识，相等性由全部属性决定，且创建后不可变。
 * 使用 record 实现即可天然满足这些约束。</p>
 */
public interface ValueObject {
}
