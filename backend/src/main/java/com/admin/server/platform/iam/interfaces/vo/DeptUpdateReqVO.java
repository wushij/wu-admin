package com.admin.server.platform.iam.interfaces.vo;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 部门修改请求。
 */
@Data
public class DeptUpdateReqVO {

    @NotNull(message = "部门ID不能为空")
    private Long id;

    @NotBlank(message = "部门名称不能为空")
    @Size(max = 50, message = "部门名称最多 50 个字符")
    private String name;

    private Long parentId;

    private Integer sort;

    private Integer status;

    private String leaderName;

    private Long leaderUserId;

    private String phone;

    @Email(message = "邮箱格式不正确")
    private String email;
}
