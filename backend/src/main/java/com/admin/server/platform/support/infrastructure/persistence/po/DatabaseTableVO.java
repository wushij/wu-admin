package com.admin.server.platform.support.infrastructure.persistence.po;

import lombok.Data;

@Data
public class DatabaseTableVO {
    private String tableName;
    private String tableComment;
    private String createTime;
    private String updateTime;
}
