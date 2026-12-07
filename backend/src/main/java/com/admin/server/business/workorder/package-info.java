/**
 * 工单与审批业务样板（满血 DDD）。
 *
 * <p>聚合根 {@code Ticket}/{@code ApprovalForm} 承载状态机与业务不变量；
 * 平台底座通过 {@code api/WorkorderFacade} 与消费方 Port 访问，不接触本包内部实现。</p>
 */
package com.admin.server.business.workorder;
