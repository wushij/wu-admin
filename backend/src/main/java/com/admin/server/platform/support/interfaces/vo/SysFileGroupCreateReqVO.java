package com.admin.server.platform.support.interfaces.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 文件分组新增请求。
 *
 * <p>归属部门由服务端按当前登录人注入，不接受前端指定，防止跨部门写入。</p>
 */
@Data
public class SysFileGroupCreateReqVO {

    @NotBlank(message = "分组名称不能为空")
    @Size(max = 100, message = "分组名称最多 100 个字符")
    private String name;

    private Integer sort;
}
