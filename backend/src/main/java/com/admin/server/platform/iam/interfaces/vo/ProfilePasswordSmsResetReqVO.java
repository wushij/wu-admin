package com.admin.server.platform.iam.interfaces.vo;

import lombok.Data;

@Data
public class ProfilePasswordSmsResetReqVO {
    private String smsCode;
    private String newPassword;
    private String confirmPassword;
}
