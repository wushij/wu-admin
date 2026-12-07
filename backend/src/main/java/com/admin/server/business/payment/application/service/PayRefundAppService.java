package com.admin.server.business.payment.application.service;

import cn.hutool.core.util.IdUtil;
import com.admin.server.business.payment.application.dto.GatewayRefundCommand;
import com.admin.server.business.payment.application.dto.GatewayRefundResult;
import com.admin.server.business.payment.application.dto.PayOrderRecord;
import com.admin.server.business.payment.application.dto.PayRefundRecord;
import com.admin.server.business.payment.application.port.PayOrderStorePort;
import com.admin.server.business.payment.application.port.PayRefundStorePort;
import com.admin.server.business.payment.application.port.PaymentGatewayPort;
import com.admin.server.business.payment.domain.model.PayOrderStatus;
import com.admin.server.business.payment.domain.model.PayRefundPolicy;
import com.admin.server.business.payment.domain.model.PayRefundStatus;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.Actor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 支付退款应用服务。
 *
 * <p>采用「短事务原子抢占 → 事务外调第三方网关 → 短事务幂等收敛」的两阶段模式，
 * 避免长事务持有数据库连接，同时依靠数据库条件更新防止并发重复退款。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayRefundAppService {

    private final PayOrderStorePort payOrderStorePort;
    private final PayRefundStorePort payRefundStorePort;
    private final PaymentGatewayPort paymentGatewayPort;
    private final TransactionTemplate transactionTemplate;

    /**
     * 对指定订单发起原路退款（支持全额或部分退款）。
     */
    public PayRefundRecord applyRefund(String orderNo, Long requestRefundCents, String rawReason, Actor actor) {
        if (!StringUtils.hasText(orderNo)) {
            throw new DomainException(400, "订单号不能为空");
        }
        String trimmedOrderNo = orderNo.trim();
        String reason = PayRefundPolicy.normalizeReason(rawReason);
        String refundNo = "RF" + IdUtil.getSnowflakeNextIdStr();

        // 阶段一：短事务校验业务不变量并原子抢占订单进入 REFUNDING
        ReserveContext ctx = transactionTemplate.execute(status -> {
            PayOrderRecord order = payOrderStorePort.get(trimmedOrderNo);
            if (order == null) {
                throw new DomainException(404, "支付订单不存在");
            }
            if (!paymentGatewayPort.isSupported(order.getPayType())) {
                throw new DomainException(400, "不支持的支付渠道: " + order.getPayType());
            }
            long totalCents = order.getAmountCents() != null ? order.getAmountCents() : 0L;
            long refundedCents = order.getRefundedCents() != null ? order.getRefundedCents() : 0L;
            long refundCents = PayRefundPolicy.validateAndResolveRefundCents(
                    order.getStatus(), order.getPayType(), totalCents, refundedCents, requestRefundCents);

            if (payRefundStorePort.existsInProgressByOrderNo(trimmedOrderNo)) {
                throw new DomainException(409, "当前订单存在处理中的退款申请，请先同步进度");
            }
            boolean locked = payOrderStorePort.markRefunding(trimmedOrderNo, refundNo);
            if (!locked) {
                throw new DomainException(409, "订单状态已变更，请刷新后重试");
            }

            PayRefundRecord newRefund = new PayRefundRecord();
            newRefund.setRefundNo(refundNo);
            newRefund.setOrderNo(trimmedOrderNo);
            newRefund.setPayType(order.getPayType());
            newRefund.setRefundCents(refundCents);
            newRefund.setTotalCents(totalCents);
            newRefund.setReason(reason);
            newRefund.setStatus(PayRefundStatus.PROCESSING.getCode());
            if (actor != null) {
                newRefund.setOperatorId(actor.userId());
                newRefund.setOperatorName(StringUtils.hasText(actor.displayName()) ? actor.displayName() : actor.username());
            }
            payRefundStorePort.createProcessing(newRefund);
            return new ReserveContext(order, refundCents);
        });

        if (ctx == null) {
            throw new DomainException(500, "创建退款单失败");
        }

        // 阶段二 & 阶段三：事务外调用支付网关，短事务收敛结果
        return executeAndConverge(
                ctx.order.getPayType(),
                GatewayRefundCommand.builder()
                        .orderNo(trimmedOrderNo)
                        .refundNo(refundNo)
                        .transactionId(ctx.order.getTransactionId())
                        .refundCents(ctx.refundCents)
                        .totalCents(ctx.order.getAmountCents())
                        .reason(PayRefundPolicy.truncateGatewayReason(reason))
                        .build(),
                ctx.refundCents);
    }

    /**
     * 重试已失败的退款单（复用原退款单号保证第三方幂等）。
     */
    public PayRefundRecord retryRefund(String refundNo) {
        if (!StringUtils.hasText(refundNo)) {
            throw new DomainException(400, "退款单号不能为空");
        }
        String trimmedRefundNo = refundNo.trim();

        RetryContext ctx = transactionTemplate.execute(status -> {
            PayRefundRecord refund = payRefundStorePort.getByRefundNo(trimmedRefundNo);
            if (refund == null) {
                throw new DomainException(404, "退款单不存在");
            }
            PayRefundStatus refundStatus = PayRefundStatus.fromCode(refund.getStatus());
            if (refundStatus == PayRefundStatus.SUCCESS) {
                return new RetryContext(refund, null, true);
            }
            if (refundStatus == null || !refundStatus.allowsRetry()) {
                throw new DomainException(400, "仅退款失败状态允许重试");
            }
            PayOrderRecord order = payOrderStorePort.get(refund.getOrderNo());
            if (order == null) {
                throw new DomainException(404, "关联支付订单不存在");
            }
            PayOrderStatus orderStatus = PayOrderStatus.fromCode(order.getStatus());
            if (orderStatus == null || !orderStatus.allowsRefund()) {
                throw new DomainException(409, "原订单当前状态不允许重试退款");
            }
            if (!payRefundStorePort.markRetrying(trimmedRefundNo)) {
                throw new DomainException(409, "退款单已被其他请求处理，请刷新查看");
            }
            if (!payOrderStorePort.markRefunding(order.getOrderNo(), trimmedRefundNo)) {
                throw new DomainException(409, "订单状态已变更，无法重试");
            }
            return new RetryContext(refund, order, false);
        });

        if (ctx == null) {
            throw new DomainException(500, "重试退款失败");
        }
        if (ctx.alreadySuccess) {
            return ctx.refund;
        }

        return executeAndConverge(
                ctx.order.getPayType(),
                GatewayRefundCommand.builder()
                        .orderNo(ctx.order.getOrderNo())
                        .refundNo(trimmedRefundNo)
                        .transactionId(ctx.order.getTransactionId())
                        .refundCents(ctx.refund.getRefundCents())
                        .totalCents(ctx.refund.getTotalCents())
                        .reason(PayRefundPolicy.truncateGatewayReason(ctx.refund.getReason()))
                        .build(),
                ctx.refund.getRefundCents());
    }

    /**
     * 主动向支付平台查询单笔退款进度并收敛本地状态。
     */
    public PayRefundRecord syncRefundStatus(String refundNo) {
        if (!StringUtils.hasText(refundNo)) {
            return null;
        }
        String trimmedRefundNo = refundNo.trim();
        PayRefundRecord record = payRefundStorePort.getByRefundNo(trimmedRefundNo);
        if (record == null) {
            return null;
        }
        PayRefundStatus currentStatus = PayRefundStatus.fromCode(record.getStatus());
        if (currentStatus != PayRefundStatus.PROCESSING) {
            return record;
        }

        if (!paymentGatewayPort.isSupported(record.getPayType())) {
            return record;
        }
        GatewayRefundResult result = paymentGatewayPort.queryRefund(
                record.getPayType(), record.getOrderNo(), trimmedRefundNo);
        if (result == null || result.getStatus() == null) {
            return record;
        }

        convergeGatewayResult(record.getOrderNo(), trimmedRefundNo, record.getRefundCents(), result);
        return payRefundStorePort.getByRefundNo(trimmedRefundNo);
    }

    /**
     * 处理支付平台异步退款回调（幂等）。
     */
    public void onRefundNotify(String refundNo, String orderNo, PayRefundStatus notifyStatus,
                               String channelRefundId, String failMsg) {
        onRefundNotify(refundNo, orderNo, notifyStatus, channelRefundId, failMsg, null);
    }

    /**
     * 处理支付平台异步退款回调（校验订单号与金额一致性并保证幂等）。
     */
    public void onRefundNotify(String refundNo, String orderNo, PayRefundStatus notifyStatus,
                               String channelRefundId, String failMsg, Long notifyRefundCents) {
        PayRefundRecord target = StringUtils.hasText(refundNo)
                ? payRefundStorePort.getByRefundNo(refundNo.trim())
                : null;
        if (target == null && StringUtils.hasText(orderNo)) {
            List<PayRefundRecord> list = payRefundStorePort.listByOrderNo(orderNo.trim());
            target = list.stream()
                    .filter(r -> PayRefundStatus.PROCESSING.getCode().equals(r.getStatus()))
                    .findFirst()
                    .orElse(list.isEmpty() ? null : list.get(0));
        }
        if (target == null) {
            log.warn("收到未知退款回调通知: refundNo={}, orderNo={}, status={}", refundNo, orderNo, notifyStatus);
            return;
        }
        if (StringUtils.hasText(orderNo) && !orderNo.trim().equals(target.getOrderNo())) {
            throw new DomainException(400, "退款回调关联订单号与本地退款单不匹配");
        }
        if (notifyRefundCents != null && notifyRefundCents > 0
                && target.getRefundCents() != null && target.getRefundCents() > 0
                && !notifyRefundCents.equals(target.getRefundCents())) {
            throw new DomainException(400, "退款回调金额与退款单金额不一致");
        }
        GatewayRefundResult result = GatewayRefundResult.builder()
                .status(notifyStatus)
                .refundNo(target.getRefundNo())
                .orderNo(target.getOrderNo())
                .channelRefundId(channelRefundId)
                .message(failMsg)
                .build();
        convergeGatewayResult(target.getOrderNo(), target.getRefundNo(), target.getRefundCents(), result);
    }

    /**
     * 查询某订单关联的退款明细。
     *
     * <p>列表只读本地库，不触发网关同步：状态收敛统一走单笔同步接口或支付平台异步回调。</p>
     */
    public List<PayRefundRecord> listRefundsByOrder(String orderNo) {
        if (!StringUtils.hasText(orderNo)) {
            return List.of();
        }
        return payRefundStorePort.listByOrderNo(orderNo.trim());
    }

    private PayRefundRecord executeAndConverge(String payType, GatewayRefundCommand command, long refundCents) {
        GatewayRefundResult result;
        try {
            result = paymentGatewayPort.refund(payType, command);
        } catch (DomainException e) {
            // 配置缺失、参数非法等前置错误：请求未发出，可安全判定失败并回退订单
            log.warn("退款前置校验失败 orderNo={}, refundNo={}: {}",
                    command.getOrderNo(), command.getRefundNo(), e.getMessage());
            result = GatewayRefundResult.builder()
                    .status(PayRefundStatus.FAILED)
                    .orderNo(command.getOrderNo())
                    .refundNo(command.getRefundNo())
                    .message(e.getMessage())
                    .build();
        } catch (Exception e) {
            // 无法确认网关是否已受理：保留处理中，避免误判失败后允许重复发起退款
            log.error("调用支付退款网关异常且结果未知 orderNo={}, refundNo={}",
                    command.getOrderNo(), command.getRefundNo(), e);
            result = GatewayRefundResult.builder()
                    .status(PayRefundStatus.PROCESSING)
                    .orderNo(command.getOrderNo())
                    .refundNo(command.getRefundNo())
                    .message("退款请求结果未知，已保留处理中，请稍后同步进度")
                    .build();
        }

        convergeGatewayResult(command.getOrderNo(), command.getRefundNo(), refundCents, result);

        PayRefundRecord latest = payRefundStorePort.getByRefundNo(command.getRefundNo());
        if (result != null && (result.getStatus() == PayRefundStatus.FAILED
                || result.getStatus() == PayRefundStatus.CLOSED
                || result.getStatus() == PayRefundStatus.ABNORMAL)) {
            String errMsg = StringUtils.hasText(result.getMessage()) ? result.getMessage() : "退款请求被支付通道拒绝";
            throw new DomainException(400, errMsg);
        }
        return latest;
    }

    private void convergeGatewayResult(String orderNo, String refundNo, long refundCents, GatewayRefundResult result) {
        if (result == null || result.getStatus() == null) {
            return;
        }
        transactionTemplate.executeWithoutResult(tx -> {
            switch (result.getStatus()) {
                case SUCCESS -> {
                    boolean changed = payRefundStorePort.markSuccessIfNotDone(refundNo, result.getChannelRefundId());
                    if (changed) {
                        payOrderStorePort.applyRefundSuccess(orderNo, refundNo, refundCents);
                        log.info("退款成功收敛: orderNo={}, refundNo={}, refundCents={}", orderNo, refundNo, refundCents);
                    }
                }
                case PROCESSING -> {
                    if (StringUtils.hasText(result.getChannelRefundId())) {
                        payRefundStorePort.markProcessingWithChannelId(refundNo, result.getChannelRefundId());
                    }
                    payOrderStorePort.updateLatestRefundStatus(orderNo, refundNo, PayRefundStatus.PROCESSING.getCode());
                }
                case FAILED, CLOSED, ABNORMAL -> {
                    payRefundStorePort.markFailed(refundNo, result.getStatus().getCode(), result.getMessage());
                    payOrderStorePort.revertFromRefunding(orderNo, refundNo, result.getStatus().getCode());
                    log.warn("退款未成功回退订单状态: orderNo={}, refundNo={}, status={}, msg={}",
                            orderNo, refundNo, result.getStatus().getCode(), result.getMessage());
                }
            }
        });
    }

    private record ReserveContext(PayOrderRecord order, long refundCents) {
    }

    private record RetryContext(PayRefundRecord refund, PayOrderRecord order, boolean alreadySuccess) {
    }
}
