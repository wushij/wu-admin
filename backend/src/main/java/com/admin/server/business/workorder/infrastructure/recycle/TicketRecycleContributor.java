package com.admin.server.business.workorder.infrastructure.recycle;

import com.admin.server.business.workorder.infrastructure.persistence.mapper.TicketMapper;
import com.admin.server.shared.application.port.RecycleSummaryContributor;
import org.springframework.stereotype.Component;

/**
 * 工单回收站统计贡献者。
 *
 * <p>平台底座不再硬编码 {@code sys_ticket}，由本类把工单的回收站数量贡献上来。</p>
 */
@Component
public class TicketRecycleContributor implements RecycleSummaryContributor {

    private final TicketMapper ticketMapper;

    public TicketRecycleContributor(TicketMapper ticketMapper) {
        this.ticketMapper = ticketMapper;
    }

    @Override
    public String bizType() {
        return BIZ_TICKET;
    }

    @Override
    public long countDeleted() {
        return ticketMapper.countDeleted();
    }
}
