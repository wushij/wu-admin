package com.admin.server.platform.messaging.infrastructure.sms;

import com.admin.server.platform.config.api.MessagingConfigPort;
import com.aliyun.dypnsapi20170525.Client;
import com.aliyun.teaopenapi.models.Config;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class AliyunDypnsClientFactory {

    public Client createClient(MessagingConfigPort configHelper) throws Exception {
        String accessKeyId = configHelper.getSmsAccessKeyId();
        String accessKeySecret = configHelper.getSmsAccessKeySecret();
        Config config = new Config()
                .setAccessKeyId(accessKeyId)
                .setAccessKeySecret(accessKeySecret)
                .setEndpoint("dypnsapi.aliyuncs.com");
        return new Client(config);
    }

    public boolean isConfigured(MessagingConfigPort configHelper) {
        return StringUtils.hasText(configHelper.getSmsAccessKeyId())
                && StringUtils.hasText(configHelper.getSmsAccessKeySecret());
    }
}
