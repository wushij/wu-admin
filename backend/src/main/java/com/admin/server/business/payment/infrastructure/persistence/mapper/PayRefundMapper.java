package com.admin.server.business.payment.infrastructure.persistence.mapper;

import com.admin.server.business.payment.infrastructure.persistence.po.PayRefundPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 支付退款单 Mapper。
 */
@Mapper
public interface PayRefundMapper extends BaseMapper<PayRefundPO> {

    /**
     * 仅允许对 FAILED 状态的退款单发起原子抢占重试。
     */
    @Update("UPDATE sys_pay_refund SET status = 'PROCESSING', fail_msg = '', update_time = NOW() "
            + "WHERE refund_no = #{refundNo} AND status = 'FAILED' AND deleted = 0")
    int markRetryingIfFailed(@Param("refundNo") String refundNo);

    /**
     * 更新第三方退款流水号（处于 PROCESSING 状态时）。
     */
    @Update("UPDATE sys_pay_refund SET channel_refund_id = #{channelRefundId}, update_time = NOW() "
            + "WHERE refund_no = #{refundNo} AND status = 'PROCESSING' AND deleted = 0")
    int updateChannelRefundId(@Param("refundNo") String refundNo,
                              @Param("channelRefundId") String channelRefundId);

    /**
     * 标记退款失败 / 关闭 / 异常（保护终态 SUCCESS 不被逆向覆盖）。
     */
    @Update("UPDATE sys_pay_refund SET status = #{status}, fail_msg = #{failMsg}, update_time = NOW() "
            + "WHERE refund_no = #{refundNo} AND status <> 'SUCCESS' AND deleted = 0")
    int markNonSuccessStatus(@Param("refundNo") String refundNo,
                             @Param("status") String status,
                             @Param("failMsg") String failMsg);

    /**
     * 幂等标记退款成功：仅非 SUCCESS 的退款单会被更新。
     */
    @Update("UPDATE sys_pay_refund SET status = 'SUCCESS', "
            + "channel_refund_id = COALESCE(NULLIF(#{channelRefundId}, ''), channel_refund_id), "
            + "fail_msg = '', refunded_time = NOW(), update_time = NOW() "
            + "WHERE refund_no = #{refundNo} AND status <> 'SUCCESS' AND deleted = 0")
    int markSuccessIfNotDone(@Param("refundNo") String refundNo,
                             @Param("channelRefundId") String channelRefundId);
}
