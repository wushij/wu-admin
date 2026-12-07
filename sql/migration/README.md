# 历史增量脚本（已归档）

本目录下的 `add*.sql`、`security_crypto_upgrade.sql` 是接入 Flyway 之前的手工增量脚本，
仅用于追溯历史变更与极端情况下的手工修复，**禁止再向本目录新增脚本**。

## 新的变更流程

1. 在 `backend/src/main/resources/db/migration/` 新增版本化脚本，命名格式：
   - `V2__pay_refund_add_index.sql`
   - `V3__ticket_add_priority.sql`
2. 脚本必须幂等或可安全重复执行（`CREATE TABLE IF NOT EXISTS`、存储过程判断列是否存在等）。
3. 已发布的迁移文件禁止修改；如需修正，追加新版本脚本。
4. 启动应用即自动执行，无需手工操作。

## 与基线的关系

- `V1__baseline_schema.sql` 由 `sql/admin_platform_dev.sql` 生成，已包含本目录全部历史变更的最终结构。
- 存量库首次启动时由 `baseline-on-migrate` 标记为 V1 已执行，不会重复执行 V1。
- `sql/admin_platform_dev.sql` / `sql/admin_platform_prod.sql` 保留作为手工初始化与灾难恢复的完整快照。
