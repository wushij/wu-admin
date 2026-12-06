-- =============================================================================
-- wu-admin · 国密加密体系升级
-- -----------------------------------------------------------------------------
-- 目标：
--   把「传输层国密」扩展为「传输 + 存储 + 审计」全链路国密，对齐等保三级与密评要求。
--
-- 本次新增：
--   1. sys_user 增加 mobile_hash / email_hash 两列盲索引
--      —— 手机号/邮箱改用 SM4-GCM 随机化加密后，同一号码每次密文不同，
--         无法再用 WHERE mobile = ? 精确查询；盲索引存 HMAC-SM3 确定性哈希，
--         既能走索引精确匹配，又不可反推明文。
--   2. sys_security_key_version 密钥版本表
--      —— 让密钥轮换成为可运营动作：密文内嵌版本号，解密时按版本取密钥，
--         轮换只需新增 ACTIVE 行并把旧行标 DEPRECATED，存量密文无需立即迁移。
--   3. sys_oper_log 增加 prev_hash / curr_hash 两列
--      —— 操作日志 SM3 杂凑链，使日志被篡改或删除后可被巡检发现。
--
-- 执行说明：
--   1. 本脚本可重复执行：字段/索引/表已存在会自动跳过，不会报 Duplicate。
--   2. 脚本在当前数据库执行，不会自动切换库；执行前请先 SELECT DATABASE(); 确认。
--   3. 只新增可空列与索引，不改动任何既有数据，可在业务运行期间执行。
--   4. 存量数据加密回填由后端 CryptoMigrationRunner 完成（应用启动时执行），
--      本脚本只负责结构变更。
--   5. 回滚参考见文件末尾注释。
-- =============================================================================

SET NAMES utf8mb4;
SET @db_name := DATABASE();

-- -----------------------------------------------------------------------------
-- ① sys_user 盲索引列
-- -----------------------------------------------------------------------------
-- 为什么需要：
--   mobile / email 改为 SM4-GCM 加密存储后，每次加密的 IV 不同，密文不具备可比性。
--   登录、绑手机去重、改邮箱去重、找回密码全部依赖精确匹配，因此必须补盲索引列。
-- -----------------------------------------------------------------------------

SET @table_exists := (
    SELECT COUNT(*) FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_user'
);

SET @sql := IF(
    @table_exists = 0 OR EXISTS(
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'mobile_hash'
    ),
    'SELECT 1',
    'ALTER TABLE sys_user ADD COLUMN mobile_hash VARCHAR(64) DEFAULT NULL COMMENT ''手机号盲索引（HMAC-SM3，用于密文状态下的精确检索）'' AFTER mobile'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF(
    @table_exists = 0 OR EXISTS(
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'email_hash'
    ),
    'SELECT 1',
    'ALTER TABLE sys_user ADD COLUMN email_hash VARCHAR(64) DEFAULT NULL COMMENT ''邮箱盲索引（HMAC-SM3，用于密文状态下的精确检索）'' AFTER email'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- -----------------------------------------------------------------------------
-- ①-2 明文列扩容：容纳 SM4-GCM 密文
-- -----------------------------------------------------------------------------
-- 原因：
--   字段级加密后，mobile / email 存的是 BASE64 密文，格式为
--   SM4GCM:v{版本}:{Base64(IV12 + 密文 + Tag16)}
--   长度推算：
--     手机号 11 字节 -> 12+11+16=39 字节 -> Base64 52 字符 -> 加前缀共 62 字符
--     邮箱   100 字节 -> 12+100+16=128 字节 -> Base64 172 字符 -> 加前缀共 182 字符
--   原来的 mobile VARCHAR(20)、email VARCHAR(100) 装不下，回填会报
--   Data truncation: Data too long for column 'mobile'
--   因此必须先把明文列扩长，否则存量回填必然失败。
--   注意：扩容不影响已加密数据，也不影响明文数据；扩张而非收缩，无数据丢失风险。
-- -----------------------------------------------------------------------------

SET @sql := IF(
    @table_exists = 0,
    'SELECT 1',
    'ALTER TABLE sys_user MODIFY COLUMN mobile VARCHAR(255) DEFAULT NULL COMMENT ''手机号（启用字段加密后为 SM4-GCM 密文）'''
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF(
    @table_exists = 0,
    'SELECT 1',
    'ALTER TABLE sys_user MODIFY COLUMN email VARCHAR(255) DEFAULT NULL COMMENT ''邮箱（启用字段加密后为 SM4-GCM 密文）'''
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 原 idx_mobile 建在明文手机号上，用于 LIKE 前缀匹配。
-- 字段级加密后 mobile 列存的是 SM4-GCM 随机化密文，同一号码每次密文不同，
-- LIKE 模糊匹配彻底失效（检索已全部改走 mobile_hash 盲索引），
-- 因此该索引已无查询价值，仅剩写入维护开销，这里直接移除。
-- 注意：这一步不重建 idx_mobile，与 admin_platform_dev/prod.sql 的建表定义保持一致。
SET @index_exists := (
    SELECT COUNT(1) FROM information_schema.statistics
    WHERE table_schema = @db_name AND table_name = 'sys_user' AND index_name = 'idx_mobile'
);
SET @sql := IF(
    @table_exists = 0 OR @index_exists = 0,
    'SELECT 1',
    'ALTER TABLE sys_user DROP INDEX idx_mobile'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 盲索引唯一索引：保证同一手机号/邮箱不会被两个「未删除」账号同时占用。
--
-- 为什么唯一键必须包含 deleted：
--   逻辑删除的行仍然留在表里。若唯一键只有 (mobile_hash)，已删除行会永久占用该号码，
--   号码原主人注销后别人再也绑不上，回收站也无法按号码检索（哈希被迫置空）。
--   把 deleted 纳入唯一键后：
--     - deleted=0 的行之间哈希仍互斥 → 号码不重复绑定（业务不变量保住）；
--     - deleted=1 的行之间只要哈希不同就不冲突 → 回收站可保留哈希用于检索与恢复；
--     - 同一号码被删除多次时，由应用层把后删那条的哈希置空，避免 (hash,1) 重复。
-- 这是 mysql-design 中「唯一约束与逻辑删除冲突」的方案 A。
SET @index_exists := (
    SELECT COUNT(1) FROM information_schema.statistics
    WHERE table_schema = @db_name AND table_name = 'sys_user' AND index_name = 'uk_mobile_hash'
);
-- 已存在旧版单列唯一键时先删除，再重建为复合唯一键（兼容已执行过旧版脚本的库）
SET @sql := IF(
    @table_exists = 0 OR @index_exists = 0,
    'SELECT 1',
    'ALTER TABLE sys_user DROP INDEX uk_mobile_hash'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF(
    @table_exists = 0,
    'SELECT 1',
    'ALTER TABLE sys_user ADD UNIQUE KEY uk_mobile_hash (mobile_hash, deleted)'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @index_exists := (
    SELECT COUNT(1) FROM information_schema.statistics
    WHERE table_schema = @db_name AND table_name = 'sys_user' AND index_name = 'uk_email_hash'
);
SET @sql := IF(
    @table_exists = 0 OR @index_exists = 0,
    'SELECT 1',
    'ALTER TABLE sys_user DROP INDEX uk_email_hash'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF(
    @table_exists = 0,
    'SELECT 1',
    'ALTER TABLE sys_user ADD UNIQUE KEY uk_email_hash (email_hash, deleted)'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- -----------------------------------------------------------------------------
-- ② sys_user.password 列扩容
-- -----------------------------------------------------------------------------
-- 原因：
--   口令哈希从 BCrypt（60 字符）升级为 SM3-KDF，格式为
--   $sm3$v1$rounds=10000$<salt_base64>$<hash_hex>，实测 110 字符，
--   超过原有 VARCHAR(100) 上限，会导致改密/注册写入时
--   Data truncation: Data too long for column 'password'。
--   这里扩到 255，为未来提升迭代轮数预留空间。
-- -----------------------------------------------------------------------------

SET @sql := IF(
    @table_exists = 0,
    'SELECT 1',
    'ALTER TABLE sys_user MODIFY COLUMN password VARCHAR(255) NOT NULL COMMENT ''密码哈希（SM3-KDF 或存量 BCrypt）'''
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- -----------------------------------------------------------------------------
-- ③ 密钥版本表
-- -----------------------------------------------------------------------------
-- key_material 不落明文：存储的是用平台主密钥加密后的 SM4-GCM 密文，
-- 即使数据库被整体拖走，攻击者仍需另取配置文件才能还原数据密钥。
-- -----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS sys_security_key_version (
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    key_alias     VARCHAR(64)  NOT NULL COMMENT '密钥用途别名，如 db-storage-key / search-index-key',
    key_version   INT          NOT NULL COMMENT '密钥版本号，从 1 开始递增，密文中内嵌该值',
    key_material  VARCHAR(1024) NOT NULL COMMENT '密钥材料（SM4-GCM 加密存储，不落明文）',
    status        VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE=当前活跃 DEPRECATED=历史可用 REVOKED=已吊销',
    remark        VARCHAR(255) DEFAULT NULL COMMENT '备注，记录轮换原因与操作人',
    create_time   DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time   DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    creator       VARCHAR(64)  DEFAULT '' COMMENT '创建者',
    updater       VARCHAR(64)  DEFAULT '' COMMENT '更新者',
    deleted       TINYINT      NOT NULL DEFAULT 0 COMMENT '是否删除：0=未删除 1=已删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_alias_version (key_alias, key_version),
    KEY idx_alias_status (key_alias, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数据加密密钥版本表';

-- -----------------------------------------------------------------------------
-- ③ sys_oper_log 哈希链列
-- -----------------------------------------------------------------------------
-- curr_hash = SM3(prev_hash || 标题 || 业务类型 || 方法 || 操作人 || URL || IP
--                 || 参数 || 结果 || 状态 || 错误信息 || 操作时间)
-- 任何一条被篡改或删除，都会导致后续链哈希失配，从而被巡检发现。
-- -----------------------------------------------------------------------------

SET @table_exists := (
    SELECT COUNT(*) FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_oper_log'
);

SET @sql := IF(
    @table_exists = 0 OR EXISTS(
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_oper_log' AND COLUMN_NAME = 'prev_hash'
    ),
    'SELECT 1',
    'ALTER TABLE sys_oper_log ADD COLUMN prev_hash VARCHAR(64) DEFAULT NULL COMMENT ''上一条日志的链哈希（SM3）'''
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF(
    @table_exists = 0 OR EXISTS(
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_oper_log' AND COLUMN_NAME = 'curr_hash'
    ),
    'SELECT 1',
    'ALTER TABLE sys_oper_log ADD COLUMN curr_hash VARCHAR(64) DEFAULT NULL COMMENT ''本条日志的链哈希（SM3），供下一条引用'''
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- -----------------------------------------------------------------------------
-- 执行结果校验
-- -----------------------------------------------------------------------------

SELECT
    @db_name AS executed_database,
    (SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_user'
       AND COLUMN_NAME IN ('mobile_hash', 'email_hash')) AS sys_user_hash_columns,
    (SELECT COUNT(*) FROM information_schema.TABLES
     WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_security_key_version') AS key_version_table,
    (SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'sys_oper_log'
       AND COLUMN_NAME IN ('prev_hash', 'curr_hash')) AS oper_log_chain_columns;

-- =============================================================================
-- 回滚参考（仅在确认需要回退时手工执行）：
--
-- ALTER TABLE sys_user DROP INDEX uk_mobile_hash;
-- ALTER TABLE sys_user DROP INDEX uk_email_hash;
-- ALTER TABLE sys_user DROP COLUMN mobile_hash;
-- ALTER TABLE sys_user DROP COLUMN email_hash;
-- DROP TABLE IF EXISTS sys_security_key_version;
-- ALTER TABLE sys_oper_log DROP COLUMN prev_hash;
-- ALTER TABLE sys_oper_log DROP COLUMN curr_hash;
--
-- 注意：回滚前必须先确认 sys_user.mobile / email 已解密回明文
--      （即 app.security.crypto.db-encrypt-enabled 已置为 false 并完成解密回填），
--      否则回滚后业务将无法读取手机号与邮箱。
-- =============================================================================
