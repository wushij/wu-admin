package com.admin.server.platform.support.interfaces.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 文件分组修改请求。
 */
@Data
public class SysFileGroupUpdateReqVO {

    @NotNull(message = "分组ID不能为空")
    private Long id;

    @NotBlank(message = "分组名称不能为空")
    @Size(max = 100, message = "分组名称最多 100 个字符")
    private String name;

    private Integer sort;
}
