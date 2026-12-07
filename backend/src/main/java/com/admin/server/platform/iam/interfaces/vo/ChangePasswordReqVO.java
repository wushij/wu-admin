package com.admin.server.platform.iam.interfaces.vo;

import lombok.Data;

@Data
public class ChangePasswordReqVO {
    private String oldPassword;
    private String newPassword;
    private String confirmPassword;
}
