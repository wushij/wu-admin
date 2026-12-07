package com.admin.server.platform.iam.interfaces.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 岗位新增请求。
 */
@Data
public class PostCreateReqVO {

    private Long parentId;

    @NotBlank(message = "岗位编码不能为空")
    @Size(max = 100, message = "岗位编码最多 100 个字符")
    private String postCode;

    @NotBlank(message = "岗位名称不能为空")
    @Size(max = 100, message = "岗位名称最多 100 个字符")
    private String postName;

    private Integer sort;

    private Integer status;

    @Size(max = 500, message = "备注最多 500 个字符")
    private String remark;
}
