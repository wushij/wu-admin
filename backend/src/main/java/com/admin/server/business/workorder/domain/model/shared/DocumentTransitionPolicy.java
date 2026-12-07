package com.admin.server.business.workorder.domain.model.shared;

import com.admin.server.shared.domain.exception.DomainException;

import java.util.Map;
import java.util.Set;

/**
 * 单据状态转移表基类。
 *
 * <p>子类只需提供「当前状态 → 允许的目标状态」映射，本类负责：
 * <ul>
 *   <li>同状态视为幂等合法；</li>
 *   <li>非法流转抛出带中文状态名的 {@link DomainException}；</li>
 *   <li>向前端暴露 {@code allowedTargets} 用于渲染可用操作。</li>
 * </ul>
 *
 * <p>把转移表显式声明，避免 if 分支散落在 Service 里导致「任意状态互转」的漏洞。</p>
 */
public abstract class DocumentTransitionPolicy<S extends DocumentStatus> {

    /** 转移表：key 为当前状态，value 为允许的目标状态集合 */
    protected abstract Map<S, Set<S>> transitions();

    /**
     * 是否允许从 {@code from} 流转到 {@code to}。同状态视为幂等合法。
     */
    public boolean canTransit(S from, S to) {
        if (from == null || to == null) {
            return false;
        }
        if (from == to) {
            return true;
        }
        return transitions().getOrDefault(from, Set.of()).contains(to);
    }

    /**
     * 校验流转合法性，非法时抛出 400。
     */
    public void assertCanTransit(S from, S to) {
        if (from == null) {
            throw new DomainException(400, "当前状态为空，无法流转");
        }
        if (to == null) {
            throw new DomainException(400, "目标状态不能为空");
        }
        if (from == to) {
            return;
        }
        if (!canTransit(from, to)) {
            throw new DomainException(400, "不允许从「" + from.label() + "」流转到「" + to.label() + "」");
        }
    }

    /**
     * 允许的目标状态，供前端渲染操作按钮。
     */
    public Set<S> allowedTargets(S from) {
        if (from == null) {
            return Set.of();
        }
        return transitions().getOrDefault(from, Set.of());
    }
}
