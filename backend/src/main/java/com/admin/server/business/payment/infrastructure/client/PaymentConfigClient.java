package com.admin.server.business.payment.infrastructure.client;

import cn.hutool.json.JSONObject;
import com.admin.server.business.payment.application.port.PaymentConfigPort;
import com.admin.server.platform.config.api.ConfigFacade;
import org.springframework.stereotype.Component;

/**
 * 支付配置端口实现：通过平台 {@link ConfigFacade} 读取支付配置组，不直接依赖内部实现类。
 */
@Component
public class PaymentConfigClient implements PaymentConfigPort {

    private final ConfigFacade configFacade;

    public PaymentConfigClient(ConfigFacade configFacade) {
        this.configFacade = configFacade;
    }

    @Override
    public JSONObject getGroupJson(String groupCode) {
        return new JSONObject(configFacade.getGroupMap(groupCode));
    }
}
