package com.admin.server.business.workorder.domain.policy;

import com.admin.server.business.workorder.domain.model.TicketStatus;
import com.admin.server.business.workorder.domain.model.shared.DocumentTransitionPolicy;

import java.util.Map;
import java.util.Set;

/**
 * 工单状态转移表。
 *
 * <pre>
 * OPEN        → IN_PROGRESS / RESOLVED / CLOSED
 * IN_PROGRESS → OPEN / RESOLVED / CLOSED
 * RESOLVED    → IN_PROGRESS / CLOSED
 * CLOSED      → OPEN（重新打开）
 * </pre>
 *
 * <p>旧实现只校验「目标状态在枚举内」，导致 {@code CLOSED → RESOLVED} 这类逆向流转被放行。</p>
 */
public class TicketTransitionPolicy extends DocumentTransitionPolicy<TicketStatus> {

    public static final TicketTransitionPolicy INSTANCE = new TicketTransitionPolicy();

    private static final Map<TicketStatus, Set<TicketStatus>> TABLE = Map.of(
            TicketStatus.OPEN, Set.of(TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, TicketStatus.CLOSED),
            TicketStatus.IN_PROGRESS, Set.of(TicketStatus.OPEN, TicketStatus.RESOLVED, TicketStatus.CLOSED),
            TicketStatus.RESOLVED, Set.of(TicketStatus.IN_PROGRESS, TicketStatus.CLOSED),
            TicketStatus.CLOSED, Set.of(TicketStatus.OPEN)
    );

    @Override
    protected Map<TicketStatus, Set<TicketStatus>> transitions() {
        return TABLE;
    }
}
