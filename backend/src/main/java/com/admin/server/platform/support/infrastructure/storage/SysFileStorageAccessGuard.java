package com.admin.server.platform.support.infrastructure.storage;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.core.service.SecurityUtils;
import com.admin.server.framework.storage.StorageObjectAccessGuard;
import com.admin.server.platform.support.infrastructure.persistence.po.SysFileDO;
import com.admin.server.platform.support.infrastructure.persistence.mapper.SysFileMapper;
import com.admin.server.platform.iam.api.DataScopeFacade;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 文件中心与聊天附件的对象存储归属校验。
 * <p>
 * 这些对象在上传时都会写入 {@code sys_file}，因此可以按 object key 反查记录，
 * 再复用组织数据范围判断当前用户是否可见。历史版本还存在无 {@code files/} 前缀的裸日期路径
 * （{@code yyyy/MM/dd/...}），同样按库表记录判定；无法反查到记录的历史直传对象默认拒绝
 * （Fail-Closed），仅旧聊天前缀可在显式开启兼容开关后放行，避免用未入库 objectKey 绕过归属校验。
 * </p>
 */
@Component
@RequiredArgsConstructor
public class SysFileStorageAccessGuard implements StorageObjectAccessGuard {

    private static final String FILE_CENTER_PREFIX = "files/";
    private static final String CHAT_ROOT_PREFIX = "chat/";
    private static final String CHAT_IMAGE_LEGACY_PREFIX = "images/chat/";
    private static final String CHAT_FILE_LEGACY_PREFIX = "files/chat/";
    private static final Pattern LEGACY_CHAT_PATH_PATTERN =
            Pattern.compile("^(?:images|files)/chat/(?:\\d{8}/)?[^/]+$");

    /** 历史文件中心直传路径（旧版本无 files/ 前缀）：{yyyy}/{MM}/{dd}/{file}，必须能反查 sys_file 记录才放行 */
    private static final Pattern LEGACY_FILE_CENTER_PATH_PATTERN =
            Pattern.compile("^\\d{4}/\\d{2}/\\d{2}/[^/]+$");

    private final SysFileMapper sysFileMapper;

    private final DataScopeFacade dataScopeFacade;

    /**
     * 历史无库表记录的聊天附件回退开关，默认严格关闭（Fail-Closed）；
     * 仅存在老旧历史迁移数据时可按需显式打开。
     */
    @Value("${app.storage.legacy-chat-fallback-enabled:false}")
    private boolean legacyChatFallbackEnabled = false;

    @Override
    public boolean supports(String objectName) {
        return objectName != null
                && (objectName.startsWith(FILE_CENTER_PREFIX)
                || objectName.startsWith(CHAT_ROOT_PREFIX)
                || objectName.startsWith(CHAT_IMAGE_LEGACY_PREFIX)
                || objectName.startsWith(CHAT_FILE_LEGACY_PREFIX)
                || LEGACY_FILE_CENTER_PATH_PATTERN.matcher(objectName).matches());
    }

    @Override
    public boolean canRead(String objectName) {
        return canRead(null, objectName);
    }

    @Override
    public boolean canRead(String bucketName, String objectName) {
        Long userId = SecurityUtils.getLoginUserId();
        if (userId == null) {
            return false;
        }
        SysFileDO file = sysFileMapper.selectByFilePathIncludingDeleted(
                StringUtils.hasText(bucketName) ? bucketName.trim() : null, objectName);
        if (file == null) {
            // 历史直传对象没有 sys_file 记录：仅旧聊天前缀保持可读，其余私有前缀一律拒绝，
            // 避免攻击者用未入库的 objectKey 绕过归属校验。
            return isLegacyReadablePrefix(objectName);
        }
        // 逻辑删除后的文件不允许继续通过旧链接读取
        if (file.getDeleted() != null && file.getDeleted() == 1) {
            return false;
        }
        DataScopeFacade.ScopeSnapshot scope = dataScopeFacade.currentScope();
        if (scope.all()) {
            return true;
        }
        if (file.getDeptId() != null && scope.deptIds().contains(file.getDeptId())) {
            return true;
        }
        String username = SecurityUtils.getLoginUsername();
        return scope.selfOnly() && StringUtils.hasText(username)
                && Objects.equals(file.getCreateBy(), username);
    }

    /**
     * 仅在显式开启历史兼容开关且符合严格旧聊天命名规则时放行，默认关闭避免绕过库表鉴权。
     */
    private boolean isLegacyReadablePrefix(String objectName) {
        return legacyChatFallbackEnabled
                && objectName != null
                && LEGACY_CHAT_PATH_PATTERN.matcher(objectName).matches();
    }
}
