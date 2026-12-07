package com.admin.server.platform.iam.application.auth;
import lombok.RequiredArgsConstructor;

import cn.hutool.core.util.StrUtil;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserMapper;
import com.admin.server.platform.config.api.AuthConfigPort;
import com.admin.server.platform.messaging.api.EmailFacade;
import jakarta.annotation.Resource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 个人中心：邮箱验证重置/修改密码服务
 */
@Service
@RequiredArgsConstructor
public class ProfileEmailPasswordService {

    private final AuthConfigPort authConfigPort;

    private final EmailFacade emailFacade;

    private final PasswordEncoder passwordEncoder;

    private final UserMapper userMapper;

    /**
     * 发送重置密码邮箱验证码
     */
    public String sendResetCode(UserDO user) {
        if (user == null || user.getId() == null) {
            return "用户不存在";
        }
        if (!authConfigPort.isEmailEnabled()) {
            return "邮件服务已关闭，请联系管理员开启";
        }
        String email = user.getEmail() == null ? "" : user.getEmail().trim();
        if (email.isEmpty() || !email.matches("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")) {
            return "请先在基本资料中绑定正确的邮箱地址";
        }
        return emailFacade.sendCode(email, "resetPwd");
    }

    /**
     * 邮箱验证码重置密码并落库
     */
    @Transactional(rollbackFor = Exception.class)
    public String resetPasswordByEmail(UserDO user, String emailCode, String newPassword, String confirmPassword) {
        if (user == null || user.getId() == null) {
            return "用户不存在";
        }
        if (!authConfigPort.isEmailEnabled()) {
            return "邮件服务已关闭，请联系管理员开启";
        }
        String email = user.getEmail() == null ? "" : user.getEmail().trim();
        if (email.isEmpty() || !email.matches("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")) {
            return "请先在基本资料中绑定正确的邮箱地址";
        }
        String code = emailCode == null ? "" : emailCode.trim();
        if (code.isEmpty()) {
            return "请输入邮箱验证码";
        }

        // 口令可能是 SM2 密文：先解密再校验长度与一致性
        String plainPassword = authConfigPort.decryptPasswordIfEncrypted(newPassword);
        String plainConfirm = StrUtil.isBlank(confirmPassword)
                ? null
                : authConfigPort.decryptPasswordIfEncrypted(confirmPassword);
        if (StrUtil.isBlank(plainPassword)) {
            return "请输入新密码";
        }
        int minLen = authConfigPort.getRegisterMinPasswordLength();
        if (plainPassword.length() < minLen) {
            return "新密码长度不能少于 " + minLen + " 位";
        }
        if (plainConfirm != null && !plainPassword.equals(plainConfirm)) {
            return "两次输入的新密码不一致";
        }

        String err = emailFacade.verifyCode(email, code);
        if (err != null) {
            return err;
        }

        user.setPassword(passwordEncoder.encode(plainPassword));
        userMapper.updateById(user);
        return null;
    }
}
