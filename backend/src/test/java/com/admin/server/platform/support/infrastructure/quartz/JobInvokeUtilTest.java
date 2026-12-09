package com.admin.server.platform.support.infrastructure.quartz;

import com.admin.server.common.exception.BusinessException;
import com.admin.server.framework.quartz.annotation.AllowedJobTarget;
import com.admin.server.framework.quartz.util.SpringUtils;
import com.admin.server.platform.support.application.job.SysJobLogService;
import com.admin.server.platform.support.application.job.impl.SysJobServiceImpl;
import com.admin.server.platform.support.infrastructure.persistence.po.SysJobDO;
import com.admin.server.platform.support.interfaces.vo.SysJobCreateReqVO;
import com.admin.server.platform.support.interfaces.vo.SysJobUpdateReqVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.quartz.Scheduler;
import org.springframework.context.ApplicationContext;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("JobInvokeUtil 与 SysJobServiceImpl 定时任务白名单测试")
class JobInvokeUtilTest {

    @AllowedJobTarget
    public static class AllowedDemoBean {
        final AtomicBoolean invoked = new AtomicBoolean(false);

        @AllowedJobTarget
        public void runSafe() {
            invoked.set(true);
        }

        public void unannotatedMethod() {
            invoked.set(true);
        }
    }

    public static class UnannotatedDangerBean {
        public void execute(String cmd) {
        }
    }

    @AfterEach
    void resetSpringUtils() {
        new SpringUtils().setApplicationContext(null);
    }

    @Test
    @DisplayName("静态与容器白名单均放行合法的 SystemJobTask 目标方法")
    void allowsWhitelistedSystemJobTaskTargets() {
        assertDoesNotThrow(() -> JobInvokeUtil.validateAllowedTarget("systemJobTask.purgeExpiredLogs"));
        assertDoesNotThrow(() -> JobInvokeUtil.validateAllowedTarget("systemJobTask.sealOperLogAnchors"));
        assertDoesNotThrow(() -> JobInvokeUtil.validateAllowedTarget("systemJobTask.verifyOperLogAnchors"));
    }

    @Test
    @DisplayName("拒绝非白名单 Bean、未加 @AllowedJobTarget 方法及非法字符注入")
    void rejectsUnauthorizedBeansAndMethods() {
        ApplicationContext ctx = mock(ApplicationContext.class);
        AllowedDemoBean allowedBean = new AllowedDemoBean();
        UnannotatedDangerBean dangerBean = new UnannotatedDangerBean();
        when(ctx.containsBean("allowedDemoBean")).thenReturn(true);
        when(ctx.getBean("allowedDemoBean")).thenReturn(allowedBean);
        when(ctx.containsBean("dangerBean")).thenReturn(true);
        when(ctx.getBean("dangerBean")).thenReturn(dangerBean);
        new SpringUtils().setApplicationContext(ctx);

        // 1. 合法带注解的类 + 方法允许执行
        SysJobDO okJob = new SysJobDO();
        okJob.setInvokeTarget("allowedDemoBean.runSafe");
        assertDoesNotThrow(() -> JobInvokeUtil.invokeMethod(okJob));
        assertTrue(allowedBean.invoked.get());

        // 2. 带注解类中未标注注解的方法被拒绝
        allowedBean.invoked.set(false);
        SysJobDO unannotatedMethodJob = new SysJobDO();
        unannotatedMethodJob.setInvokeTarget("allowedDemoBean.unannotatedMethod");
        assertThrows(IllegalArgumentException.class, () -> JobInvokeUtil.invokeMethod(unannotatedMethodJob));
        assertFalse(allowedBean.invoked.get());

        // 3. 未标注注解的高危 Bean 被拒绝
        SysJobDO dangerJob = new SysJobDO();
        dangerJob.setInvokeTarget("dangerBean.execute('rm -rf /')");
        assertThrows(IllegalArgumentException.class, () -> JobInvokeUtil.invokeMethod(dangerJob));

        // 4. 非法表达式字符直接拒绝
        assertThrows(IllegalArgumentException.class,
                () -> JobInvokeUtil.validateAllowedTarget("T(java.lang.Runtime).getRuntime"));
    }

    @Test
    @DisplayName("SysJobServiceImpl 创建和更新任务时拦截非白名单 invokeTarget")
    void serviceCreateAndUpdateRejectIllegalTargets() {
        SysJobServiceImpl service = new SysJobServiceImpl(mock(Scheduler.class), mock(SysJobLogService.class));

        SysJobCreateReqVO createReq = new SysJobCreateReqVO();
        createReq.setJobName("恶意任务");
        createReq.setCronExpression("0 0/5 * * * ?");
        createReq.setInvokeTarget("jdbcTemplate.execute('SELECT 1')");
        assertThrows(BusinessException.class, () -> service.create(createReq));

        SysJobServiceImpl spyService = spy(service);
        SysJobDO existing = new SysJobDO();
        existing.setId(9L);
        doReturn(existing).when(spyService).getById(9L);

        SysJobUpdateReqVO updateReq = new SysJobUpdateReqVO();
        updateReq.setId(9L);
        updateReq.setJobName("篡改任务");
        updateReq.setCronExpression("0 0/5 * * * ?");
        updateReq.setInvokeTarget("routingFileStorageService.getCurrentConfig");
        assertThrows(BusinessException.class, () -> spyService.update(updateReq));
    }
}
