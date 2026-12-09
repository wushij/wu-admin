package com.admin.server.platform.security.application;

import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.crypto.BlindIndexService;
import com.admin.server.framework.security.core.crypto.Sm4CryptoBridge;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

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
    /** 回填互斥锁：多实例部署时只允许一个实例执行 */
    private static final String MIGRATION_LOCK_KEY = "lock:security:crypto-migration";

    private final JdbcTemplate jdbcTemplate;
    private final SecurityCryptoProperties securityCryptoProperties;
    private final BlindIndexService blindIndexService;
    private final RedissonClient redissonClient;

    @Override
    public void run(ApplicationArguments args) {
        if (!securityCryptoProperties.isDbEncryptEnabled()) {
            log.info("[国密回填] 字段加密开关未开启，跳过存量数据加密回填。"
                    + "如需启用：先执行 sql/migration/security_crypto_upgrade.sql，"
                    + "再把 app.security.crypto.db-encrypt-enabled 置为 true 并重启");
            return;
        }
        RLock lock = redissonClient.getLock(MIGRATION_LOCK_KEY);
        boolean locked = false;
        try {
            // 多实例同时启动时只允许一个实例回填：重复处理本身幂等，但会重复加密、重复告警，
            // 也会把「需要人工处理的脏数据」日志刷成多份。等待时间为 0，拿不到锁就跳过本轮。
            locked = lock.tryLock(0, TimeUnit.SECONDS);
            if (!locked) {
                log.info("[国密回填] 其他实例正在执行存量回填，本实例跳过");
                return;
            }
            backfillUserPii();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("[国密回填] 等待回填锁时被中断，本次跳过");
        } catch (Exception e) {
            log.error("[国密回填] 存量数据加密回填中断，可修复后重启继续: {}", e.getMessage(), e);
        } finally {
            if (locked && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    /**
     * 回填 sys_user 的手机号与邮箱。
     */
    private void backfillUserPii() {
        int totalEncrypted = 0;
        int totalPartial = 0;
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
                // 盲索引必须基于明文计算：上一次唯一键冲突可能只写入了密文，
                // 此时 mobile/email 已经是密文，直接对密文串算哈希会把错误的盲索引写进库，
                // 该账号的手机号/邮箱检索与登录将永久失效
                String newMobileHash = mobileHash != null ? mobileHash
                        : blindIndexService.generate(plaintextOf(mobile));
                String newEmailHash = emailHash != null ? emailHash
                        : blindIndexService.generate(plaintextOf(email));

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
                    // 唯一索引冲突（同一手机号/邮箱被两个账号占用）说明存在需要人工治理的脏数据。
                    boolean piiEncrypted = mobileChanged || emailChanged;
                    if (!piiEncrypted) {
                        // PII 早已是密文，只是盲索引补不上（存量重复绑定）：
                        // 再写一遍密文没有意义，等管理员修正绑定后重启会自动补上盲索引
                        log.debug("[国密回填] 用户 {} 的盲索引仍无法写入（存量重复绑定），待人工修正", id);
                        totalSkipped++;
                    } else if (tryWriteCipherWithoutBlindIndex(id, encryptedMobile, encryptedEmail)) {
                        // 盲索引写不进去就留空，但明文必须加密掉：否则该行会永久停留在明文状态，
                        // 正是加密回填要消除的风险。代价是该账号暂时无法用手机号/邮箱登录，
                        // 需要管理员在后台修正重复绑定后，重启时本任务会自动补上盲索引。
                        log.warn("[国密回填] 用户 {} 的盲索引因唯一键冲突未能写入，明文已加密；"
                                + "该账号的手机号/邮箱检索与登录将失效，需管理员修正重复绑定", id);
                        totalPartial++;
                    } else {
                        log.error("[国密回填] 用户 {} 回填失败，仍为明文，需人工处理: {}", id, e.getMessage());
                        totalSkipped++;
                    }
                }
            }
            log.info("[国密回填] 已处理至 id={}，本批 {} 行，累计完整加密 {} 行、部分完成 {} 行、跳过 {} 行",
                    lastId, rows.size(), totalEncrypted, totalPartial, totalSkipped);
        }

        log.info("[国密回填] sys_user 回填完成：完整加密 {} 行，明文已加密但盲索引缺失 {} 行，跳过 {} 行",
                totalEncrypted, totalPartial, totalSkipped);
    }

    /**
     * 取字段明文：已是密文的先解密。
     *
     * <p>盲索引只能基于明文计算。解密失败返回 {@code null}，调用方据此跳过该字段，
     * 绝不能退化为「对密文字符串算哈希」。</p>
     */
    private String plaintextOf(String storedValue) {
        if (storedValue == null || storedValue.isEmpty()) {
            return storedValue;
        }
        if (!Sm4CryptoBridge.isEncrypted(storedValue)) {
            return storedValue;
        }
        return Sm4CryptoBridge.decrypt(storedValue);
    }

    /**
     * 只写密文字段、不写盲索引。
     *
     * <p>用于唯一键冲突的场景：盲索引无法写入是数据问题，但明文必须加密掉。</p>
     */
    private boolean tryWriteCipherWithoutBlindIndex(Long id, String encryptedMobile, String encryptedEmail) {
        try {
            jdbcTemplate.update("UPDATE sys_user SET mobile = ?, email = ? WHERE id = ?",
                    encryptedMobile, encryptedEmail, id);
            return true;
        } catch (Exception e) {
            log.error("[国密回填] 用户 {} 仅写密文也失败: {}", id, e.getMessage());
            return false;
        }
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
