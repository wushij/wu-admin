/**
 * 共享内核（shared）。
 *
 * <p>只承载被 platform 与 business 共同依赖的通用抽象：聚合根、值对象、
 * 领域事件契约、领域异常与应用层断言。严禁放入具体业务事件或业务规则，
 * 也严禁反向依赖 {@code platform}、{@code business}、{@code framework}、
 * {@code common}，以保持共享内核的通用性与无环依赖。</p>
 */
package com.admin.server.shared;
