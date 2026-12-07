package com.admin.server.platform.support.infrastructure.persistence.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sys_oper_log")
public class OperLogDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;

    private Integer businessType;

    private String method;

    private String requestMethod;

    private String operName;

    private String operUrl;

    private String operIp;

    private String operParam;

    private String jsonResult;

    private Integer status;

    private String errorMsg;

    private LocalDateTime operTime;

    private Long costTime;

    /**
     * 上一条日志的链哈希（SM3）。
     *
     * <p>形成哈希链：每条日志的 currHash 由「prevHash + 本条关键字段」计算得出，
     * 因此任何一条历史日志被篡改或删除，都会导致后续所有链哈希失配，
     * 使审计日志具备可验证的防篡改能力。</p>
     */
    private String prevHash;

    /** 本条日志的链哈希（SM3），供下一条日志引用 */
    private String currHash;
}
