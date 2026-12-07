package com.admin.server.platform.iam.interfaces.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.Set;

@Data
public class AssignMenuReqVO {
    @NotNull(message = "角色ID不能为空")
    private Long roleId;
    @NotNull(message = "菜单ID不能为空")
    private Set<Long> menuIds;
}
