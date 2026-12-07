package com.admin.server.shared.application.port;

/**
 * 回收站汇总贡献者 SPI。
 *
 * <p>平台底座负责汇总与展示，但<b>不应该硬编码认识任何业务表</b>。
 * 各业务模块实现本接口，把「自己有多少条已删除记录」贡献上来，
 * 新增业务时底座无需改动 SQL。</p>
 *
 * <p>放在 {@code shared} 而不是 {@code platform/support}：接口需要被
 * {@code business} 实现、被 {@code platform} 消费，只有中立层两边都能依赖。</p>
 */
public interface RecycleSummaryContributor {

    /** 工单 */
    String BIZ_TICKET = "ticket";

    /** 审批单 */
    String BIZ_APPROVAL = "approval";

    /**
     * 业务类型标识，与回收站汇总字段名对应。
     */
    String bizType();

    /**
     * 当前回收站中该业务的记录数。
     */
    long countDeleted();
}
