package com.admin.server.platform.support.application.operlog;

import com.admin.server.framework.security.core.util.Sm3HmacUtil;
import com.admin.server.platform.support.infrastructure.persistence.po.OperLogDO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * 操作日志完整性服务：基于国密 SM3 杂凑链的防篡改与巡检。
 *
 * <p><b>为什么需要：</b>操作日志是事后追责的唯一依据。如果攻击者拿到数据库写权限，
 * 可以直接删改日志来掩盖痕迹。单纯的日志表没有任何自证能力。</p>
 *
 * <p><b>哈希链的做法：</b>每条日志记录两个哈希：
 * <ul>
 *   <li>{@code prevHash}：上一条日志的 {@code currHash}；</li>
 *   <li>{@code currHash}：{@code SM3(prevHash || 本条关键字段)}。</li>
 * </ul>
 * 这样所有日志串成一条链。篡改任意一条都会让它自己的 {@code currHash} 与重算值不符；
 * 删除中间某条会让后续记录的 {@code prevHash} 指向不存在的哈希。
 * 两种攻击都能被巡检发现。</p>
 *
 * <p><b>边界说明：</b>本实现保护的是「篡改与删除的可发现性」，不防「整链重算」。
 * 要防整链重算，需要把链头锚定到外部不可变存储（如定期把链头哈希写入对象存储、
 * 或做 SM2 链锚签章）。链锚能力可按需在此扩展。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LogIntegrityService {

    /** 创世哈希：链上第一条日志的 prevHash */
    public static final String GENESIS_HASH = "0".repeat(64);

    /**
     * 操作时间参与摘要时的固定格式（秒级）。
     *
     * <p>必须与数据库 {@code DATETIME}（0 位小数秒）精度一致，
     * 否则写入时的内存对象与读回的对象会算出不同摘要。</p>
     */
    private static final java.time.format.DateTimeFormatter TIME_FORMATTER =
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 为待写入的日志计算链哈希。
     *
     * <p>调用方需传入链上最新一条日志的 currHash 作为 prevHash；
     * 若链为空则使用创世哈希。</p>
     *
     * @param operLog      待写入的日志（会被就地填充 prevHash / currHash）
     * @param latestHash   链上最新哈希，可为 null
     */
    public void seal(OperLogDO operLog, String latestHash) {
        if (operLog == null) {
            return;
        }
        // MySQL DATETIME(0) 对小数秒是「四舍五入」而不是截断：
        // 18:01:37.999 落库后读回是 18:01:38，若哈希按 .999 的截断值计算，
        // 读回重算必然不一致。这里先把内存对象截断到整秒，保证写入值与落库值一致。
        if (operLog.getOperTime() != null) {
            operLog.setOperTime(operLog.getOperTime().withNano(0));
        }
        String prev = (latestHash == null || latestHash.isBlank()) ? GENESIS_HASH : latestHash;
        operLog.setPrevHash(prev);
        operLog.setCurrHash(computeHash(operLog, prev));
    }

    /**
     * 校验单条日志的链哈希是否正确。
     *
     * @param operLog 日志记录
     * @return 哈希一致返回 true
     */
    public boolean verify(OperLogDO operLog) {
        if (operLog == null || operLog.getCurrHash() == null) {
            return false;
        }
        String expected = computeHash(operLog, operLog.getPrevHash());
        return Sm3HmacUtil.constantTimeEqualsHex(expected, operLog.getCurrHash());
    }

    /**
     * 巡检一段日志的链完整性。
     *
     * <p>日志需按 id 升序传入。检查两件事：
     * <ol>
     *   <li>每条记录的 currHash 与重算值一致（未被篡改）；</li>
     *   <li>每条记录的 prevHash 等于上一条的 currHash（未被删除）。</li>
     * </ol></p>
     *
     * @param logs 按 id 升序排列的日志
     * @return 第一个异常点的索引；全部通过返回 -1
     */
    public int findFirstBrokenIndex(List<OperLogDO> logs) {
        if (logs == null || logs.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < logs.size(); i++) {
            OperLogDO current = logs.get(i);
            // 1. 内容是否被篡改
            if (!verify(current)) {
                return i;
            }
            // 2. 是否与上一条断链（首条除外，首条的 prevHash 允许为创世哈希或空）
            if (i > 0) {
                String previousHash = logs.get(i - 1).getCurrHash();
                if (!Objects.equals(previousHash, current.getPrevHash())) {
                    return i;
                }
            }
        }
        return -1;
    }

    /**
     * 计算链哈希。
     *
     * <p>参与计算的字段选取「能定位到具体操作」的最小集合：
     * 标题、业务类型、方法、操作人、URL、IP、请求参数、响应结果、状态、操作时间。
     * 不包含自增 id（插入前未知）与耗时（非审计关键项）。</p>
     *
     * <p><b>操作时间必须格式化到秒：</b>{@code LocalDateTime.now()} 带纳秒，
     * {@code toString()} 会输出 {@code 2026-12-06T01:27:33.123456789}；
     * 而 {@code sys_oper_log.oper_time} 是 {@code DATETIME}（0 位小数秒），
     * 存库时毫秒与纳秒被截断，读回变成 {@code 2026-12-06T01:27:33}。
     * 若直接用 {@code toString()} 参与摘要，重算结果必然与写入时不同，
     * 巡检会 100% 误报「日志被篡改」。这里统一用秒级格式，保证写入与校验口径一致。</p>
     */
    private String computeHash(OperLogDO log, String prevHash) {
        StringBuilder sb = new StringBuilder(256);
        sb.append(prevHash == null ? GENESIS_HASH : prevHash).append('|')
                .append(nullSafe(log.getTitle())).append('|')
                .append(nullSafe(log.getBusinessType())).append('|')
                .append(nullSafe(log.getMethod())).append('|')
                .append(nullSafe(log.getRequestMethod())).append('|')
                .append(nullSafe(log.getOperName())).append('|')
                .append(nullSafe(log.getOperUrl())).append('|')
                .append(nullSafe(log.getOperIp())).append('|')
                .append(nullSafe(log.getOperParam())).append('|')
                .append(nullSafe(log.getJsonResult())).append('|')
                .append(nullSafe(log.getStatus())).append('|')
                .append(nullSafe(log.getErrorMsg())).append('|')
                .append(formatOperTime(log.getOperTime()));
        return Sm3HmacUtil.digestHex(sb.toString());
    }

    /**
     * 把操作时间格式化为秒级字符串，与数据库 {@code DATETIME} 精度对齐。
     *
     * <p>统一截断到秒是刻意为之：写库前的内存对象与从库中读回的对象必须产生
     * 完全相同的字符串，否则哈希链无法自校验。</p>
     */
    private String formatOperTime(java.time.LocalDateTime operTime) {
        return operTime == null ? "" : operTime.format(TIME_FORMATTER);
    }

    private String nullSafe(Object value) {
        return value == null ? "" : value.toString();
    }
}
