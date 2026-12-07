package com.admin.server.business.payment.infrastructure.persistence.dao;

import com.admin.server.business.payment.application.dto.PayOrderPageCriteria;
import com.admin.server.business.payment.application.dto.PayOrderRecord;
import com.admin.server.business.payment.application.port.PayOrderStorePort;
import com.admin.server.business.payment.domain.model.MoneyCents;
import com.admin.server.business.payment.domain.model.PayOrderStatus;
import com.admin.server.business.payment.infrastructure.persistence.mapper.PayOrderMapper;
import com.admin.server.business.payment.infrastructure.persistence.po.PayOrderPO;
import com.admin.server.common.core.PageResult;
import com.admin.server.shared.domain.exception.DomainException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 支付订单持久化存储实现。
 */
@Slf4j
@Component
public class PayOrderStore implements PayOrderStorePort {

    private final PayOrderMapper payOrderMapper;

    public PayOrderStore(PayOrderMapper payOrderMapper) {
        this.payOrderMapper = payOrderMapper;
    }

    @Override
    public void registerPending(String orderNo, String payType, String subject, long amountCents) {
        if (!StringUtils.hasText(orderNo)) {
            return;
        }
        PayOrderPO existing = payOrderMapper.selectOne(new LambdaQueryWrapper<PayOrderPO>()
                .select(PayOrderPO::getId)
                .eq(PayOrderPO::getOrderNo, orderNo)
                .last("LIMIT 1"));
        if (existing != null) {
            return;
        }
        PayOrderPO po = new PayOrderPO();
        po.setOrderNo(orderNo);
        po.setPayType(payType);
        po.setSubject(StringUtils.hasText(subject) ? subject.trim() : "支付测试订单");
        po.setStatus(PayOrderStatus.PENDING.getCode());
        po.setAmountCents(Math.max(0L, amountCents));
        po.setAmount(MoneyCents.centsToYuan(Math.max(0L, amountCents)));
        po.setRefundedCents(0L);
        try {
            payOrderMapper.insert(po);
        } catch (DuplicateKeyException ignored) {
            // 并发登记同一订单，唯一键兜底视为已登记
        }
    }

    /**
     * 兼容旧签名的待支付登记。
     */
    public void registerPending(String orderNo, String payType) {
        registerPending(orderNo, payType, "支付测试订单", 1L);
    }

    @Override
    public void markPaid(String orderNo, String payType, String transactionId, long amountCents) {
        if (!StringUtils.hasText(orderNo)) {
            return;
        }
        long safeCents = Math.max(0L, amountCents);
        String amountYuan = MoneyCents.centsToYuan(safeCents);
        int rows = payOrderMapper.markPaidIfPending(orderNo, payType, transactionId, amountYuan, safeCents);
        if (rows > 0) {
            return;
        }
        PayOrderPO existing = payOrderMapper.selectOne(new LambdaQueryWrapper<PayOrderPO>()
                .select(PayOrderPO::getId, PayOrderPO::getStatus, PayOrderPO::getPayType, PayOrderPO::getAmountCents)
                .eq(PayOrderPO::getOrderNo, orderNo)
                .last("LIMIT 1"));
        if (existing != null) {
            if (PayOrderStatus.PENDING.getCode().equals(existing.getStatus())) {
                log.warn("持久层拒绝支付入账（渠道或实付金额不匹配）: orderNo={}, expectedPayType={}, actualPayType={}, expectedCents={}, actualCents={}",
                        orderNo, existing.getPayType(), payType, existing.getAmountCents(), safeCents);
                throw new DomainException(400, "支付渠道或实付金额与订单应收信息不一致");
            }
            return;
        }
        PayOrderPO po = new PayOrderPO();
        po.setOrderNo(orderNo);
        po.setPayType(payType);
        po.setSubject("支付测试订单");
        po.setStatus(PayOrderStatus.PAID.getCode());
        po.setTransactionId(transactionId);
        po.setAmountCents(safeCents);
        po.setAmount(amountYuan);
        po.setRefundedCents(0L);
        po.setPaidTime(LocalDateTime.now());
        try {
            payOrderMapper.insert(po);
        } catch (DuplicateKeyException ignored) {
            // 并发补建，唯一键兜底
        }
    }

    /**
     * 兼容旧签名的支付成功标记。
     */
    public void markPaid(String orderNo, String payType, String transactionId, String rawAmount) {
        long cents = MoneyCents.parseLegacyAmountCents(payType, rawAmount);
        if (cents <= 0L) {
            cents = 1L;
        }
        markPaid(orderNo, payType, transactionId, cents);
    }

    @Override
    public boolean markRefunding(String orderNo, String refundNo) {
        if (!StringUtils.hasText(orderNo) || !StringUtils.hasText(refundNo)) {
            return false;
        }
        return payOrderMapper.markRefundingIfEligible(orderNo, refundNo) > 0;
    }

    @Override
    public void revertFromRefunding(String orderNo, String refundNo, String latestRefundStatus) {
        if (!StringUtils.hasText(orderNo)) {
            return;
        }
        payOrderMapper.revertFromRefunding(orderNo, refundNo, latestRefundStatus);
    }

    @Override
    public void applyRefundSuccess(String orderNo, String refundNo, long refundCents) {
        if (!StringUtils.hasText(orderNo) || refundCents <= 0) {
            return;
        }
        payOrderMapper.applyRefundSuccess(orderNo, refundNo, refundCents);
    }

    @Override
    public void updateLatestRefundStatus(String orderNo, String refundNo, String latestRefundStatus) {
        if (!StringUtils.hasText(orderNo)) {
            return;
        }
        payOrderMapper.updateLatestRefundStatus(orderNo, refundNo, latestRefundStatus);
    }

    @Override
    public PayOrderRecord get(String orderNo) {
        if (!StringUtils.hasText(orderNo)) {
            return null;
        }
        PayOrderPO po = payOrderMapper.selectOne(new LambdaQueryWrapper<PayOrderPO>()
                .eq(PayOrderPO::getOrderNo, orderNo.trim())
                .last("LIMIT 1"));
        return po == null ? null : toRecord(po);
    }

    @Override
    public List<PayOrderRecord> listRecent(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 50));
        List<PayOrderPO> list = payOrderMapper.selectList(new LambdaQueryWrapper<PayOrderPO>()
                .orderByDesc(PayOrderPO::getCreateTime)
                .orderByDesc(PayOrderPO::getId)
                .last("LIMIT " + safeLimit));
        return list.stream().map(this::toRecord).toList();
    }

    @Override
    public PageResult<PayOrderRecord> page(PayOrderPageCriteria criteria) {
        int pageNo = Math.max(1, criteria.getPage());
        int pageSize = Math.max(1, Math.min(criteria.getSize(), 100));

        LambdaQueryWrapper<PayOrderPO> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(criteria.getOrderNo())) {
            wrapper.like(PayOrderPO::getOrderNo, criteria.getOrderNo().trim());
        }
        if (StringUtils.hasText(criteria.getPayType())) {
            wrapper.eq(PayOrderPO::getPayType, criteria.getPayType().trim());
        }
        if (StringUtils.hasText(criteria.getStatus())) {
            wrapper.eq(PayOrderPO::getStatus, criteria.getStatus().trim());
        }
        wrapper.orderByDesc(PayOrderPO::getCreateTime).orderByDesc(PayOrderPO::getId);

        Page<PayOrderPO> result = payOrderMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        List<PayOrderRecord> records = result.getRecords().stream().map(this::toRecord).toList();
        return PageResult.of(records, result.getTotal());
    }

    private PayOrderRecord toRecord(PayOrderPO po) {
        long amountCents = po.getAmountCents() != null && po.getAmountCents() > 0
                ? po.getAmountCents()
                : MoneyCents.parseLegacyAmountCents(po.getPayType(), po.getAmount());
        long refundedCents = po.getRefundedCents() != null ? Math.max(0L, po.getRefundedCents()) : 0L;
        long refundableCents = Math.max(0L, amountCents - refundedCents);

        PayOrderStatus status = PayOrderStatus.fromCode(po.getStatus());
        boolean refundable = status != null && status.allowsRefund() && refundableCents > 0;

        PayOrderRecord record = new PayOrderRecord();
        record.setId(po.getId());
        record.setOrderNo(po.getOrderNo());
        record.setPayType(po.getPayType());
        record.setSubject(StringUtils.hasText(po.getSubject()) ? po.getSubject() : "支付测试订单");
        record.setStatus(po.getStatus());
        record.setTransactionId(po.getTransactionId());
        record.setAmountCents(amountCents);
        record.setAmount(amountCents > 0 ? MoneyCents.centsToYuan(amountCents) : po.getAmount());
        record.setRefundedCents(refundedCents);
        record.setRefundedAmount(MoneyCents.centsToYuan(refundedCents));
        record.setRefundableCents(refundableCents);
        record.setRefundableAmount(MoneyCents.centsToYuan(refundableCents));
        record.setLatestRefundNo(po.getLatestRefundNo());
        record.setLatestRefundStatus(po.getLatestRefundStatus());
        record.setRefundable(refundable);
        record.setCreateTime(po.getCreateTime());
        record.setPaidTime(po.getPaidTime());
        record.setRefundTime(po.getRefundTime());
        return record;
    }
}
