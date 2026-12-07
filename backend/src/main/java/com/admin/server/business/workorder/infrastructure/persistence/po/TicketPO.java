package com.admin.server.business.workorder.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 工单持久化对象。
 *
 * <p>只允许 {@code infrastructure/persistence} 内部引用，禁止出现在接口层、契约层、应用层与领域层。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_ticket")
public class TicketPO extends BaseDO {

    private String ticketNo;

    private String title;

    private String description;

    /** 优先级 LOW/MEDIUM/HIGH/URGENT */
    private String priority;

    /** 状态 OPEN/IN_PROGRESS/RESOLVED/CLOSED */
    private String status;

    private Long creatorUserId;

    private Long assigneeUserId;

    private LocalDateTime deadline;

    private LocalDateTime closedTime;

    /** 乐观锁版本号，由 MyBatis-Plus 自动维护 */
    @Version
    private Integer version;
}
