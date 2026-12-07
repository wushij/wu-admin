package com.admin.server.platform.support.interfaces.vo;

import com.admin.server.common.core.BaseVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 操作日志 SM2 链锚响应视图。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class OperLogAnchorVO extends BaseVO {

    /** 链锚编号（UUID） */
    private String anchorNo;

    /** 区间起始日志 ID */
    private Long startLogId;

    /** 区间结束日志 ID */
    private Long endLogId;

    /** 区间首条日志的 prev_hash */
    private String startHash;

    /** 区间末条日志的 curr_hash */
    private String endHash;

    /** 区间日志条数 */
    private Integer logCount;

    /** SM2 DER 签名（hex） */
    private String sm2Signature;

    /** 签名使用的 SM2 密钥版本 */
    private Integer sm2KeyVersion;

    /** 锚点类型：1=例行巡检 2=归档封存 3=人工触发 */
    private Integer anchorType;
}
