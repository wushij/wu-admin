package com.admin.server.platform.support.infrastructure.task;
import lombok.RequiredArgsConstructor;

import com.admin.server.platform.support.application.operlog.LogAnchorService;
import com.admin.server.platform.support.infrastructure.persistence.mapper.OperLogAnchorMapper;
import com.admin.server.platform.support.infrastructure.persistence.po.OperLogAnchorDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 操作日志 SM2 链锚定时任务。
 *
 * <p>由 Quartz 调用 {@code systemJobTask.sealOperLogAnchors} / {@code verifyOperLogAnchors}，
 * 也可在管理端手动触发封锚。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LogAnchorTask {

    private final LogAnchorService logAnchorService;

    private final OperLogAnchorMapper operLogAnchorMapper;

    /**
     * 为新增日志封锚。
     * <p>没有新增日志时直接返回，不产生空锚。</p>
     */
    public void seal() {
        OperLogAnchorDO anchor = logAnchorService.sealLatest(1);
        if (anchor == null) {
            log.info("[日志链锚] 无新增日志，跳过本次封锚");
            return;
        }
        log.info("[日志链锚] 定时封锚完成 anchorNo={}, 区间={}~{}, 条数={}",
                anchor.getAnchorNo(), anchor.getStartLogId(), anchor.getEndLogId(), anchor.getLogCount());
    }

    /**
     * 全量巡检：逐条验签并校验区间哈希链，发现异常立即告警。
     *
     * <p>链锚数量按天增长（每天一条），一次全量遍历的代价可接受；
     * 若未来锚量级增长，应改为按时间窗口增量巡检。</p>
     */
    public void verifyAll() {
        List<OperLogAnchorDO> anchors = operLogAnchorMapper.selectList(
                new LambdaQueryWrapper<OperLogAnchorDO>()
                        .eq(OperLogAnchorDO::getDeleted, 0)
                        .orderByAsc(OperLogAnchorDO::getId));
        if (anchors.isEmpty()) {
            log.info("[日志链锚] 暂无链锚，跳过巡检");
            return;
        }
        int failed = 0;
        for (OperLogAnchorDO anchor : anchors) {
            try {
                LogAnchorService.AnchorVerifyResult result = logAnchorService.verify(anchor.getId());
                if (!result.passed()) {
                    failed++;
                    log.error("[日志链锚] 巡检失败 anchorNo={}, 签名有效={}, 链完整={}, 原因={}",
                            anchor.getAnchorNo(), result.signatureValid(), result.chainValid(), result.message());
                }
            } catch (Exception e) {
                failed++;
                log.error("[日志链锚] 巡检异常 anchorNo={}: {}", anchor.getAnchorNo(), e.getMessage());
            }
        }
        if (failed > 0) {
            log.error("[日志链锚] 巡检完成：共 {} 条锚，{} 条异常，请立即排查", anchors.size(), failed);
        } else {
            log.info("[日志链锚] 巡检完成：共 {} 条锚，全部通过", anchors.size());
        }
    }
}
