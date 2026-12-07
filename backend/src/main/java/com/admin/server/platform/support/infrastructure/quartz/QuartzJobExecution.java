package com.admin.server.platform.support.infrastructure.quartz;

import com.admin.server.platform.support.infrastructure.persistence.po.SysJobDO;
import org.quartz.JobExecutionContext;

public class QuartzJobExecution extends AbstractQuartzJob {

    @Override
    protected void doExecute(JobExecutionContext context, SysJobDO job) throws Exception {
        JobInvokeUtil.invokeMethod(job);
    }
}
