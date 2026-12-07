package com.admin.server.business.workorder.application.dto.view;

import lombok.Data;

/**
 * 用户选项读模型（处理人/审批人下拉共用）。
 */
@Data
public class UserOptionView {

    private Long id;
    private String username;
    private String nickname;
}
