package com.admin.server.platform.iam.interfaces.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 管理员重置用户密码请求体。
 *
 * <p>密码必须走请求体传输（配合 SM4-GCM / SM2 数字信封加密），严禁通过 URL Query 参数明文或半明文传递。</p>
 */
@Data
public class ResetUserPasswordReqVO {

    @NotNull(message = "用户 ID 不能为空")
    private Long id;

    @NotBlank(message = "新密码不能为空")
    private String password;
}
