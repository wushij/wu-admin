package com.admin.server.platform.iam.interfaces.vo;

import com.admin.server.common.core.BaseVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * MenuVO 接口响应视图。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class MenuVO extends BaseVO {

    private String name;
    private String permission;
    private Integer type;
    private Integer sort;
    private Long parentId;
    private String path;
    private String icon;
    private Integer status;
    private String component;
    private List<MenuVO> children;
}
