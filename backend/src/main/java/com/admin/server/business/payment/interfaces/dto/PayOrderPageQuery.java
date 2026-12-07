package com.admin.server.business.payment.interfaces.dto;

import lombok.Data;

/**
 * 支付订单分页查询参数。
 */
@Data
public class PayOrderPageQuery {

    private Integer page = 1;
    private Integer size = 10;
    private String orderNo;
    private String payType;
    private String status;
}
