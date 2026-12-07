package com.admin.server.platform.support.interfaces.vo;

import com.admin.server.common.core.BaseVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * SysFileVO 接口响应视图。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysFileVO extends BaseVO {

    private Long deptId;
    private String originalName;
    private String fileName;
    private String filePath;
    private String url;
    private Long fileSize;
    private String fileType;
    private String fileSuffix;
    private String storageType;
    private String bucketName;
    private Long groupId;
    private String remark;
    private String createBy;
}
