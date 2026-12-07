package com.admin.server.platform.support.infrastructure.persistence.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 操作日志 SM2 链锚签章。
 *
 * <p>哈希链本身只能发现篡改与删除，无法阻止拥有代码/数据库权限的内部人
 * 重算整条链。链锚把一段区间的首尾哈希用 SM2 私钥签名后落库：
 * 签名由私钥产生，服务端持有私钥也意味着「签名一旦落库即不可抵赖」。</p>
 */
@Data
@TableName("sys_oper_log_anchor")
public class OperLogAnchorDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 链锚编号（UUID），用于幂等与外部归档引用 */
    private String anchorNo;

    /** 锚定区间起始日志 ID */
    private Long startLogId;

    /** 锚定区间结束日志 ID */
    private Long endLogId;

    /** 区间首条日志的 prev_hash */
    private String startHash;

    /** 区间末条日志的 curr_hash */
    private String endHash;

    /** 区间日志条数 */
    private Integer logCount;

    /** SM2 私钥对链锚摘要的 DER 签名（hex） */
    private String sm2Signature;

    /** 签名使用的 SM2 密钥版本 */
    private Integer sm2KeyVersion;

    /** 锚点类型：1=例行巡检 2=归档封存 3=人工触发 */
    private Integer anchorType;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private Integer deleted;
}
