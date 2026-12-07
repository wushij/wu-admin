package com.admin.server.platform.support.application.operlog.impl;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.log.core.OperLogEntry;
import com.admin.server.framework.log.core.OperLogWriter;
import com.admin.server.platform.support.infrastructure.persistence.po.OperLogDO;
import com.admin.server.platform.support.application.operlog.OperLogService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

/**
 * 操作日志落库实现：把框架层的 {@link OperLogEntry} 转成 {@link OperLogDO} 并交给领域服务。
 *
 * <p>本类属于落库侧，负责与持久化对象打交道；框架层只依赖 {@link OperLogWriter} 接口。
 * 迁移到 {@code platform/support} 后位置不变，仅包名调整。</p>
 */
@Component
@RequiredArgsConstructor
public class OperLogWriterImpl implements OperLogWriter {

    private final OperLogService operLogService;

    @Override
    public void write(OperLogEntry entry) {
        if (entry == null) {
            return;
        }
        OperLogDO operLog = new OperLogDO();
        operLog.setTitle(entry.getTitle());
        operLog.setBusinessType(entry.getBusinessType());
        operLog.setMethod(entry.getMethod());
        operLog.setRequestMethod(entry.getRequestMethod());
        operLog.setOperUrl(entry.getRequestUrl());
        operLog.setOperIp(entry.getOperatorIp());
        operLog.setOperParam(entry.getRequestParams());
        operLog.setJsonResult(entry.getResponseResult());
        operLog.setStatus(entry.getStatus());
        operLog.setErrorMsg(entry.getErrorMsg());
        operLog.setCostTime(entry.getCostTime());
        operLog.setOperName(entry.getOperatorName());
        operLog.setOperTime(entry.getOperateTime());
        operLogService.recordLog(operLog);
    }
}
