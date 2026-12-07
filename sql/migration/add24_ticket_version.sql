-- =============================================================
-- 工单乐观锁版本列（幂等脚本）
--
-- 背景：工单存在「创建人编辑内容 + 处理人流转状态」的多人协作场景，
--       仅靠条件更新只能防状态冲突，防不住非状态字段的并发覆盖写。
-- 变更：sys_ticket 新增 version 列，配合 MyBatis-Plus
--       OptimisticLockerInnerInterceptor 实现乐观锁。
--
-- 执行说明：
--   · 新装环境：直接导入 admin_platform_dev.sql / admin_platform_prod.sql 即可，
--     建表语句已包含 version 列，**不需要**执行本脚本。
--   · 旧版本升级：执行本脚本。脚本先查 information_schema，
--     列已存在时跳过，重复执行不会报 "Duplicate column name 'version'"。
--
-- 回滚：ALTER TABLE sys_ticket DROP COLUMN version;
-- 注意：执行前确认业务低峰，sys_ticket 数据量大时 ALTER 会短暂锁表。
-- =============================================================

SET @col_exists := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'sys_ticket'
      AND COLUMN_NAME = 'version'
);

SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE sys_ticket ADD COLUMN version INT NOT NULL DEFAULT 0 COMMENT ''版本号（乐观锁）'' AFTER closed_time',
    'SELECT ''sys_ticket.version 已存在，跳过本次变更'' AS message');

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
