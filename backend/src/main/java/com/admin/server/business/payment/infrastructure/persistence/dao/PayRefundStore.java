package com.admin.server.business.payment.infrastructure.persistence.dao;

import com.admin.server.business.payment.application.dto.PayRefundRecord;
import com.admin.server.business.payment.application.port.PayRefundStorePort;
import com.admin.server.business.payment.domain.model.MoneyCents;
import com.admin.server.business.payment.domain.model.PayRefundStatus;
import com.admin.server.business.payment.infrastructure.persistence.mapper.PayRefundMapper;
import com.admin.server.business.payment.infrastructure.persistence.po.PayRefundPO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 支付退款单持久化存储实现。
 */
@Component
public class PayRefundStore implements PayRefundStorePort {

    private final PayRefundMapper payRefundMapper;

    public PayRefundStore(PayRefundMapper payRefundMapper) {
        this.payRefundMapper = payRefundMapper;
    }

    @Override
    public void createProcessing(PayRefundRecord record) {
        PayRefundPO po = new PayRefundPO();
        po.setRefundNo(record.getRefundNo());
        po.setOrderNo(record.getOrderNo());
        po.setPayType(record.getPayType());
        po.setRefundCents(record.getRefundCents());
        po.setTotalCents(record.getTotalCents());
        po.setReason(record.getReason());
        po.setStatus(PayRefundStatus.PROCESSING.getCode());
        po.setChannelRefundId(record.getChannelRefundId());
        po.setFailMsg("");
        po.setOperatorId(record.getOperatorId());
        po.setOperatorName(record.getOperatorName());
        payRefundMapper.insert(po);
    }

    @Override
    public boolean markRetrying(String refundNo) {
        if (!StringUtils.hasText(refundNo)) {
            return false;
        }
        return payRefundMapper.markRetryingIfFailed(refundNo) > 0;
    }

    @Override
    public void markProcessingWithChannelId(String refundNo, String channelRefundId) {
        if (!StringUtils.hasText(refundNo) || !StringUtils.hasText(channelRefundId)) {
            return;
        }
        payRefundMapper.updateChannelRefundId(refundNo, channelRefundId);
    }

    @Override
    public void markFailed(String refundNo, String status, String failMsg) {
        if (!StringUtils.hasText(refundNo)) {
            return;
        }
        String safeStatus = StringUtils.hasText(status) ? status : PayRefundStatus.FAILED.getCode();
        String safeMsg = truncateFailMsg(failMsg);
        payRefundMapper.markNonSuccessStatus(refundNo, safeStatus, safeMsg);
    }

    @Override
    public boolean markSuccessIfNotDone(String refundNo, String channelRefundId) {
        if (!StringUtils.hasText(refundNo)) {
            return false;
        }
        return payRefundMapper.markSuccessIfNotDone(refundNo, channelRefundId) > 0;
    }

    @Override
    public PayRefundRecord getByRefundNo(String refundNo) {
        if (!StringUtils.hasText(refundNo)) {
            return null;
        }
        PayRefundPO po = payRefundMapper.selectOne(new LambdaQueryWrapper<PayRefundPO>()
                .eq(PayRefundPO::getRefundNo, refundNo.trim())
                .last("LIMIT 1"));
        return po == null ? null : toRecord(po);
    }

    @Override
    public List<PayRefundRecord> listByOrderNo(String orderNo) {
        if (!StringUtils.hasText(orderNo)) {
            return List.of();
        }
        List<PayRefundPO> list = payRefundMapper.selectList(new LambdaQueryWrapper<PayRefundPO>()
                .eq(PayRefundPO::getOrderNo, orderNo.trim())
                .orderByDesc(PayRefundPO::getCreateTime)
                .orderByDesc(PayRefundPO::getId));
        return list.stream().map(this::toRecord).toList();
    }

    @Override
    public boolean existsInProgressByOrderNo(String orderNo) {
        if (!StringUtils.hasText(orderNo)) {
            return false;
        }
        PayRefundPO one = payRefundMapper.selectOne(new LambdaQueryWrapper<PayRefundPO>()
                .select(PayRefundPO::getId)
                .eq(PayRefundPO::getOrderNo, orderNo.trim())
                .eq(PayRefundPO::getStatus, PayRefundStatus.PROCESSING.getCode())
                .last("LIMIT 1"));
        return one != null;
    }

    private PayRefundRecord toRecord(PayRefundPO po) {
        long refundCents = po.getRefundCents() != null ? po.getRefundCents() : 0L;
        long totalCents = po.getTotalCents() != null ? po.getTotalCents() : 0L;
        PayRefundRecord record = new PayRefundRecord();
        record.setId(po.getId());
        record.setRefundNo(po.getRefundNo());
        record.setOrderNo(po.getOrderNo());
        record.setPayType(po.getPayType());
        record.setRefundCents(refundCents);
        record.setTotalCents(totalCents);
        record.setRefundAmount(MoneyCents.centsToYuan(refundCents));
        record.setTotalAmount(MoneyCents.centsToYuan(totalCents));
        record.setReason(po.getReason());
        record.setStatus(po.getStatus());
        record.setChannelRefundId(po.getChannelRefundId());
        record.setFailMsg(po.getFailMsg());
        record.setOperatorId(po.getOperatorId());
        record.setOperatorName(po.getOperatorName());
        record.setRefundedTime(po.getRefundedTime());
        record.setCreateTime(po.getCreateTime());
        return record;
    }

    private String truncateFailMsg(String msg) {
        if (msg == null) {
            return "";
        }
        String trimmed = msg.trim();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) : trimmed;
    }
}
