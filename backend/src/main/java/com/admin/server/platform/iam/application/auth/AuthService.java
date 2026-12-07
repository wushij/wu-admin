package com.admin.server.platform.iam.application.auth;

import com.admin.server.platform.iam.interfaces.vo.EmailCodeReqVO;
import com.admin.server.platform.iam.interfaces.vo.LoginReqVO;
import com.admin.server.platform.iam.interfaces.vo.RegisterReqVO;
import com.admin.server.platform.iam.interfaces.vo.SmsCodeReqVO;
import com.admin.server.platform.iam.interfaces.vo.SmsCodeVerifyReqVO;

import java.util.Map;

public interface AuthService {

    /** 生成图片验证码 */
    Map<String, Object> generateCaptcha(String scene, String clientIp);

    /** 生成滑块验证码 challenge（token + 拼图参数） */
    Map<String, Object> createSliderChallenge(String scene, String clientIp);

    /** 获取公开登录配置 */
    Map<String, Object> getPublicConfig();

    /** 账号密码登录 */
    Map<String, Object> loginByAccount(LoginReqVO reqVO, String clientIp, String userAgent);

    /** 短信验证码登录 */
    Map<String, Object> loginBySms(LoginReqVO reqVO, String clientIp, String userAgent);

    /** 发送登录短信验证码 */
    void sendSmsCode(SmsCodeReqVO reqVO, String clientIp);

    /** 邮箱验证码登录 */
    Map<String, Object> loginByEmail(LoginReqVO reqVO, String clientIp, String userAgent);

    /** 发送登录邮箱验证码 */
    void sendEmailCode(EmailCodeReqVO reqVO, String clientIp);

    /** 核验短信验证码 */
    boolean verifySmsCode(SmsCodeVerifyReqVO reqVO);

    /** 注册 */
    boolean register(RegisterReqVO reqVO, String clientIp);

    /** 获取已登录用户信息 */
    Map<String, Object> getUserInfo(Long userId);

    /** 登出 */
    void logout(Long userId);
}
