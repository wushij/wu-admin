package com.admin.server.platform.support.application.job.impl;

import com.admin.server.common.core.PageResult;
import com.admin.server.platform.support.infrastructure.persistence.po.SysJobLogDO;
import com.admin.server.platform.support.infrastructure.persistence.mapper.SysJobLogMapper;
import com.admin.server.platform.support.application.job.SysJobLogService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class SysJobLogServiceImpl extends ServiceImpl<SysJobLogMapper, SysJobLogDO> implements SysJobLogService {

    @Override
    public void recordLog(SysJobLogDO log) {
        super.save(log);
    }

    @Override
    public PageResult<SysJobLogDO> page(Integer pageNo, Integer pageSize, String jobName, String jobGroup, Integer status) {
        Page<SysJobLogDO> pageParam = new Page<>(pageNo, pageSize);
        LambdaQueryWrapper<SysJobLogDO> wrapper = new LambdaQueryWrapper<>();
        wrapper.like(StringUtils.hasText(jobName), SysJobLogDO::getJobName, jobName)
                .eq(StringUtils.hasText(jobGroup), SysJobLogDO::getJobGroup, jobGroup)
                .eq(status != null, SysJobLogDO::getStatus, status)
                .orderByDesc(SysJobLogDO::getStartTime);
        Page<SysJobLogDO> result = page(pageParam, wrapper);
        return PageResult.of(result.getRecords(), result.getTotal());
    }

    @Override
    public Map<String, Object> statistics() {
        Map<String, Object> result = new HashMap<>();
        long total = count();
        long successCount = count(new LambdaQueryWrapper<SysJobLogDO>().eq(SysJobLogDO::getStatus, 0));
        long failCount = count(new LambdaQueryWrapper<SysJobLogDO>().eq(SysJobLogDO::getStatus, 1));
        List<Map<String, Object>> dailyStats = baseMapper.selectDailyStats();
        result.put("totalCount", total);
        result.put("successCount", successCount);
        result.put("failCount", failCount);
        result.put("dailyStats", dailyStats);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cleanAll() {
        baseMapper.deletePhysicalAll();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cleanScope(String jobName, String jobGroup) {
        if (!StringUtils.hasText(jobName) && !StringUtils.hasText(jobGroup)) {
            cleanAll();
            return;
        }
        baseMapper.deletePhysicalScope(jobName, jobGroup);
    }

    @Override
    public int cleanOlderThan(int days) {
        if (days <= 0) {
            return 0;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
        return baseMapper.deletePhysicalOlderThan(cutoff);
    }
}
