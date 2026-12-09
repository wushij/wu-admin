-- =============================================================================
-- add27 · 安全拦截事件主体时间联合索引
-- 目标：加速「风险主体 -> 查看最近安全事件」查询（WHERE principal = ? ORDER BY create_time DESC），
-- 消除大表全表扫描与 filesort。
-- 适用：MySQL 5.7+ / 8.0（幂等执行）
-- =============================================================================

SET @index_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'sys_security_event'
      AND index_name = 'idx_principal_time'
);

SET @ddl := IF(
    @index_exists = 0,
    'ALTER TABLE `sys_security_event` ADD INDEX `idx_principal_time` (`principal`, `create_time`)',
    'SELECT 1'
);

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
