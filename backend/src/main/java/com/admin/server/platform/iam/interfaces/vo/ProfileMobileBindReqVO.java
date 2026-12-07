package com.admin.server.platform.iam.interfaces.vo;

import lombok.Data;

@Data
public class ProfileMobileBindReqVO {
    private String mobile;
    private String smsCode;
}
