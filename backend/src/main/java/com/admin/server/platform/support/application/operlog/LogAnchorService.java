package com.admin.server.platform.support.application.operlog;

import com.admin.server.common.core.PageResult;
import com.admin.server.platform.support.infrastructure.persistence.po.OperLogAnchorDO;

/**
 * 操作日志 SM2 链锚服务。
 *
 * <p>哈希链解决「篡改与删除的可发现性」，链锚解决「整链重算的抗抵赖」：
 * 定期把一段日志区间的首尾哈希用 SM2 私钥签名后落库，任何后续重算都会与
 * 已签名的链锚失配，且签名本身由私钥产生，服务端无法否认。</p>
 */
public interface LogAnchorService {

    /**
     * 为「最后一条锚之后」的新增日志封锚。
     *
     * @param anchorType 锚点类型：1=例行巡检 2=归档封存 3=人工触发
     * @return 新链锚；没有新增日志时返回 null
     */
    OperLogAnchorDO sealLatest(int anchorType);

    /** 链锚分页（按创建时间倒序） */
    PageResult<OperLogAnchorDO> page(Integer pageNo, Integer pageSize);

    /**
     * 校验指定链锚：SM2 签名是否有效 + 区间内哈希链是否连续。
     *
     * @param anchorId 链锚 ID
     * @return 校验结果；链锚不存在时抛业务异常
     */
    AnchorVerifyResult verify(Long anchorId);

    /** 仅校验 SM2 签名（不查区间日志，供列表页轻量展示） */
    boolean verifySignature(OperLogAnchorDO anchor);

    /**
     * 链锚校验结果。
     *
     * @param signatureValid SM2 签名是否有效
     * @param chainValid     区间哈希链是否连续
     * @param message        可读结论
     */
    record AnchorVerifyResult(boolean signatureValid, boolean chainValid, String message) {
        public boolean passed() {
            return signatureValid && chainValid;
        }
    }
}
