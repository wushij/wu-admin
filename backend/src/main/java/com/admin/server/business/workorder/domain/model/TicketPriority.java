package com.admin.server.business.workorder.domain.model;

/**
 * 工单优先级。
 */
public enum TicketPriority {

    LOW("低", 1),
    MEDIUM("中", 2),
    HIGH("高", 3),
    URGENT("紧急", 4);

    private final String label;
    private final int weight;

    TicketPriority(String label, int weight) {
        this.label = label;
        this.weight = weight;
    }

    public String label() {
        return label;
    }

    public int weight() {
        return weight;
    }

    /**
     * 解析优先级，空值或非法值回退到 {@link #MEDIUM}（与旧接口默认值保持一致）。
     */
    public static TicketPriority parseOrDefault(String value) {
        if (value != null) {
            for (TicketPriority priority : values()) {
                if (priority.name().equals(value)) {
                    return priority;
                }
            }
        }
        return MEDIUM;
    }
}
