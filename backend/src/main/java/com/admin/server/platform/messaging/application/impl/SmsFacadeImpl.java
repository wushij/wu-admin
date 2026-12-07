package com.admin.server.platform.messaging.application.impl;

import com.admin.server.platform.messaging.api.SmsFacade;
import com.admin.server.platform.messaging.infrastructure.sms.AliyunDypnsSmsVerifyService;
import com.admin.server.platform.messaging.infrastructure.sms.SmsServiceFactory;
import org.springframework.stereotype.Service;

/**
 * 短信契约实现：委托厂商工厂与云端核验服务，屏蔽多渠道差异。
 */
@Service
public class SmsFacadeImpl implements SmsFacade {

    private final SmsServiceFactory smsServiceFactory;
    private final AliyunDypnsSmsVerifyService aliyunDypnsSmsVerifyService;

    public SmsFacadeImpl(SmsServiceFactory smsServiceFactory,
                         AliyunDypnsSmsVerifyService aliyunDypnsSmsVerifyService) {
        this.smsServiceFactory = smsServiceFactory;
        this.aliyunDypnsSmsVerifyService = aliyunDypnsSmsVerifyService;
    }

    @Override
    public boolean sendCode(String phone, String code) {
        return smsServiceFactory.sendCode(phone, code);
    }

    @Override
    public boolean sendCode(String phone, String code, String templateCode) {
        return smsServiceFactory.sendCode(phone, code, templateCode);
    }

    @Override
    public boolean sendNotice(String phone, String title, String content) {
        return smsServiceFactory.sendNotice(phone, title, content);
    }

    @Override
    public boolean verifyCode(String phone, String verifyCode) {
        return aliyunDypnsSmsVerifyService.verifyCode(phone, verifyCode);
    }

    @Override
    public String providerName() {
        return smsServiceFactory.getService().getProviderName();
    }
}
