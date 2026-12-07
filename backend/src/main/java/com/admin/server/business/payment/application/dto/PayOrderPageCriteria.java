package com.admin.server.business.payment.application.dto;

import lombok.Data;

/**
 * 支付订单分页查询条件。
 */
@Data
public class PayOrderPageCriteria {

    private int page = 1;
    private int size = 10;
    private String orderNo;
    private String payType;
    private String status;
}
