package com.admin.server.modules.system.service.security;

import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.crypto.BlindIndexService;
import com.admin.server.framework.security.core.crypto.Sm4CryptoBridge;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 存量 PII 数据加密回填任务。
 *
 * <p><b>为什么需要独立任务：</b>迁移脚本只能改表结构，无法调用 Java 的 SM4-GCM 实现
 * 去加密已有数据。存量手机号/邮箱必须以明文形态被读出、加密、再写回，
 * 这个动作只能由应用层完成。</p>
 *
 * <p><b>设计约束：</b>
 * <ul>
 *   <li><b>可重入</b>：只处理尚未加密的行（{@code mobile NOT LIKE 'SM4GCM:%'}），
 *       中断后重新启动会从断点继续，不会重复加密；</li>
 *   <li><b>分批</b>：每批 500 行，避免一次性加载全表导致内存与长事务问题；</li>
 *   <li><b>不阻塞启动</b>：作为 {@code ApplicationRunner} 在容器就绪后执行，
 *       单批失败只记录日志并停止本轮，不影响应用对外服务；</li>
 *   <li><b>可关闭</b>：通过 {@code app.security.crypto.db-encrypt-enabled} 控制，
 *       关闭时直接跳过。</li>
 * </ul></p>
 *
 * <p><b>执行顺序：</b>必须先把 {@code db-encrypt-enabled} 置为 true 再启动，
 * 否则 {@link Sm4CryptoBridge#encrypt} 会原样返回明文，回填等于空跑。
 * 因此本任务在开关为 false 时会打印明确提示而不是静默跳过。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CryptoMigrationRunner implements ApplicationRunner {

    /** 每批处理行数 */
    private static final int BATCH_SIZE = 500;

    private final JdbcTemplate jdbcTemplate;
    private final SecurityCryptoProperties securityCryptoProperties;
    private final BlindIndexService blindIndexService;

    @Override
    public void run(ApplicationArguments args) {
        if (!securityCryptoProperties.isDbEncryptEnabled()) {
            log.info("[国密回填] 字段加密开关未开启，跳过存量数据加密回填。"
                    + "如需启用：先执行 sql/migration/security_crypto_upgrade.sql，"
                    + "再把 app.security.crypto.db-encrypt-enabled 置为 true 并重启");
            return;
        }
        try {
            backfillUserPii();
        } catch (Exception e) {
            log.error("[国密回填] 存量数据加密回填中断，可修复后重启继续: {}", e.getMessage(), e);
        }
    }

    /**
     * 回填 sys_user 的手机号与邮箱。
     */
    private void backfillUserPii() {
        int totalEncrypted = 0;
        int totalSkipped = 0;
        long lastId = 0L;

        while (true) {
            // 只取未加密或缺少盲索引的行，保证可重入
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT id, mobile, email, mobile_hash, email_hash FROM sys_user "
                            + "WHERE id > ? AND ("
                            + "  (mobile IS NOT NULL AND mobile <> '' AND mobile NOT LIKE 'SM4GCM:%') "
                            + "  OR (email IS NOT NULL AND email <> '' AND email NOT LIKE 'SM4GCM:%') "
                            + "  OR (mobile IS NOT NULL AND mobile <> '' AND mobile_hash IS NULL) "
                            + "  OR (email IS NOT NULL AND email <> '' AND email_hash IS NULL)"
                            + ") ORDER BY id ASC LIMIT ?",
                    lastId, BATCH_SIZE);

            if (rows.isEmpty()) {
                break;
            }

            for (Map<String, Object> row : rows) {
                Long id = ((Number) row.get("id")).longValue();
                lastId = id;

                String mobile = (String) row.get("mobile");
                String email = (String) row.get("email");
                String mobileHash = (String) row.get("mobile_hash");
                String emailHash = (String) row.get("email_hash");

                String encryptedMobile = Sm4CryptoBridge.encrypt(mobile);
                String encryptedEmail = Sm4CryptoBridge.encrypt(email);
                String newMobileHash = mobileHash != null ? mobileHash : blindIndexService.generate(mobile);
                String newEmailHash = emailHash != null ? emailHash : blindIndexService.generate(email);

                boolean mobileChanged = !equalsSafe(mobile, encryptedMobile);
                boolean emailChanged = !equalsSafe(email, encryptedEmail);
                boolean hashChanged = !equalsSafe(mobileHash, newMobileHash) || !equalsSafe(emailHash, newEmailHash);

                if (!mobileChanged && !emailChanged && !hashChanged) {
                    totalSkipped++;
                    continue;
                }

                try {
                    jdbcTemplate.update(
                            "UPDATE sys_user SET mobile = ?, email = ?, mobile_hash = ?, email_hash = ? WHERE id = ?",
                            encryptedMobile, encryptedEmail, newMobileHash, newEmailHash, id);
                    totalEncrypted++;
                } catch (Exception e) {
                    // 唯一索引冲突（同一手机号被两个账号占用）等异常不应中断整批
                    log.warn("[国密回填] 用户 {} 回填失败，已跳过: {}", id, e.getMessage());
                    totalSkipped++;
                }
            }
            log.info("[国密回填] 已处理至 id={}，本批 {} 行，累计加密 {} 行、跳过 {} 行",
                    lastId, rows.size(), totalEncrypted, totalSkipped);
        }

        log.info("[国密回填] sys_user 回填完成：加密 {} 行，跳过 {} 行", totalEncrypted, totalSkipped);
    }

    /** 空值安全的字符串比较，避免 null 触发 NPE */
    private boolean equalsSafe(String a, String b) {
        if (a == null && b == null) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return a.equals(b);
    }
}
