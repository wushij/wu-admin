package com.admin.server.business.workorder.interfaces.vo;

import lombok.Data;

/**
 * 工单处理人选项。
 */
@Data
public class AssigneeOptionVO {

    private Long id;
    private String username;
    private String nickname;
}
