package com.admin.server.platform.support.application.operlog.impl;
import lombok.RequiredArgsConstructor;

import com.admin.server.common.core.PageResult;
import com.admin.server.common.exception.BusinessException;
import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.util.Sm2Util;
import com.admin.server.platform.support.application.operlog.LogAnchorService;
import com.admin.server.platform.support.application.operlog.LogIntegrityService;
import com.admin.server.platform.support.infrastructure.persistence.mapper.OperLogAnchorMapper;
import com.admin.server.platform.support.infrastructure.persistence.mapper.OperLogMapper;
import com.admin.server.platform.support.infrastructure.persistence.po.OperLogAnchorDO;
import com.admin.server.platform.support.infrastructure.persistence.po.OperLogDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 操作日志 SM2 链锚服务实现。
 *
 * <p><b>并发控制：</b>封锚是「读最后一条锚 → 取新增日志 → 签名 → 写锚」的复合操作，
 * 并发执行会让两个锚覆盖同一段日志。这里用进程内同步块串行化；当前项目为单实例部署，
 * 与日志哈希链的串行化策略保持一致。</p>
 *
 * <p><b>性能：</b>封锚只查区间首尾两条记录，不遍历全量日志；验签时才分批拉取区间，
 * 每批 1000 条，避免大区间一次进内存。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LogAnchorServiceImpl implements LogAnchorService {

    /** 封锚串行化锁，与日志链写入保持同一部署假设（单实例） */
    private static final Object ANCHOR_LOCK = new Object();

    /** 验签时每批读取的日志条数 */
    private static final int VERIFY_BATCH_SIZE = 1000;

    private final OperLogAnchorMapper operLogAnchorMapper;

    private final OperLogMapper operLogMapper;

    private final LogIntegrityService logIntegrityService;

    private final SecurityCryptoProperties securityCryptoProperties;

    @Override
    public OperLogAnchorDO sealLatest(int anchorType) {
        synchronized (ANCHOR_LOCK) {
            OperLogAnchorDO lastAnchor = operLogAnchorMapper.selectOne(
                    new LambdaQueryWrapper<OperLogAnchorDO>()
                            .orderByDesc(OperLogAnchorDO::getEndLogId)
                            .last("LIMIT 1"));
            long lastEndLogId = lastAnchor == null || lastAnchor.getEndLogId() == null
                    ? 0L : lastAnchor.getEndLogId();

            OperLogDO first = findFirstVerifiableLog(lastEndLogId);
            if (first == null) {
                return null;
            }
            // 终点取「可校验」的最后一条，同时统计可校验条数：
            // 历史脏数据（哈希算法修复前的记录）会被跳过而不是中断扫描，
            // 但 logCount 必须与验签时实际能通过校验的条数一致。
            VerifiableSpan span = findLastVerifiableLog(first.getId());
            if (span.last() == null) {
                return null;
            }
            OperLogDO last = span.last();
            long logCount = span.count();

            String anchorNo = UUID.randomUUID().toString().replace("-", "");
            // 签名走专用私钥（未配置专用私钥时才沿用解密私钥），不与信封解密共用一把
            SecurityCryptoProperties.Sm2SigningKey signingKey = securityCryptoProperties.resolveSm2SigningKey();
            String privateKey = signingKey.privateKeyHex();
            int keyVersion = signingKey.keyVersion();

            String signContent = buildSignContent(anchorNo, first.getId(), last.getId(),
                    first.getPrevHash(), last.getCurrHash(), logCount);
            String signature;
            try {
                signature = Sm2Util.signHex(privateKey.trim(),
                        signContent.getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
                throw new IllegalStateException("SM2 链锚签名失败: " + e.getMessage(), e);
            }

            OperLogAnchorDO anchor = new OperLogAnchorDO();
            anchor.setAnchorNo(anchorNo);
            anchor.setStartLogId(first.getId());
            anchor.setEndLogId(last.getId());
            anchor.setStartHash(nullSafe(first.getPrevHash()));
            anchor.setEndHash(nullSafe(last.getCurrHash()));
            anchor.setLogCount((int) logCount);
            anchor.setSm2Signature(signature);
            anchor.setSm2KeyVersion(keyVersion);
            anchor.setAnchorType(anchorType);
            anchor.setCreateTime(LocalDateTime.now());
            anchor.setUpdateTime(LocalDateTime.now());
            anchor.setDeleted(0);
            operLogAnchorMapper.insert(anchor);

            log.info("[日志链锚] 封锚成功 anchorNo={}, 区间={}~{}, 条数={}, keyVersion={}",
                    anchorNo, first.getId(), last.getId(), logCount, keyVersion);
            return anchor;
        }
    }

    @Override
    public PageResult<OperLogAnchorDO> page(Integer pageNo, Integer pageSize) {
        Page<OperLogAnchorDO> pageParam = new Page<>(pageNo, pageSize);
        Page<OperLogAnchorDO> result = operLogAnchorMapper.selectPage(pageParam,
                new LambdaQueryWrapper<OperLogAnchorDO>()
                        .eq(OperLogAnchorDO::getDeleted, 0)
                        .orderByDesc(OperLogAnchorDO::getCreateTime));
        return PageResult.of(result.getRecords(), result.getTotal());
    }

    @Override
    public AnchorVerifyResult verify(Long anchorId) {
        OperLogAnchorDO anchor = operLogAnchorMapper.selectById(anchorId);
        if (anchor == null || Objects.equals(anchor.getDeleted(), 1)) {
            throw new BusinessException(404, "链锚不存在");
        }
        boolean signatureValid = verifySignature(anchor);
        boolean chainValid = verifyChain(anchor);
        String message;
        if (!signatureValid) {
            message = "SM2 签名校验失败：链锚内容已被篡改或密钥版本不匹配";
        } else if (!chainValid) {
            message = "区间哈希链断裂：存在日志被修改或删除";
        } else {
            message = "校验通过：签名有效，区间哈希链完整";
        }
        return new AnchorVerifyResult(signatureValid, chainValid, message);
    }

    @Override
    public boolean verifySignature(OperLogAnchorDO anchor) {
        if (anchor == null || !StringUtils.hasText(anchor.getSm2Signature())) {
            return false;
        }
        String signContent = buildSignContent(anchor.getAnchorNo(), anchor.getStartLogId(),
                anchor.getEndLogId(), anchor.getStartHash(), anchor.getEndHash(),
                anchor.getLogCount() == null ? 0L : anchor.getLogCount().longValue());
        byte[] contentBytes = signContent.getBytes(StandardCharsets.UTF_8);
        for (String publicKey : resolvePublicKeys(anchor.getSm2KeyVersion())) {
            if (StringUtils.hasText(publicKey) && Sm2Util.verifyHex(publicKey, contentBytes, anchor.getSm2Signature())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 从 {@code afterId} 之后找到第一条哈希重算可校验的日志。
     *
     * <p>历史日志可能因算法修复前的纳秒截断问题导致重算失败，这类记录不能作为锚起点。</p>
     */
    private OperLogDO findFirstVerifiableLog(long afterId) {
        long cursor = afterId + 1;
        while (true) {
            List<OperLogDO> batch = operLogMapper.selectList(new LambdaQueryWrapper<OperLogDO>()
                    .ge(OperLogDO::getId, cursor)
                    .isNotNull(OperLogDO::getCurrHash)
                    .orderByAsc(OperLogDO::getId)
                    .last("LIMIT " + VERIFY_BATCH_SIZE));
            if (batch.isEmpty()) {
                return null;
            }
            for (OperLogDO current : batch) {
                if (logIntegrityService.verify(current)) {
                    return current;
                }
            }
            cursor = batch.get(batch.size() - 1).getId() + 1;
        }
    }

    /**
     * 从 {@code startId} 开始找到最后一条可校验的日志，并统计可校验条数。
     *
     * <p>历史脏数据（哈希算法修复前的记录）会被跳过而不是中断扫描：
     * 否则一条脏数据就会让后续所有正常日志永远无法纳入链锚。
     * 「跳过」不等于放行——验签时用 logCount 做条数校验，
     * 把某条正常日志改成不可校验会让条数减少，同样会被发现。</p>
     */
    private VerifiableSpan findLastVerifiableLog(long startId) {
        long cursor = startId;
        OperLogDO last = null;
        long count = 0;
        while (true) {
            List<OperLogDO> batch = operLogMapper.selectList(new LambdaQueryWrapper<OperLogDO>()
                    .ge(OperLogDO::getId, cursor)
                    .isNotNull(OperLogDO::getCurrHash)
                    .orderByAsc(OperLogDO::getId)
                    .last("LIMIT " + VERIFY_BATCH_SIZE));
            if (batch.isEmpty()) {
                return new VerifiableSpan(last, count);
            }
            for (OperLogDO current : batch) {
                if (logIntegrityService.verify(current)) {
                    last = current;
                    count++;
                }
            }
            cursor = batch.get(batch.size() - 1).getId() + 1;
        }
    }

    /** 可校验区间：最后一条可校验日志与其条数 */
    private record VerifiableSpan(OperLogDO last, long count) {}

    /**
     * 校验区间内哈希链：
     * <ol>
     *   <li>首条可校验日志的 {@code prevHash} 必须等于链锚记录的 {@code startHash}；</li>
     *   <li>区间内任意相邻记录必须严格满足 {@code current.prevHash == previous.currHash}
     *       （即使遇到算法修复前的历史脏数据，其写入时形成的指针链仍连续，严禁跳过连续性检查，
     *       防止攻击者单行篡改并重算该行 {@code currHash} 绕过校验）；</li>
     *   <li>可校验日志条数必须等于链锚记录的 {@code logCount}；</li>
     *   <li>末条可校验日志的 {@code currHash} 必须等于链锚记录的 {@code endHash}。</li>
     * </ol>
     */
    private boolean verifyChain(OperLogAnchorDO anchor) {
        if (anchor.getStartLogId() == null || anchor.getEndLogId() == null) {
            return false;
        }
        long cursor = anchor.getStartLogId();
        OperLogDO lastVerified = null;
        String expectedPrevHash = null;
        long verifiedCount = 0;
        while (cursor <= anchor.getEndLogId()) {
            List<OperLogDO> batch = operLogMapper.selectList(new LambdaQueryWrapper<OperLogDO>()
                    .ge(OperLogDO::getId, cursor)
                    .le(OperLogDO::getId, anchor.getEndLogId())
                    .isNotNull(OperLogDO::getCurrHash)
                    .orderByAsc(OperLogDO::getId)
                    .last("LIMIT " + VERIFY_BATCH_SIZE));
            if (batch.isEmpty()) {
                break;
            }
            for (OperLogDO current : batch) {
                if (expectedPrevHash == null) {
                    if (!logIntegrityService.verify(current)) {
                        continue;
                    }
                    if (!Objects.equals(nullSafe(anchor.getStartHash()), nullSafe(current.getPrevHash()))) {
                        return false;
                    }
                    expectedPrevHash = nullSafe(current.getCurrHash());
                    lastVerified = current;
                    verifiedCount++;
                    continue;
                }
                if (!Objects.equals(expectedPrevHash, nullSafe(current.getPrevHash()))) {
                    return false;
                }
                expectedPrevHash = nullSafe(current.getCurrHash());
                if (logIntegrityService.verify(current)) {
                    lastVerified = current;
                    verifiedCount++;
                }
            }
            cursor = batch.get(batch.size() - 1).getId() + 1;
        }
        long expectedCount = anchor.getLogCount() == null ? 0L : anchor.getLogCount();
        return lastVerified != null
                && verifiedCount == expectedCount
                && Objects.equals(nullSafe(anchor.getEndHash()), nullSafe(lastVerified.getCurrHash()));
    }

    /**
     * 链锚签名内容：编号 + 区间 + 首尾哈希 + 条数。
     * <p>字段顺序与分隔符一经上线不可更改，否则历史链锚全部验签失败。</p>
     */
    private String buildSignContent(String anchorNo, Long startLogId, Long endLogId,
                                    String startHash, String endHash, long logCount) {
        return nullSafe(anchorNo) + "|" + startLogId + "|" + endLogId + "|"
                + nullSafe(startHash) + "|" + nullSafe(endHash) + "|" + logCount;
    }

    /**
     * 解析链锚版本号对应的候选公钥。
     *
     * <p>启用签名专用私钥后，新封存的链锚用签名公钥验签；启用之前封存的旧链锚
     * 仍按当时的解密密钥版本验签。两种版本号各自递增，数值可能恰好相同，
     * 所以同一版本号可能对应两把公钥：依次尝试，任一通过即视为签名有效。</p>
     */
    private List<String> resolvePublicKeys(Integer keyVersion) {
        int version = keyVersion == null || keyVersion <= 0 ? 1 : keyVersion;
        List<String> publicKeys = new ArrayList<>(2);
        SecurityCryptoProperties.Sm2SigningKey signingKey = resolveDedicatedSigningKey();
        if (signingKey != null && signingKey.keyVersion() == version) {
            try {
                publicKeys.add(Sm2Util.derivePublicKeyHex(signingKey.privateKeyHex()));
            } catch (Exception e) {
                log.warn("[日志链锚] 无法解析签名专用密钥的 SM2 公钥: {}", e.getMessage());
            }
        }
        try {
            publicKeys.add(Sm2Util.derivePublicKeyHex(securityCryptoProperties.resolveSm2PrivateKey(version)));
        } catch (Exception e) {
            log.warn("[日志链锚] 无法解析 v{} 的 SM2 公钥: {}", version, e.getMessage());
        }
        return publicKeys;
    }

    /** 已配置的签名专用私钥；未配置（或两把私钥都缺失）时返回 null */
    private SecurityCryptoProperties.Sm2SigningKey resolveDedicatedSigningKey() {
        try {
            SecurityCryptoProperties.Sm2SigningKey signingKey = securityCryptoProperties.resolveSm2SigningKey();
            return signingKey != null && signingKey.dedicated() ? signingKey : null;
        } catch (IllegalStateException e) {
            // 验签只关心「签名是否有效」，私钥未配置按无法验签处理，不向上抛
            return null;
        }
    }

    private String nullSafe(String value) {
        return value == null ? "" : value;
    }
}
