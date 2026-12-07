package com.admin.server.platform.messaging.application;

import com.admin.server.platform.messaging.infrastructure.persistence.po.EmailLogDO;
import com.baomidou.mybatisplus.spring.service.IService;

public interface EmailLogService extends IService<EmailLogDO> {

    void recordLog(String email, String subject, String content, String scene,
                   String provider, boolean success, String resultMsg, String ip);
}
