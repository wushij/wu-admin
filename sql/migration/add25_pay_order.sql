-- =============================================================
-- 支付订单落库
--
-- 背景：原实现用 ConcurrentHashMap 在内存中保存测试支付订单，
--       服务重启即丢单，且多实例之间不共享，回调对账无法闭环。
-- 变更：新增 sys_pay_order 表，PayOrderStore 改为数据库实现。
-- 幂等：order_no 唯一键；markPaid 使用条件更新（仅 PENDING 可转 PAID），
--       重复回调不会重复处理。
-- 回滚：DROP TABLE sys_pay_order;
-- =============================================================

DROP TABLE IF EXISTS sys_pay_order;
CREATE TABLE sys_pay_order (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID',
    order_no VARCHAR(64) NOT NULL COMMENT '业务订单号',
    pay_type VARCHAR(16) NOT NULL COMMENT '支付方式：wechat/alipay',
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING/PAID',
    transaction_id VARCHAR(128) DEFAULT NULL COMMENT '第三方交易号',
    amount VARCHAR(32) DEFAULT NULL COMMENT '金额（元，字符串保留原始精度）',
    paid_time DATETIME DEFAULT NULL COMMENT '支付时间',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    creator VARCHAR(64) DEFAULT '' COMMENT '创建者',
    updater VARCHAR(64) DEFAULT '' COMMENT '更新者',
    deleted TINYINT DEFAULT 0 COMMENT '是否删除',
    UNIQUE KEY uk_order_no (order_no),
    INDEX idx_status (status),
    INDEX idx_pay_type (pay_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='支付订单表';
