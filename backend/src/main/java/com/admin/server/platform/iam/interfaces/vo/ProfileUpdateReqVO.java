package com.admin.server.platform.iam.interfaces.vo;

import lombok.Data;

@Data
public class ProfileUpdateReqVO {
    private String nickname;
    private String mobile;
    private String email;
    private String avatar;
}
