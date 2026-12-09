package com.admin.server.platform.iam.interfaces.controller;
import lombok.RequiredArgsConstructor;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.util.StrUtil;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.util.ClientIpUtils;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.common.exception.BusinessException;
import com.admin.server.framework.security.core.Sm2EnvelopeService;
import com.admin.server.framework.security.core.service.SessionKeyManager;
import com.admin.server.framework.websocket.WsTicketService;
import com.admin.server.platform.iam.interfaces.vo.EmailCodeReqVO;
import com.admin.server.platform.iam.interfaces.vo.ForgotPasswordCheckReqVO;
import com.admin.server.platform.iam.interfaces.vo.ForgotPasswordResetReqVO;
import com.admin.server.platform.iam.interfaces.vo.ForgotPasswordSmsCodeReqVO;
import com.admin.server.platform.iam.interfaces.vo.LoginReqVO;
import com.admin.server.platform.iam.interfaces.vo.RegisterReqVO;
import com.admin.server.platform.iam.interfaces.vo.SmsCodeReqVO;
import com.admin.server.platform.iam.interfaces.vo.SmsCodeVerifyReqVO;
import com.admin.server.platform.iam.interfaces.vo.SliderVerifyReqVO;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;
import com.admin.server.platform.iam.application.auth.AuthForgotPasswordService;
import com.admin.server.platform.iam.application.auth.AuthService;
import com.admin.server.platform.config.api.AuthConfigPort;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Tag(name = "认证管理")
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    /** 会话签名密钥 Redis 前缀，TTL 默认 24 小时，以系统配置 sessionSignExpireHours 为准 */
    private static final String SESSION_SIGN_KEY_PREFIX = "security:session-sign:";
    /** 会话 SM4 加密密钥 Redis 前缀，TTL 与签名密钥相同 */
    private static final String SESSION_SM4_KEY_PREFIX = "security:session-sm4:";
    /** clientId 合法字符校验（32~64位十六进制或 UUID 格式） */
    private static final int CLIENT_ID_MIN_LEN = 8;
    private static final int CLIENT_ID_MAX_LEN = 128;

    private final AuthService authService;
    private final AuthForgotPasswordService authForgotPasswordService;
    private final AuthConfigPort authConfigPort;
    private final SessionKeyManager sessionKeyManager;
    private final com.admin.server.framework.security.core.service.VerificationCodeGuard verificationCodeGuard;
    private final com.admin.server.framework.security.core.Sm2EnvelopeService sm2EnvelopeService;
    private final WsTicketService wsTicketService;

    @Operation(summary = "获取验证码")
    @GetMapping("/captcha")
    public CommonResult<Map<String, Object>> captcha(
            @RequestParam(value = "scene", defaultValue = "login") String scene,
            HttpServletRequest request) {
        String clientIp = ClientIpUtils.resolve(request);
        return CommonResult.success(authService.generateCaptcha(scene, clientIp));
    }

    @Operation(summary = "获取滑块验证码 challenge")
    @GetMapping("/slider-challenge")
    public CommonResult<Map<String, Object>> sliderChallenge(
            @RequestParam(value = "scene", defaultValue = "login") String scene,
            HttpServletRequest request) {
        String clientIp = ClientIpUtils.resolve(request);
        return CommonResult.success(authService.createSliderChallenge(scene, clientIp));
    }

    @Operation(summary = "校验滑块验证码并签发一次性票据")
    @PostMapping("/slider-verify")
    public CommonResult<Map<String, Object>> sliderVerify(
            @RequestBody SliderVerifyReqVO reqVO,
            HttpServletRequest request) {
        String clientIp = ClientIpUtils.resolve(request);
        return CommonResult.success(sliderCaptchaService.verifyChallenge(
                reqVO.getToken(), reqVO.getOffsetX(), reqVO.getDurationMs(), reqVO.getEvents(), clientIp));
    }

    @Operation(summary = "获取登录配置")
    @GetMapping("/config")
    public CommonResult<Map<String, Object>> config() {
        return CommonResult.success(authService.getPublicConfig());
    }

    /**
     * 获取 SM2 信封公钥与密钥版本（模式 B 数字信封前置接口）。
     *
     * <p>公开路径，无需登录：客户端在提交登录/注册/改密请求前先取公钥，
     * 用它对一次性会话种子做 SM2 加密。公钥本身不敏感，可安全公开；
     * 私钥只留在服务端，任何接口都不会下发。</p>
     *
     * <p>返回 {@code enabled=false} 表示服务端未配置 SM2 私钥，模式 B 不可用，
     * 客户端应回退到会话密钥模式。</p>
     */
    @Operation(summary = "获取 SM2 信封公钥")
    @GetMapping("/sm2-public-key")
    public CommonResult<Map<String, Object>> sm2PublicKey() {
        Sm2EnvelopeService.PublicKeySnapshot snapshot = sm2EnvelopeService.getActivePublicKey();
        if (snapshot == null) {
            return CommonResult.success(Map.of("enabled", false));
        }
        Map<String, Object> result = new java.util.HashMap<>();
        result.put("enabled", true);
        result.put("keyVersion", snapshot.keyVersion());
        result.put("publicKey", snapshot.publicKeyHex());
        result.put("protocol", Sm2EnvelopeService.PROTOCOL_MODE);
        return CommonResult.success(result);
    }

    private final com.admin.server.platform.iam.application.auth.SliderCaptchaService sliderCaptchaService;

    /**
     * 【安全加固 P0-1 深度修复】会话签名密钥初始化接口。
     *
     * <p>严禁匿名脚本免认证批量获取密钥！
     * 获取签名密钥必须满足以下条件之一：
     * 1. 处于已登录状态（StpUtil.isLogin() == true）；
     * 2. 未登录状态下，必须提供人机交互验证凭证（uuid + code），并通过服务端滑块/人机挑战校验。
     *
     * @param clientId 前端随机生成的设备标识（8~128 字符），每次应用启动重新生成
     * @param uuid 人机挑战/验证码 UUID（未登录时必填）
     * @param code 人机挑战/验证码 校验代码（未登录时必填）
     */
    @Operation(summary = "初始化会话签名密钥（安全加固）")
    @PostMapping("/session-sign-init")
    public CommonResult<Map<String, Object>> sessionSignInit(
            @RequestParam(value = "clientId") String clientId,
            @RequestParam(value = "uuid", required = false) String uuid,
            @RequestParam(value = "code", required = false) String code,
            @RequestParam(value = "scene", defaultValue = "login") String scene,
            HttpServletRequest request) {
        // 校验 clientId 格式，防止 Redis key 注入
        if (!isValidClientId(clientId)) {
            throw new BusinessException(400, "clientId 格式非法");
        }
        // 签名与 SM4 加密均未开启时，无需下发任何密钥
        boolean signActive = authConfigPort.isSm2SignEffective();
        boolean sm4Active = authConfigPort.isSm4EncryptEffective();
        if (!signActive && !sm4Active) {
            return CommonResult.success(Map.of("enabled", false));
        }

        long signTtlMinutes = authConfigPort.getSessionSignTtlMinutes();
        int signTtlHours = authConfigPort.getSessionSignExpireHours();

        // 归属校验必须放在人机校验之前：人机凭证是一次性的，
        // 若先消耗凭证再因归属不符拒绝，用户就得白白再过一次滑块。
        boolean isLoggedIn = StpUtil.isLogin();
        if (isLoggedIn) {
            if (!sessionKeyManager.claimForLoggedInUser(clientId, StpUtil.getLoginIdAsLong(), signTtlMinutes)) {
                throw new BusinessException(403, "会话标识与当前登录账号不匹配，请刷新页面后重试");
            }
        } else if (sessionKeyManager.hasOwner(clientId)) {
            // 未登录协商只允许「从无到有」：已登记归属的 clientId 再被匿名初始化，
            // 等于让匿名请求读到或改写某个登录账号的会话密钥
            throw new BusinessException(403, "该会话标识已绑定登录账号，请刷新页面后重试");
        }

        // 人机与身份防刷检查：未登录且未提供有效人机校验时，严禁下发密钥
        if (!isLoggedIn) {
            String token = com.admin.server.framework.security.core.AuthTokenResolver.resolve(request);
            if (StrUtil.isNotBlank(token)) {
                // 客户端携带有 Token 凭据发起初始化，但服务端会话已过期/被踢，直接返回 401 触发客户端自动登出
                throw new BusinessException(401, "登录已过期，请重新登录");
            }
            if (StrUtil.isBlank(uuid) || StrUtil.isBlank(code)) {
                throw new BusinessException(400, "获取签名密钥须提供人机校验凭证或具备登录态");
            }
            if (!sliderCaptchaService.isSceneEnabledForInit(scene)) {
                throw new BusinessException(400, "当前验证场景不可用于初始化会话");
            }
            String sliderErr = sliderCaptchaService.verifyAndConsume(
                    uuid, code, scene.trim().toLowerCase(java.util.Locale.ROOT), ClientIpUtils.resolve(request));
            if (sliderErr != null) {
                throw new BusinessException(400, sliderErr);
            }
        }

        Map<String, Object> result = new java.util.HashMap<>();
        result.put("enabled", true);
        result.put("ttlMinutes", signTtlMinutes);
        result.put("ttlHours", signTtlHours);

        // 签名密钥：32 字节（64 位 Hex）密码学安全随机临时密钥
        if (signActive) {
            result.put("sm3SignKey", sessionKeyManager.obtainOrCreate(
                    SESSION_SIGN_KEY_PREFIX + clientId, 64, signTtlMinutes));
        }

        // SM4 加密密钥：16 字节（32 位 Hex），SM4 要求 128 位密钥
        if (sm4Active) {
            result.put("sm4Key", sessionKeyManager.obtainOrCreate(
                    SESSION_SM4_KEY_PREFIX + clientId, 32, signTtlMinutes));
        }

        return CommonResult.success(result);
    }

    /**
     * 登录审计统一由 sys_login_log 记录（含成功/失败、失败原因、UA、IP 归属地），
     * 故此处不再标注 @Log，避免同一次登录重复写入 sys_oper_log。
     */
    @Operation(summary = "登录")
    @PostMapping("/login")
    public CommonResult<Map<String, Object>> login(@Validated @RequestBody LoginReqVO reqVO, HttpServletRequest request) {
        String clientIp = ClientIpUtils.resolve(request);
        String userAgent = request.getHeader("User-Agent");
        if (StrUtil.isBlank(reqVO.getClientId())) {
            reqVO.setClientId(request.getHeader("X-Client-Id"));
        }
        Map<String, Object> result;
        if (AuthConfigPort.LOGIN_TYPE_SMS.equalsIgnoreCase(reqVO.getLoginType())) {
            result = authService.loginBySms(reqVO, clientIp, userAgent);
        } else if (AuthConfigPort.LOGIN_TYPE_EMAIL.equalsIgnoreCase(reqVO.getLoginType())) {
            result = authService.loginByEmail(reqVO, clientIp, userAgent);
        } else {
            result = authService.loginByAccount(reqVO, clientIp, userAgent);
        }
        // Web 端依赖 HttpOnly Cookie，凭证不应对 JS 可见；
        // 只有明确声明为 App/小程序（无 Cookie 机制）的客户端才在响应体返回 token。
        if (!exposeTokenToClient(request)) {
            result.remove("token");
        }
        return CommonResult.success(result);
    }

    /**
     * 是否向当前客户端返回 token。
     *
     * <p>默认不返回：Web 端 token 由 HttpOnly Cookie 承载，响应体再带一份属于多余暴露面。
     * 移动端（App/小程序）没有可靠的 Cookie 机制，需通过 {@code X-Client-Platform} 显式声明。</p>
     *
     * <p>包级可见：供单元测试直接验证平台判定，不通过 HTTP 链路构造完整登录。</p>
     */
    boolean exposeTokenToClient(HttpServletRequest request) {
        String platform = request.getHeader("X-Client-Platform");
        return "app".equalsIgnoreCase(platform) || "mini".equalsIgnoreCase(platform);
    }

    @Operation(summary = "签发 WebSocket 一次性握手票据")
    @PostMapping("/ws-ticket")
    public CommonResult<Map<String, Object>> wsTicket() {
        StpUtil.checkLogin();
        Long userId = StpUtil.getLoginIdAsLong();
        String ticket = wsTicketService.issueTicket(userId);
        return CommonResult.success(Map.of(
                "ticket", ticket,
                "ttlSeconds", WsTicketService.TICKET_TTL_SECONDS));
    }

    @Operation(summary = "获取用户信息")
    @GetMapping("/info")
    public CommonResult<Map<String, Object>> info() {
        StpUtil.checkLogin();
        Long userId = StpUtil.getLoginIdAsLong();
        return CommonResult.success(authService.getUserInfo(userId));
    }

    @Operation(summary = "登出")
    @PostMapping("/logout")
    public CommonResult<Boolean> logout(HttpServletRequest request) {
        if (StpUtil.isLogin()) {
            Long userId = StpUtil.getLoginIdAsLong();
            String clientId = request.getHeader("X-Client-Id");
            if (isValidClientId(clientId)) {
                // 登出即作废该 clientId 的会话密钥与归属，避免密钥在 Redis 中残留到自然过期
                sessionKeyManager.releaseOnLogout(clientId.trim(), userId);
            }
            authService.logout(userId);
        }
        return CommonResult.success(true);
    }

    /**
     * clientId 只允许字母、数字、下划线和短横线，长度 8~128。
     *
     * <p>既用于防止拼进 Redis key 时产生注入或异常 key，也保证协商接口与登出清理
     * 使用同一套校验口径。</p>
     */
    private boolean isValidClientId(String clientId) {
        return StrUtil.isNotBlank(clientId)
                && clientId.length() >= CLIENT_ID_MIN_LEN
                && clientId.length() <= CLIENT_ID_MAX_LEN
                && clientId.matches("[A-Za-z0-9\\-_]+");
    }

    @Operation(summary = "发送登录短信验证码")
    @PostMapping("/sms-code")
    public CommonResult<Boolean> sendSmsCode(@Validated @RequestBody SmsCodeReqVO reqVO, HttpServletRequest request) {
        authService.sendSmsCode(reqVO, ClientIpUtils.resolve(request));
        return CommonResult.success(true);
    }

    @Operation(summary = "发送登录邮箱验证码")
    @PostMapping("/email-code")
    public CommonResult<Boolean> sendEmailCode(@Validated @RequestBody EmailCodeReqVO reqVO, HttpServletRequest request) {
        authService.sendEmailCode(reqVO, ClientIpUtils.resolve(request));
        return CommonResult.success(true);
    }

    @Operation(summary = "核验短信验证码")
    @PostMapping("/sms-code/verify")
    public CommonResult<Boolean> verifySmsCode(@Validated @RequestBody SmsCodeVerifyReqVO reqVO,
                                               HttpServletRequest request) {
        String clientIp = ClientIpUtils.resolve(request);
        String rlMsg = verificationCodeGuard.checkIpLimit("sms-verify", clientIp);
        if (rlMsg != null) {
            throw new BusinessException(429, rlMsg);
        }
        authService.verifySmsCode(reqVO);
        return CommonResult.success(true);
    }

    @Log(title = "用户注册", businessType = Log.BusinessType.INSERT, isSaveRequestData = false)
    @Operation(summary = "注册")
    @PostMapping("/register")
    public CommonResult<Boolean> register(@Validated @RequestBody RegisterReqVO reqVO, HttpServletRequest request) {
        boolean needAudit = authService.register(reqVO, ClientIpUtils.resolve(request));
        CommonResult<Boolean> result = CommonResult.success(needAudit);
        result.setMessage(needAudit ? "注册成功，请等待管理员审核" : "注册成功");
        return result;
    }

    @Operation(summary = "忘记密码-校验用户名")
    @PostMapping("/forgot-password/check")
    public CommonResult<Map<String, Object>> forgotPasswordCheck(
            @Validated @RequestBody ForgotPasswordCheckReqVO reqVO,
            HttpServletRequest request) {
        String clientIp = ClientIpUtils.resolve(request);
        String rateErr = authForgotPasswordService.rateLimitCheck(clientIp);
        if (rateErr != null) {
            throw new BusinessException(429, rateErr);
        }
        String enumErr = authForgotPasswordService.checkAntiEnumProbe(clientIp, reqVO.getUsername());
        if (enumErr != null) {
            throw new BusinessException(429, enumErr);
        }
        UserDO user = authForgotPasswordService.resolveUser(reqVO.getUsername());
        String err = authForgotPasswordService.validateUserForForgot(user);
        if (err != null) {
            throw new BusinessException(400, err);
        }
        return CommonResult.success(Map.of(
                "maskedMobile", authForgotPasswordService.maskMobile(user.getMobile()),
                "minPasswordLength", authConfigPort.getRegisterMinPasswordLength()));
    }

    @Operation(summary = "忘记密码-发送短信验证码")
    @PostMapping("/forgot-password/sms-code")
    public CommonResult<Boolean> forgotPasswordSmsCode(
            @Validated @RequestBody ForgotPasswordSmsCodeReqVO reqVO,
            HttpServletRequest request) {
        String clientIp = ClientIpUtils.resolve(request);
        String rateErr = authForgotPasswordService.rateLimitCheck(clientIp);
        if (rateErr != null) {
            throw new BusinessException(429, rateErr);
        }
        UserDO user = authForgotPasswordService.resolveUser(reqVO.getUsername());
        String validateErr = authForgotPasswordService.validateUserForForgot(user);
        if (validateErr != null) {
            throw new BusinessException(400, validateErr);
        }
        String err = authForgotPasswordService.sendResetCode(
                user, clientIp, reqVO.getUuid(), reqVO.getCode());
        if (err != null) {
            throw new BusinessException(400, err);
        }
        return CommonResult.success(true);
    }

    @Log(title = "忘记密码重置", businessType = Log.BusinessType.UPDATE, isSaveRequestData = false)
    @Operation(summary = "忘记密码-短信重置密码")
    @PostMapping("/forgot-password/reset")
    public CommonResult<Boolean> forgotPasswordReset(@Validated @RequestBody ForgotPasswordResetReqVO reqVO,
                                                     HttpServletRequest request) {
        String rlMsg = verificationCodeGuard.checkIpLimit("pwd-reset", ClientIpUtils.resolve(request));
        if (rlMsg != null) {
            throw new BusinessException(429, rlMsg);
        }
        UserDO user = authForgotPasswordService.resolveUser(reqVO.getUsername());
        String validateErr = authForgotPasswordService.validateUserForForgot(user);
        if (validateErr != null) {
            throw new BusinessException(400, validateErr);
        }
        String err = authForgotPasswordService.resetPasswordAndSave(
                user, reqVO.getSmsCode(), reqVO.getNewPassword(), reqVO.getConfirmPassword());
        if (err != null) {
            throw new BusinessException(400, err);
        }
        return CommonResult.success(true);
    }
}
