package com.admin.server.platform.support.infrastructure.task;
import lombok.RequiredArgsConstructor;

import com.admin.server.platform.support.application.monitor.ApiAccessLogService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;

/**
 * 每 10 秒从 Redis 批量写入 MySQL（原 30 秒；高 QPS 时避免队列堆积）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApiAccessLogFlushTask {

    private final ApiAccessLogService apiAccessLogService;

    @Scheduled(fixedDelay = 10000, initialDelay = 10000)
    public void flush() {
        apiAccessLogService.flushFromRedisToDb();
    }
}
