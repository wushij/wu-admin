package com.admin.server.business.payment.application.service;

import com.admin.server.business.payment.application.dto.GatewayPayQueryResult;
import com.admin.server.business.payment.application.dto.PayOrderPageCriteria;
import com.admin.server.business.payment.application.dto.PayOrderRecord;
import com.admin.server.business.payment.application.port.PayOrderStorePort;
import com.admin.server.business.payment.application.port.PaymentGatewayPort;
import com.admin.server.business.payment.domain.model.PayChannelType;
import com.admin.server.business.payment.domain.model.PayOrderStatus;
import com.admin.server.common.core.PageResult;
import com.admin.server.shared.domain.exception.DomainException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 支付订单应用服务：负责订单查询、主动向渠道查单对账与支付成功收敛。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayOrderAppService {

    private final PayOrderStorePort payOrderStorePort;
    private final PaymentGatewayPort paymentGatewayPort;
    private final PayRefundAppService payRefundAppService;

    /**
     * 查询单个订单并按需向微信/支付宝主动同步最新状态（用于扫码支付轮询与手动刷新）。
     */
    public PayOrderRecord syncOrderStatus(String orderNo) {
        if (!StringUtils.hasText(orderNo)) {
            return null;
        }
        String trimmedOrderNo = orderNo.trim();
        PayOrderRecord record = payOrderStorePort.get(trimmedOrderNo);
        if (record == null) {
            return null;
        }

        PayOrderStatus status = PayOrderStatus.fromCode(record.getStatus());
        if (status == PayOrderStatus.PENDING) {
            String payType = resolvePayType(record.getPayType(), trimmedOrderNo);
            if (payType != null && paymentGatewayPort.isSupported(payType)) {
                GatewayPayQueryResult queryResult = paymentGatewayPort.queryOrder(payType, trimmedOrderNo);
                if (queryResult != null && queryResult.isPaid()) {
                    if (record.getAmountCents() != null && record.getAmountCents() > 0
                            && queryResult.getAmountCents() > 0
                            && queryResult.getAmountCents() != record.getAmountCents()) {
                        log.error("主动查单金额与订单应收金额不一致，拒绝入账: orderNo={}, expectedCents={}, actualCents={}",
                                trimmedOrderNo, record.getAmountCents(), queryResult.getAmountCents());
                        return record;
                    }
                    long paidCents = queryResult.getAmountCents() > 0
                            ? queryResult.getAmountCents()
                            : safeCents(record.getAmountCents());
                    payOrderStorePort.markPaid(trimmedOrderNo, payType, queryResult.getTransactionId(), paidCents);
                }
            }
            return payOrderStorePort.get(trimmedOrderNo);
        }

        if (status == PayOrderStatus.REFUNDING && StringUtils.hasText(record.getLatestRefundNo())) {
            payRefundAppService.syncRefundStatus(record.getLatestRefundNo());
            return payOrderStorePort.get(trimmedOrderNo);
        }

        return record;
    }

    /**
     * 处理异步回调通知确认支付成功（校验订单、渠道、金额一致性并保持幂等）。
     */
    public void onPayNotifySuccess(String orderNo, String payType, String transactionId, long amountCents) {
        if (!StringUtils.hasText(orderNo)) {
            throw new DomainException(400, "支付回调缺少商户订单号");
        }
        String trimmedOrderNo = orderNo.trim();
        PayOrderRecord order = payOrderStorePort.get(trimmedOrderNo);
        if (order == null) {
            throw new DomainException(404, "支付回调对应的本地订单不存在: " + trimmedOrderNo);
        }
        if (StringUtils.hasText(order.getPayType()) && StringUtils.hasText(payType)
                && !order.getPayType().equalsIgnoreCase(payType.trim())) {
            throw new DomainException(400, "支付回调渠道与本地订单不匹配");
        }
        if (amountCents <= 0) {
            throw new DomainException(400, "支付回调金额必须大于 0");
        }
        if (order.getAmountCents() != null && order.getAmountCents() > 0 && amountCents != order.getAmountCents()) {
            throw new DomainException(400, "支付回调金额与订单应收金额不一致");
        }
        if (PayOrderStatus.fromCode(order.getStatus()) != PayOrderStatus.PENDING) {
            return;
        }
        payOrderStorePort.markPaid(trimmedOrderNo, payType, transactionId, amountCents);
    }

    /**
     * 查询最近支付订单记录。
     *
     * <p>列表只读本地库，不触发网关查单：多笔处理中记录串行调外部接口会阻塞线程，
     * 状态收敛统一走单笔同步接口或支付平台异步回调。</p>
     */
    public List<PayOrderRecord> listRecentOrders(int limit) {
        return payOrderStorePort.listRecent(limit);
    }

    /**
     * 分页查询支付订单记录（只读本地库，不同步网关状态）。
     */
    public PageResult<PayOrderRecord> pageOrders(PayOrderPageCriteria criteria) {
        return payOrderStorePort.page(criteria);
    }

    private String resolvePayType(String payType, String orderNo) {
        PayChannelType channel = PayChannelType.fromCode(payType);
        if (channel != null) {
            return channel.getCode();
        }
        if (orderNo.startsWith("WX")) {
            return PayChannelType.WECHAT.getCode();
        }
        if (orderNo.startsWith("ALI")) {
            return PayChannelType.ALIPAY.getCode();
        }
        return null;
    }

    private long safeCents(Long cents) {
        return cents != null && cents > 0 ? cents : 1L;
    }
}
