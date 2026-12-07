package com.admin.server.business.workorder.domain.model.shared;

/**
 * 单据状态机通用接口。
 *
 * <p>工单与审批单共享「有状态流转的单据」这一机制，状态枚举实现本接口后，
 * 可直接复用 {@link DocumentTransitionPolicy} 的通用校验逻辑。</p>
 */
public interface DocumentStatus {

    /** 状态码（持久化值） */
    String name();

    /** 中文名，用于错误提示 */
    String label();

    /** 是否终态（终态不可再编辑内容） */
    boolean isTerminal();
}
