package com.admin.server.platform.iam.interfaces.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 字典数据修改请求。
 */
@Data
public class DictDataUpdateReqVO {

    @NotNull(message = "字典数据ID不能为空")
    private Long id;

    private Integer sort;

    @NotBlank(message = "字典标签不能为空")
    @Size(max = 100, message = "字典标签最多 100 个字符")
    private String dictLabel;

    @NotBlank(message = "字典键值不能为空")
    @Size(max = 100, message = "字典键值最多 100 个字符")
    private String dictValue;

    @NotBlank(message = "字典类型不能为空")
    @Size(max = 100, message = "字典类型最多 100 个字符")
    private String dictType;

    private String cssClass;

    private String listClass;

    private Integer isDefault;

    private Integer status;

    @Size(max = 500, message = "备注最多 500 个字符")
    private String remark;
}
