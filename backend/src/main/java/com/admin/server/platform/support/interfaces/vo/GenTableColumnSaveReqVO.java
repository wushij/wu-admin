package com.admin.server.platform.support.interfaces.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 代码生成字段配置修改请求。
 */
@Data
public class GenTableColumnSaveReqVO {

    @NotNull(message = "字段配置ID不能为空")
    private Long id;

    private Long tableId;

    private String columnName;

    private String columnComment;

    private String columnType;

    private String javaType;

    private String javaField;

    private Integer isPk;

    private Integer isIncrement;

    private Integer isRequired;

    private Integer isInsert;

    private Integer isEdit;

    private Integer isList;

    private Integer isQuery;

    private String queryType;

    private String htmlType;

    private String dictType;

    private Integer sort;
}
