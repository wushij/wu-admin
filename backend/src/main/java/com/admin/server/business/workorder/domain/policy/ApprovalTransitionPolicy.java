package com.admin.server.business.workorder.domain.policy;

import com.admin.server.business.workorder.domain.model.ApprovalStatus;
import com.admin.server.business.workorder.domain.model.shared.DocumentTransitionPolicy;

import java.util.Map;
import java.util.Set;

/**
 * 审批单状态转移表。
 *
 * <pre>
 * SUBMITTED → APPROVED / REJECTED
 * APPROVED  → ARCHIVED
 * REJECTED  → ARCHIVED
 * </pre>
 */
public class ApprovalTransitionPolicy extends DocumentTransitionPolicy<ApprovalStatus> {

    public static final ApprovalTransitionPolicy INSTANCE = new ApprovalTransitionPolicy();

    private static final Map<ApprovalStatus, Set<ApprovalStatus>> TABLE = Map.of(
            ApprovalStatus.SUBMITTED, Set.of(ApprovalStatus.APPROVED, ApprovalStatus.REJECTED),
            ApprovalStatus.APPROVED, Set.of(ApprovalStatus.ARCHIVED),
            ApprovalStatus.REJECTED, Set.of(ApprovalStatus.ARCHIVED),
            ApprovalStatus.ARCHIVED, Set.of()
    );

    @Override
    protected Map<ApprovalStatus, Set<ApprovalStatus>> transitions() {
        return TABLE;
    }
}
