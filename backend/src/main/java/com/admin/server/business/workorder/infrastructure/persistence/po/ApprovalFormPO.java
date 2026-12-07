package com.admin.server.business.workorder.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 审批单持久化对象。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_approval_form")
public class ApprovalFormPO extends BaseDO {

    private String formNo;

    /** LEAVE/PURCHASE/REIMBURSE/SEAL/CONTRACT/GENERAL/REGISTER */
    private String formType;

    private String title;

    private String content;

    /** SUBMITTED/APPROVED/REJECTED/ARCHIVED */
    private String status;

    private Long applicantUserId;

    private Long approverUserId;

    private String resultRemark;
}
