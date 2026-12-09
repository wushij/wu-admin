package com.admin.server.platform.security.interfaces.controller;
import lombok.RequiredArgsConstructor;

import cn.dev33.satoken.stp.StpUtil;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.core.PageResult;
import com.admin.server.common.exception.BusinessException;
import com.admin.server.common.util.BeanMappingUtils;
import com.admin.server.common.util.ClientIpUtils;
import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.platform.security.api.SecurityEventVO;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.framework.log.core.OperLogContext;
import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.platform.security.api.RiskSubjectVO;
import com.admin.server.platform.security.application.AntiBotRiskService;
import com.admin.server.platform.security.application.RiskAlertNotifier;
import com.admin.server.platform.security.application.RiskSubjectPage;
import com.admin.server.platform.security.application.SecurityEventService;
import com.admin.server.platform.security.application.port.SecurityUserPort;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 安全审计与行为风控 Controller。
 */
@Tag(name = "安全审计与行为风控")
@RestController
@RequestMapping("/system/security")
public class SecurityRiskController {

    private final SecurityEventService securityEventService;

    private final AntiBotRiskService antiBotRiskService;

    private final RiskAlertNotifier riskAlertNotifier;

    private final SecurityUserPort securityUserPort;

    @Autowired
    public SecurityRiskController(SecurityEventService securityEventService,
                                  AntiBotRiskService antiBotRiskService,
                                  ObjectProvider<RiskAlertNotifier> riskAlertNotifierProvider,
                                  ObjectProvider<SecurityUserPort> securityUserPortProvider) {
        this.securityEventService = securityEventService;
        this.antiBotRiskService = antiBotRiskService;
        this.riskAlertNotifier = riskAlertNotifierProvider != null ? riskAlertNotifierProvider.getIfAvailable() : null;
        this.securityUserPort = securityUserPortProvider != null ? securityUserPortProvider.getIfAvailable() : null;
    }

    /** 兼容既有 3 参单测构造器 */
    public SecurityRiskController(SecurityEventService securityEventService,
                                  AntiBotRiskService antiBotRiskService,
                                  ObjectProvider<RiskAlertNotifier> riskAlertNotifierProvider) {
        this(securityEventService, antiBotRiskService, riskAlertNotifierProvider, null);
    }

    /** 兼容既有 2 参单测构造器 */
    public SecurityRiskController(SecurityEventService securityEventService,
                                  AntiBotRiskService antiBotRiskService) {
        this(securityEventService, antiBotRiskService, null, null);
    }

    @Operation(summary = "获取安全拦截事件列表")
    @GetMapping("/events")
    @RequirePermission("system:security:query")
    public CommonResult<PageResult<SecurityEventVO>> listEvents(
            @RequestParam(defaultValue = "1") Integer pageNo,
            @RequestParam(defaultValue = "10") Integer pageSize,
            @RequestParam(required = false) String ipaddr,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String action) {
        Page<SecurityEventVO> page = securityEventService.getPage(pageNo, pageSize, ipaddr, eventType, action);
        return CommonResult.success(PageResult.of(page.getRecords(), page.getTotal()));
    }

    @Operation(summary = "获取安全拦截大盘统计数据")
    @GetMapping("/stats")
    @RequirePermission("system:security:query")
    public CommonResult<Map<String, Object>> getStats() {
        return CommonResult.success(securityEventService.getDashboardStats());
    }

    @Operation(summary = "获取当前处于封禁中的风险名单")
    @GetMapping("/risk-list")
    @RequirePermission("system:security:query")
    public CommonResult<List<RiskSubjectVO>> getRiskList() {
        return CommonResult.success(antiBotRiskService.getActiveRiskList());
    }

    @Operation(summary = "风险主体分页列表（含未封禁的高风险主体）")
    @GetMapping("/risk-subjects")
    @RequirePermission("system:security:query")
    public CommonResult<PageResult<RiskSubjectVO>> listRiskSubjects(
            @RequestParam(defaultValue = "1") Integer pageNo,
            @RequestParam(defaultValue = "10") Integer pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer level,
            @RequestParam(required = false) Boolean blocked) {
        RiskSubjectPage page = antiBotRiskService.getRiskSubjectPage(pageNo, pageSize, keyword, level, blocked);
        return CommonResult.success(PageResult.of(page.records(), page.total()));
    }

    @Operation(summary = "查询风险主体最近的安全事件")
    @GetMapping("/risk-subject/events")
    @RequirePermission("system:security:query")
    public CommonResult<List<SecurityEventVO>> recentEvents(
            @RequestParam String principal,
            @RequestParam(defaultValue = "20") Integer limit) {
        return CommonResult.success(BeanMappingUtils.copyListProperties(
                antiBotRiskService.getRecentEvents(principal, limit), SecurityEventVO.class));
    }

    @Operation(summary = "获取风险主体当前分数与等级")
    @GetMapping("/risk-subject/score")
    @RequirePermission("system:security:query")
    public CommonResult<Map<String, Object>> riskScore(@RequestParam String principal) {
        int score = antiBotRiskService.getRiskScore(principal);
        var level = antiBotRiskService.getRiskLevel(principal);
        return CommonResult.success(Map.of(
                "principal", principal,
                "score", score,
                "level", level.getCode(),
                "levelText", level.getText()
        ));
    }

    /** 手动封禁最长允许时长：365 天（秒） */
    private static final long MAX_MANUAL_BLOCK_SECONDS = 365L * 86400L;

    @Log(title = "安全风控", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "一键解除主体封禁")
    @PostMapping("/unblock")
    @RequirePermission("system:security:unblock")
    public CommonResult<Boolean> unblock(@RequestParam String principal,
                                         @RequestParam(defaultValue = "true") Boolean resetRisk,
                                         HttpServletRequest request) {
        RiskPrincipal target = resolveManualTarget(principal, "解封主体格式非法，请输入有效 IP、用户名或 user:<用户ID>");
        antiBotRiskService.unblockPrincipal(target.key(), Boolean.TRUE.equals(resetRisk));
        String displayTarget = formatAuditSubject(target);
        OperLogContext.setAction("解除封禁主体「" + displayTarget + "」"
                + (Boolean.TRUE.equals(resetRisk) ? "，并清零风险分" : "，保留风险分"));
        String operatorIp = ClientIpUtils.resolve(request);
        antiBotRiskService.recordManualAudit(target.key(), operatorIp, "MANUAL_UNBLOCK", "WARNING",
                request.getRequestURI(), request.getHeader("User-Agent"),
                "管理员手动解除封禁（" + displayTarget + "，resetRisk=" + Boolean.TRUE.equals(resetRisk) + "）");
        return CommonResult.success(true);
    }

    @Log(title = "安全风控", businessType = Log.BusinessType.INSERT)
    @Operation(summary = "手动封禁主体")
    @PostMapping("/block")
    @RequirePermission("system:security:block")
    public CommonResult<Boolean> block(@RequestParam String principal,
                                       @RequestParam(defaultValue = "3600") Long durationSeconds,
                                       @RequestParam(defaultValue = "管理员手动封禁") String reason,
                                       HttpServletRequest request) {
        RiskPrincipal target = resolveManualTarget(principal, "待封禁主体格式非法，请输入有效 IP、用户名或 user:<用户ID>");
        long safeDuration = durationSeconds == null ? 3600L : durationSeconds;
        if (safeDuration < 60L || safeDuration > MAX_MANUAL_BLOCK_SECONDS) {
            throw new BusinessException(400, "封禁时长须在 60 秒至 365 天之间");
        }
        // 防自封保护（经 RiskPrincipal.normalize 归一化 IPv6 / ::1 / ::ffff:127.0.0.1）：
        // 禁止封禁当前登录管理员账号或当前访问 IP，避免手滑将自己锁在后台门外
        String currentIp = ClientIpUtils.resolve(request);
        Long currentUserId = resolveCurrentUserId();
        if (target.isUser() && currentUserId != null && currentUserId.equals(target.userId())) {
            throw new BusinessException(400, "禁止封禁当前登录账号，避免将自己锁出后台");
        }
        if (!target.isUser() && currentIp != null && currentIp.equalsIgnoreCase(target.ip())) {
            throw new BusinessException(400, "禁止封禁当前访问 IP（" + currentIp + "），避免将自己锁出后台");
        }
        if (!target.isUser() && antiBotRiskService.isIpWhitelisted(target.ip())) {
            throw new BusinessException(400, "目标 IP（" + target.ip() + "）处于风控白名单中，请先从白名单移除后再封禁");
        }
        String effectiveReason = (reason == null || reason.isBlank()) ? "管理员手动封禁" : reason.trim();
        antiBotRiskService.blockPrincipal(target.key(), safeDuration, effectiveReason);
        String displayTarget = formatAuditSubject(target);
        OperLogContext.setAction("封禁主体「" + displayTarget + "」，时长 " + safeDuration
                + " 秒，原因：" + effectiveReason);
        antiBotRiskService.recordManualAudit(target.key(), currentIp, "MANUAL_BLOCK", "FORBIDDEN",
                request.getRequestURI(), request.getHeader("User-Agent"),
                effectiveReason + "（" + displayTarget + "，时长 " + safeDuration + " 秒）");
        return CommonResult.success(true);
    }

    /**
     * 解析手动封禁/解封目标主体：优先识别标准 IP 与 {@code user:<id>}；
     * 若不带显式前缀且非合法 IP，则尝试按精确用户名映射为 {@code user:<id>}。
     */
    private RiskPrincipal resolveManualTarget(String rawPrincipal, String invalidMsg) {
        String trimmed = rawPrincipal == null ? "" : rawPrincipal.trim();
        if (trimmed.isEmpty()) {
            throw new BusinessException(400, invalidMsg);
        }
        if (RiskPrincipal.isValidManualTarget(trimmed)) {
            return RiskPrincipal.normalize(trimmed, null);
        }
        if (trimmed.startsWith(RiskPrincipal.TYPE_USER + ":") || trimmed.startsWith(RiskPrincipal.TYPE_IP + ":")) {
            throw new BusinessException(400, invalidMsg);
        }
        if (securityUserPort != null) {
            try {
                SecurityUserPort.UserInfo user = securityUserPort.findByUsername(trimmed);
                if (user != null && user.id() != null && user.id() > 0) {
                    return RiskPrincipal.ofUser(user.id(), null);
                }
            } catch (Exception ignored) {
                // 查询失败按未命中处理，避免泄漏内部异常细节
            }
        }
        throw new BusinessException(400, invalidMsg);
    }

    /**
     * 格式化审计日志主体展示：账号主体附带用户名（如 {@code zhangsan（user:2）}），方便在操作日志与审计中检索。
     */
    private String formatAuditSubject(RiskPrincipal target) {
        if (!target.isUser() || target.userId() == null || securityUserPort == null) {
            return target.key();
        }
        try {
            Map<Long, SecurityUserPort.UserInfo> users = securityUserPort.getUsers(List.of(target.userId()));
            SecurityUserPort.UserInfo user = users == null ? null : users.get(target.userId());
            if (user != null) {
                String label = (user.username() != null && !user.username().isBlank())
                        ? user.username()
                        : user.nickname();
                if (label != null && !label.isBlank()) {
                    return label + "（" + target.key() + "）";
                }
            }
        } catch (Exception ignored) {
            // 用户查询异常时优雅回退到 user:<id>
        }
        return target.key();
    }

    private Long resolveCurrentUserId() {
        try {
            return StpUtil.isLogin() ? StpUtil.getLoginIdAsLong() : null;
        } catch (Exception e) {
            return null;
        }
    }

    @Log(title = "安全风控", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "删除安全事件")
    @DeleteMapping("/events/{id}")
    @RequirePermission("system:security:delete")
    public CommonResult<Boolean> delete(@PathVariable Long id) {
        securityEventService.delete(id);
        return CommonResult.success(true);
    }

    @Log(title = "安全风控", businessType = Log.BusinessType.DELETE, isSaveRequestData = false)
    @Operation(summary = "清空安全事件日志")
    @DeleteMapping("/events/clear")
    @RequirePermission("system:security:clear")
    public CommonResult<Boolean> clear() {
        securityEventService.clear();
        return CommonResult.success(true);
    }

    @Log(title = "安全风控", businessType = Log.BusinessType.OTHER, isSaveRequestData = false)
    @Operation(summary = "测试安全告警 Webhook 连通性")
    @PostMapping("/test-webhook")
    @RequirePermission("system:config:update")
    public CommonResult<Boolean> testWebhook(@RequestBody(required = false) Map<String, String> body) {
        if (riskAlertNotifier == null) {
            throw new BusinessException(500, "告警推送服务暂不可用");
        }
        String webhookUrl = body != null ? body.get("webhookUrl") : null;
        riskAlertNotifier.sendTestAlert(webhookUrl);
        return CommonResult.success(true);
    }
}
