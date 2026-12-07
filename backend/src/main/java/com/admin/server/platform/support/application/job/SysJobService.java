package com.admin.server.platform.support.application.job;

import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.platform.support.interfaces.vo.JobTemplateVO;
import com.admin.server.platform.support.interfaces.vo.SysJobCreateReqVO;
import com.admin.server.platform.support.interfaces.vo.SysJobUpdateReqVO;
import com.admin.server.platform.support.interfaces.vo.SysJobVO;
import com.admin.server.platform.support.infrastructure.persistence.po.SysJobDO;

import java.util.List;
import java.util.Map;

public interface SysJobService {
    Map<String, Object> overview();

    List<JobTemplateVO> templates();

    Map<String, Object> checkCron(String cronExpression);

    PageResult<SysJobVO> pageVo(Integer pageNo, Integer pageSize, String jobName, String jobGroup, Integer status);

    PageResult<SysJobDO> page(Integer pageNo, Integer pageSize, String jobName, String jobGroup, Integer status);

    SysJobDO getById(Long id);

    void create(SysJobCreateReqVO reqVO);

    void update(SysJobUpdateReqVO reqVO);

    void delete(Long id);

    void changeStatus(Long id, Integer status);

    void run(Long id);

    PageResult<SysJobDO> recyclePage(PageParam pageParam, String jobName, String jobGroup);

    void restore(Long id);

    void deletePermanent(Long id);
}
