package com.admin.server.platform.iam.infrastructure.storage;

import com.admin.server.framework.security.core.service.SecurityUtils;
import com.admin.server.framework.storage.StorageObjectAccessGuard;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * 用户头像对象存储访问守卫。
 *
 * <p>当前头像路径格式为 {@code users/{username}/avatar/avatar_{hash}.{ext}}，不写入 {@code sys_file}；
 * 历史版本曾把头像直传到 {@code images/avatar/{yyyy}/{MM}/{dd}/{file}}，同样不写库。
 * 两种格式均对已登录用户放行互访，同时阻止对 {@code users/} 下其他私有子路径的未授权读取。</p>
 */
@Component
public class AvatarStorageAccessGuard implements StorageObjectAccessGuard {

    private static final Pattern AVATAR_OBJECT_PATTERN = Pattern.compile("^users/[^/]+/avatar/[^/]+$");

    /** 历史头像直传路径：images/avatar/{yyyy}/{MM}/{dd}/{file} */
    private static final Pattern LEGACY_AVATAR_OBJECT_PATTERN =
            Pattern.compile("^images/avatar/\\d{4}/\\d{2}/\\d{2}/[^/]+$");

    @Override
    public boolean supports(String objectName) {
        return objectName != null
                && (AVATAR_OBJECT_PATTERN.matcher(objectName).matches()
                || LEGACY_AVATAR_OBJECT_PATTERN.matcher(objectName).matches());
    }

    @Override
    public boolean canRead(String objectName) {
        return SecurityUtils.getLoginUserId() != null;
    }
}
