package com.admin.server.framework.mybatis;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * MyBatis Plus 自动填充处理器。
 *
 * <p>操作人通过 {@link AuditUserProvider} 获取，框架层不再静态依赖
 * {@code SecurityUtils}/{@code StpUtil}；没有实现时降级为空字符串，
 * 保证定时任务等无登录上下文的场景正常写库。</p>
 */
@Component
public class MyMetaObjectHandler implements MetaObjectHandler {

    private final AuditUserProvider auditUserProvider;

    public MyMetaObjectHandler(ObjectProvider<AuditUserProvider> provider) {
        this.auditUserProvider = provider.getIfAvailable(() -> () -> "");
    }

    @Override
    public void insertFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now();
        String user = currentUsername();

        // 自动填充创建时间
        this.setFieldValByName("createTime", now, metaObject);
        // 自动填充更新时间
        this.setFieldValByName("updateTime", now, metaObject);
        // 自动填充创建者
        this.setFieldValByName("creator", user, metaObject);
        // 自动填充更新者
        this.setFieldValByName("updater", user, metaObject);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now();
        String user = currentUsername();

        // 自动填充更新时间
        this.setFieldValByName("updateTime", now, metaObject);
        // 自动填充更新者
        this.setFieldValByName("updater", user, metaObject);
    }

    private String currentUsername() {
        try {
            String username = auditUserProvider.currentUsername();
            return username != null ? username : "";
        } catch (RuntimeException ex) {
            // 无登录上下文（定时任务 / 异步线程）时降级为空
            return "";
        }
    }
}
