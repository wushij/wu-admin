package com.admin.server.platform.messaging.application.impl;

import com.admin.server.platform.messaging.api.EmailFacade;
import com.admin.server.platform.messaging.application.EmailCodeService;
import org.springframework.stereotype.Service;

/**
 * 邮件契约实现：委托验证码服务，屏蔽频控、模板与 SMTP 细节。
 */
@Service
public class EmailFacadeImpl implements EmailFacade {

    private final EmailCodeService emailCodeService;

    public EmailFacadeImpl(EmailCodeService emailCodeService) {
        this.emailCodeService = emailCodeService;
    }

    @Override
    public String sendCode(String email, String scene) {
        return emailCodeService.sendEmailCode(email, scene);
    }

    @Override
    public String sendTest(String email) {
        return emailCodeService.sendTestEmail(email);
    }

    @Override
    public String verifyCode(String email, String code) {
        return emailCodeService.verifyEmailCode(email, code);
    }
}
