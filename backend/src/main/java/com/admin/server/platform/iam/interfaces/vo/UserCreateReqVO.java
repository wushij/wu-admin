package com.admin.server.platform.iam.interfaces.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class UserCreateReqVO {
    @NotBlank(message = "用户名不能为空")
    @Size(min = 4, max = 12, message = "用户名长度 4~12 个字符")
    @Pattern(regexp = "^[a-zA-Z0-9_]+$", message = "用户名只能包含字母、数字、下划线")
    private String username;
    @NotBlank(message = "密码不能为空")
    // 支持明文或前端 SM2 密文传输，上限按密文预留；明文长度 6~50 的约束在解密后校验
    @Size(max = 512, message = "密码长度不能超过 512 个字符")
    private String password;
    @NotBlank(message = "昵称不能为空")
    @Size(max = 30, message = "昵称最多 30 个字符")
    private String nickname;
    @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String mobile;
    private String email;
    private Long deptId;
    private Long roleId;
    private List<Long> postIds;
}
