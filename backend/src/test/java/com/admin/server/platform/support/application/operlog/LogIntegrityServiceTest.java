package com.admin.server.platform.support.application.operlog;

import com.admin.server.platform.support.infrastructure.persistence.po.OperLogDO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 操作日志哈希链测试。
 *
 * <p>重点覆盖「写入时算的哈希」与「从库中读回后重算的哈希」必须一致。
 * 数据库 {@code oper_time} 是 {@code DATETIME}（秒级），若摘要里用了
 * 带纳秒的 {@code toString()}，读回后重算必然不同，巡检会 100% 误报。
 * 这个测试就是锁住该行为的回归闸门。</p>
 */
@DisplayName("操作日志 SM3 哈希链")
class LogIntegrityServiceTest {

    private final LogIntegrityService service = new LogIntegrityService();

    private OperLogDO sampleLog(LocalDateTime operTime) {
        OperLogDO log = new OperLogDO();
        log.setTitle("用户管理");
        log.setBusinessType(2);
        log.setMethod("com.admin.server.UserController.update()");
        log.setRequestMethod("PUT");
        log.setOperName("admin");
        log.setOperUrl("/api/system/user");
        log.setOperIp("127.0.0.1");
        log.setOperParam("{\"id\":1}");
        log.setJsonResult("{\"code\":200}");
        log.setStatus(0);
        log.setErrorMsg(null);
        log.setOperTime(operTime);
        return log;
    }

    @Test
    @DisplayName("写入带纳秒的时间与读回秒级时间，重算哈希必须一致")
    void nanoSecondsTruncatedSoVerifyPassesAfterReload() {
        // 写入时：LocalDateTime.now() 带纳秒
        LocalDateTime writeTime = LocalDateTime.of(2026, 12, 6, 1, 27, 33, 123_456_789);
        OperLogDO written = sampleLog(writeTime);
        service.seal(written, null);
        String hashAtWrite = written.getCurrHash();

        // 读回时：DATETIME 精度只到秒，纳秒被截断
        LocalDateTime reloadedTime = LocalDateTime.of(2026, 12, 6, 1, 27, 33);
        OperLogDO reloaded = sampleLog(reloadedTime);
        reloaded.setPrevHash(written.getPrevHash());
        reloaded.setCurrHash(hashAtWrite);

        assertTrue(service.verify(reloaded),
                "秒级时间重算的哈希必须与写入时一致，否则巡检会全量误报");
    }

    @Test
    @DisplayName("同一条日志的 prevHash 正确串联到链上")
    void chainLinksPrevHash() {
        OperLogDO first = sampleLog(LocalDateTime.of(2026, 12, 6, 1, 0, 0));
        service.seal(first, null);
        assertEquals(LogIntegrityService.GENESIS_HASH, first.getPrevHash(),
                "链上首条日志的 prevHash 必须是创世哈希");

        OperLogDO second = sampleLog(LocalDateTime.of(2026, 12, 6, 1, 0, 1));
        service.seal(second, first.getCurrHash());
        assertEquals(first.getCurrHash(), second.getPrevHash(),
                "第二条日志的 prevHash 必须指向上一条的 currHash");
    }

    @Test
    @DisplayName("篡改任意字段都会导致校验失败")
    void tamperedLogFailsVerification() {
        OperLogDO log = sampleLog(LocalDateTime.of(2026, 12, 6, 1, 0, 0));
        service.seal(log, null);
        assertTrue(service.verify(log));

        log.setOperName("hacker");
        assertTrue(!service.verify(log), "篡改操作人后必须校验失败");
    }

    @Test
    @DisplayName("删除中间记录会被巡检发现（prevHash 断链）")
    void deletedMiddleLogBreaksChain() {
        OperLogDO first = sampleLog(LocalDateTime.of(2026, 12, 6, 1, 0, 0));
        service.seal(first, null);
        OperLogDO second = sampleLog(LocalDateTime.of(2026, 12, 6, 1, 0, 1));
        service.seal(second, first.getCurrHash());
        OperLogDO third = sampleLog(LocalDateTime.of(2026, 12, 6, 1, 0, 2));
        service.seal(third, second.getCurrHash());

        // 模拟第二条被物理删除，只剩一、三条
        int brokenIndex = service.findFirstBrokenIndex(java.util.List.of(first, third));
        assertEquals(1, brokenIndex, "删除中间记录后应在第三条位置发现断链");
    }
}
