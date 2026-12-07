package com.admin.server.platform.support.interfaces.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 代码生成表配置修改请求。
 *
 * <p>只接收可编辑的配置字段，表结构元数据与审计字段由服务端维护。</p>
 */
@Data
public class GenTableUpdateReqVO {

    @NotNull(message = "表配置ID不能为空")
    private Long id;

    private String tableName;

    private String tableComment;

    private String className;

    private String packageName;

    private String moduleName;

    private String businessName;

    private String functionName;

    private String author;

    private String genType;

    private String genPath;

    private String frontType;

    private String formLayout;

    private Long parentMenuId;

    private String remark;

    private List<GenTableColumnSaveReqVO> columns;
}
