package com.admin.server.business.workorder.infrastructure.client;

import com.admin.server.business.workorder.application.port.ApprovalConfigPort;
import com.admin.server.platform.config.api.ConfigFacade;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 审批配置端口实现（防腐层）。
 *
 * <p>只依赖底座的通用 {@link ConfigFacade}，不再直接注入 1013 行的
 * {@code SystemConfigHelper}；配置键的语义解释收敛在本类。</p>
 */
@Component
public class ApprovalConfigClient implements ApprovalConfigPort {

    private static final String GROUP_REGISTER = "register";
    private static final String FIELD_AUDITOR_USER_IDS = "auditorUserIds";

    private final ConfigFacade configFacade;

    public ApprovalConfigClient(ConfigFacade configFacade) {
        this.configFacade = configFacade;
    }

    @Override
    public List<Long> registerAuditorUserIds() {
        List<String> raw = configFacade.getStringList(GROUP_REGISTER, FIELD_AUDITOR_USER_IDS);
        if (raw.isEmpty()) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>();
        for (String value : raw) {
            if (value == null) {
                continue;
            }
            try {
                long id = Long.parseLong(value.trim());
                if (id > 0 && !ids.contains(id)) {
                    ids.add(id);
                }
            } catch (NumberFormatException ignored) {
                // 配置里混入非法值时跳过，不影响其余审核人
            }
        }
        return ids;
    }
}
