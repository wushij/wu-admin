package com.admin.server.platform.messaging.application;

import com.admin.server.platform.messaging.infrastructure.persistence.po.SmsLogDO;
import com.baomidou.mybatisplus.spring.service.IService;

public interface SmsLogService extends IService<SmsLogDO> {

    void log(String phone, String content, String smsType, String templateId,
             String templateParams, String provider, boolean success,
             String resultMsg, String bizId, Long userId, String bizType, String ip);

    void logVerifyCode(String phone, String code, String provider, boolean success, String resultMsg, String bizId);
}
