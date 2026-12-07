package com.admin.server.business.workorder.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 审批流转记录持久化对象。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_approval_record")
public class ApprovalRecordPO extends BaseDO {

    private Long formId;

    private Long operatorUserId;

    /** SUBMIT/APPROVE/REJECT/ARCHIVE */
    private String action;

    private String remark;
}
