package com.admin.server.framework.log.aspect;

import com.admin.server.framework.log.annotation.Log;
import com.admin.server.framework.log.core.OperLogContext;
import com.admin.server.framework.log.core.OperLogWriter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.aspectj.lang.JoinPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("LogAspect ThreadLocal 清理")
class LogAspectTest {

    @Mock
    private OperLogWriter operLogWriter;
    @Mock
    private ObjectMapper objectMapper;

    @InjectMocks
    private LogAspect logAspect;

    @AfterEach
    void cleanUp() {
        OperLogContext.clear();
    }

    @Test
    @DisplayName("skipLog=true 时跳过写库且必须清理 OperLogContext ThreadLocal")
    void handleLog_clearsContextWhenSkipped() {
        OperLogContext.setSkipLog(true);

        logAspect.handleLog(mock(JoinPoint.class), mock(Log.class), null, null);

        verify(operLogWriter, never()).write(any());
        assertFalse(OperLogContext.isSkipLog(), "跳过日志后必须清理 ThreadLocal 标记，避免线程复用污染");
    }
}
