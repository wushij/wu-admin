package com.admin.server.business.payment.interfaces.controller;

import com.admin.server.business.payment.application.dto.PayOrderPageCriteria;
import com.admin.server.business.payment.application.dto.PayOrderRecord;
import com.admin.server.business.payment.application.dto.PayRefundRecord;
import com.admin.server.business.payment.application.port.PaymentIdentityPort;
import com.admin.server.business.payment.application.service.PayOrderAppService;
import com.admin.server.business.payment.application.service.PayRefundAppService;
import com.admin.server.business.payment.domain.model.MoneyCents;
import com.admin.server.business.payment.interfaces.dto.PayOrderPageQuery;
import com.admin.server.business.payment.interfaces.dto.PayRefundCommand;
import com.admin.server.business.payment.interfaces.vo.PayOrderVO;
import com.admin.server.business.payment.interfaces.vo.PayRefundVO;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.core.PageResult;
import com.admin.server.common.exception.BusinessException;
import com.admin.server.common.util.BeanMappingUtils;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.framework.security.api.RequirePermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 支付订单与原路退款接口。
 */
@Tag(name = "支付订单与退款")
@RestController
@RequestMapping("/pay")
@RequiredArgsConstructor
public class PayOrderController {

    private final PayOrderAppService payOrderAppService;
    private final PayRefundAppService payRefundAppService;
    private final PaymentIdentityPort paymentIdentityPort;

    @Operation(summary = "查询订单支付状态（含主动向支付平台查单）")
    @GetMapping("/order/{orderNo}")
    @RequirePermission(value = "system:config:list", type = RequirePermission.Type.READ)
    public CommonResult<PayOrderVO> getOrderStatus(@PathVariable String orderNo) {
        PayOrderRecord record = payOrderAppService.syncOrderStatus(orderNo);
        if (record == null) {
            throw new BusinessException(404, "订单不存在");
        }
        return CommonResult.success(BeanMappingUtils.copyProperties(record, PayOrderVO.class));
    }

    @Operation(summary = "最近支付订单记录")
    @GetMapping("/order/recent")
    @RequirePermission(value = "system:config:list", type = RequirePermission.Type.READ)
    public CommonResult<List<PayOrderVO>> recentOrders(@RequestParam(defaultValue = "6") Integer limit) {
        int size = limit == null || limit < 1 ? 6 : Math.min(limit, 50);
        List<PayOrderRecord> list = payOrderAppService.listRecentOrders(size);
        return CommonResult.success(BeanMappingUtils.copyListProperties(list, PayOrderVO.class));
    }

    @Operation(summary = "分页查询支付订单记录")
    @GetMapping("/order/page")
    @RequirePermission(value = "system:config:list", type = RequirePermission.Type.READ)
    public CommonResult<PageResult<PayOrderVO>> pageOrders(PayOrderPageQuery query) {
        PayOrderPageCriteria criteria = new PayOrderPageCriteria();
        criteria.setPage(query.getPage() != null && query.getPage() > 0 ? query.getPage() : 1);
        criteria.setSize(query.getSize() != null && query.getSize() > 0 ? Math.min(query.getSize(), 100) : 10);
        criteria.setOrderNo(query.getOrderNo());
        criteria.setPayType(query.getPayType());
        criteria.setStatus(query.getStatus());

        PageResult<PayOrderRecord> result = payOrderAppService.pageOrders(criteria);
        return CommonResult.success(PageResult.of(
                BeanMappingUtils.copyListProperties(result.getList(), PayOrderVO.class),
                result.getTotal()));
    }

    @Operation(summary = "主动向支付平台同步订单及进行中退款状态")
    @PostMapping("/order/{orderNo}/sync")
    @RequirePermission("system:config:update")
    @Log(title = "支付订单同步", businessType = Log.BusinessType.UPDATE)
    public CommonResult<PayOrderVO> syncOrder(@PathVariable String orderNo) {
        PayOrderRecord record = payOrderAppService.syncOrderStatus(orderNo);
        if (record == null) {
            throw new BusinessException(404, "订单不存在");
        }
        return CommonResult.success(BeanMappingUtils.copyProperties(record, PayOrderVO.class));
    }

    @Operation(summary = "对已支付订单发起微信/支付宝原路退款")
    @PostMapping("/order/{orderNo}/refund")
    @RequirePermission("system:config:update")
    @Log(title = "支付原路退款", businessType = Log.BusinessType.UPDATE)
    public CommonResult<PayRefundVO> refundOrder(@PathVariable String orderNo,
                                                 @RequestBody(required = false) @Valid PayRefundCommand command) {
        Long refundCents = null;
        String reason = null;
        if (command != null) {
            if (StringUtils.hasText(command.getRefundAmount())) {
                refundCents = MoneyCents.yuanToCents(command.getRefundAmount());
            }
            reason = command.getReason();
        }
        PayRefundRecord record = payRefundAppService.applyRefund(
                orderNo, refundCents, reason, paymentIdentityPort.currentActor());
        return CommonResult.success(BeanMappingUtils.copyProperties(record, PayRefundVO.class));
    }

    @Operation(summary = "查询订单关联的退款记录列表")
    @GetMapping("/order/{orderNo}/refunds")
    @RequirePermission(value = "system:config:list", type = RequirePermission.Type.READ)
    public CommonResult<List<PayRefundVO>> listOrderRefunds(@PathVariable String orderNo) {
        List<PayRefundRecord> list = payRefundAppService.listRefundsByOrder(orderNo);
        return CommonResult.success(BeanMappingUtils.copyListProperties(list, PayRefundVO.class));
    }

    @Operation(summary = "主动同步单笔退款进度")
    @PostMapping("/refund/{refundNo}/sync")
    @RequirePermission("system:config:update")
    @Log(title = "支付退款同步", businessType = Log.BusinessType.UPDATE)
    public CommonResult<PayRefundVO> syncRefund(@PathVariable String refundNo) {
        PayRefundRecord record = payRefundAppService.syncRefundStatus(refundNo);
        if (record == null) {
            throw new BusinessException(404, "退款单不存在");
        }
        return CommonResult.success(BeanMappingUtils.copyProperties(record, PayRefundVO.class));
    }

    @Operation(summary = "重试失败的退款单")
    @PostMapping("/refund/{refundNo}/retry")
    @RequirePermission("system:config:update")
    @Log(title = "支付退款重试", businessType = Log.BusinessType.UPDATE)
    public CommonResult<PayRefundVO> retryRefund(@PathVariable String refundNo) {
        PayRefundRecord record = payRefundAppService.retryRefund(refundNo);
        return CommonResult.success(BeanMappingUtils.copyProperties(record, PayRefundVO.class));
    }
}
