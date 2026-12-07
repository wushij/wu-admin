-- =============================================================================
-- add26 · 支付订单完善与微信/支付宝原路退款能力（幂等可执行）
--
-- 背景：
--   1. 原 sys_pay_order 仅支撑测试下单与 PAID 状态，缺少分单位金额、已退金额、
--      退款状态与创建时间索引，且微信旧记录曾把分存成 "1"，支付宝存成 "0.01"。
--   2. 新增原路退款单表 sys_pay_refund，支撑微信支付 APIv3 / 支付宝退款、部分退款、
--      退款状态同步及失败重试。
--   3. 为 payment 配置组补齐微信支付公钥可选字段（publicKeyId / publicKey），
--      同时保留平台证书模式向后兼容。
--
-- 适用：MySQL 5.7+ / 8.0，可重复执行。
-- =============================================================================

SET NAMES utf8mb4;
SET @db_name := DATABASE();

-- -----------------------------------------------------------------------------
-- 1. sys_pay_order 扩展字段与索引（幂等检查 information_schema）
-- -----------------------------------------------------------------------------

SET @ddl := IF(
    EXISTS(SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_pay_order' AND COLUMN_NAME = 'subject'),
    'SELECT 1',
    'ALTER TABLE `sys_pay_order` ADD COLUMN `subject` VARCHAR(128) NOT NULL DEFAULT ''支付测试订单'' COMMENT ''订单标题'' AFTER `pay_type`'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(
    EXISTS(SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_pay_order' AND COLUMN_NAME = 'amount_cents'),
    'SELECT 1',
    'ALTER TABLE `sys_pay_order` ADD COLUMN `amount_cents` BIGINT NOT NULL DEFAULT 0 COMMENT ''订单实付金额（分）'' AFTER `amount`'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(
    EXISTS(SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_pay_order' AND COLUMN_NAME = 'refunded_cents'),
    'SELECT 1',
    'ALTER TABLE `sys_pay_order` ADD COLUMN `refunded_cents` BIGINT NOT NULL DEFAULT 0 COMMENT ''累计已退款金额（分）'' AFTER `amount_cents`'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(
    EXISTS(SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_pay_order' AND COLUMN_NAME = 'latest_refund_no'),
    'SELECT 1',
    'ALTER TABLE `sys_pay_order` ADD COLUMN `latest_refund_no` VARCHAR(64) DEFAULT NULL COMMENT ''最近一次退款单号'' AFTER `refunded_cents`'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(
    EXISTS(SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_pay_order' AND COLUMN_NAME = 'latest_refund_status'),
    'SELECT 1',
    'ALTER TABLE `sys_pay_order` ADD COLUMN `latest_refund_status` VARCHAR(24) DEFAULT NULL COMMENT ''最近一次退款状态：PROCESSING/SUCCESS/FAILED/CLOSED/ABNORMAL'' AFTER `latest_refund_no`'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl := IF(
    EXISTS(SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_pay_order' AND COLUMN_NAME = 'refund_time'),
    'SELECT 1',
    'ALTER TABLE `sys_pay_order` ADD COLUMN `refund_time` DATETIME DEFAULT NULL COMMENT ''最近退款成功时间'' AFTER `paid_time`'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 扩充 status 注释，覆盖退款中/部分退款/已退款/已关闭
ALTER TABLE `sys_pay_order`
    MODIFY COLUMN `status` VARCHAR(24) NOT NULL DEFAULT 'PENDING'
    COMMENT '状态：PENDING(待支付)/PAID(已支付)/REFUNDING(退款中)/PARTIAL_REFUNDED(部分退款)/REFUNDED(已退款)/CLOSED(已关闭)';

SET @ddl := IF(
    EXISTS(SELECT 1 FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_pay_order' AND INDEX_NAME = 'idx_create_time'),
    'SELECT 1',
    'ALTER TABLE `sys_pay_order` ADD INDEX `idx_create_time` (`create_time`)'
);
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 回填历史测试订单金额（分）并统一 amount 为元字符串：
-- 微信旧回调把 total(分) 直接当字符串存入（如 "1"）；支付宝存入元（如 "0.01"）
UPDATE `sys_pay_order`
SET `amount_cents` = CASE
        WHEN `pay_type` = 'wechat' AND `amount` REGEXP '^[0-9]+$' THEN CAST(`amount` AS SIGNED)
        WHEN `amount` REGEXP '^[0-9]+(\\.[0-9]+)?$' THEN ROUND(CAST(`amount` AS DECIMAL(16, 2)) * 100)
        ELSE 1
    END,
    `amount` = CASE
        WHEN `pay_type` = 'wechat' AND `amount` REGEXP '^[0-9]+$' THEN FORMAT(CAST(`amount` AS SIGNED) / 100, 2)
        WHEN `amount` REGEXP '^[0-9]+(\\.[0-9]+)?$' THEN FORMAT(CAST(`amount` AS DECIMAL(16, 2)), 2)
        ELSE '0.01'
    END
WHERE `amount_cents` = 0;

-- -----------------------------------------------------------------------------
-- 2. 新建退款单表 sys_pay_refund
-- -----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `sys_pay_refund` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `refund_no` VARCHAR(64) NOT NULL COMMENT '商户退款单号（全局唯一）',
    `order_no` VARCHAR(64) NOT NULL COMMENT '关联业务订单号',
    `pay_type` VARCHAR(16) NOT NULL COMMENT '支付渠道：wechat/alipay',
    `refund_cents` BIGINT NOT NULL DEFAULT 0 COMMENT '本次退款金额（分）',
    `total_cents` BIGINT NOT NULL DEFAULT 0 COMMENT '原订单实付总金额（分）',
    `reason` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '退款原因',
    `status` VARCHAR(24) NOT NULL DEFAULT 'PROCESSING' COMMENT '退款状态：PROCESSING(退款中)/SUCCESS(退款成功)/FAILED(退款失败)/CLOSED(退款关闭)/ABNORMAL(退款异常)',
    `channel_refund_id` VARCHAR(128) DEFAULT NULL COMMENT '第三方退款流水号（微信refund_id/支付宝trade_no）',
    `fail_msg` VARCHAR(512) DEFAULT NULL COMMENT '失败或异常信息',
    `operator_id` BIGINT DEFAULT NULL COMMENT '发起操作人ID',
    `operator_name` VARCHAR(64) DEFAULT '' COMMENT '发起操作人名称',
    `refunded_time` DATETIME DEFAULT NULL COMMENT '退款成功时间',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `creator` VARCHAR(64) DEFAULT '' COMMENT '创建者',
    `updater` VARCHAR(64) DEFAULT '' COMMENT '更新者',
    `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '删除标志：0=未删除 1=已删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_refund_no` (`refund_no`, `deleted`),
    INDEX `idx_order_no` (`order_no`),
    INDEX `idx_status_create_time` (`status`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='支付退款单表';

-- -----------------------------------------------------------------------------
-- 3. payment 配置组补齐微信支付公钥可选字段（支持新版本微信支付公钥验签模式）
-- -----------------------------------------------------------------------------

UPDATE `sys_config_group`
SET `config_value` = JSON_SET(`config_value`, '$.wechatPay.publicKeyId', '')
WHERE `group_code` = 'payment'
  AND JSON_EXTRACT(`config_value`, '$.wechatPay') IS NOT NULL
  AND JSON_EXTRACT(`config_value`, '$.wechatPay.publicKeyId') IS NULL;

UPDATE `sys_config_group`
SET `config_value` = JSON_SET(`config_value`, '$.wechatPay.publicKey', '')
WHERE `group_code` = 'payment'
  AND JSON_EXTRACT(`config_value`, '$.wechatPay') IS NOT NULL
  AND JSON_EXTRACT(`config_value`, '$.wechatPay.publicKey') IS NULL;
