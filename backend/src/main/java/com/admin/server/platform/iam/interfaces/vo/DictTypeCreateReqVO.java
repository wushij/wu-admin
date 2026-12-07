package com.admin.server.platform.iam.interfaces.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 字典类型新增请求。
 */
@Data
public class DictTypeCreateReqVO {

    @NotBlank(message = "字典名称不能为空")
    @Size(max = 100, message = "字典名称最多 100 个字符")
    private String dictName;

    @NotBlank(message = "字典类型编码不能为空")
    @Size(max = 100, message = "字典类型编码最多 100 个字符")
    private String dictType;

    private Integer status;

    @Size(max = 500, message = "备注最多 500 个字符")
    private String remark;
}
