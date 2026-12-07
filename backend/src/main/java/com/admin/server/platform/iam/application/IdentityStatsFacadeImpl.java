package com.admin.server.platform.iam.application;

import com.admin.server.platform.iam.api.IdentityStatsFacade;
import com.admin.server.platform.iam.application.permission.DataScopeService;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.DeptMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserMapper;
import com.admin.server.platform.iam.infrastructure.persistence.po.DeptDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.function.Consumer;

/**
 * 组织维度统计契约实现：统计口径与用户/部门管理列表保持一致。
 */
@Service
public class IdentityStatsFacadeImpl implements IdentityStatsFacade {

    private final UserMapper userMapper;
    private final DeptMapper deptMapper;
    private final DataScopeService dataScopeService;

    public IdentityStatsFacadeImpl(UserMapper userMapper,
                                   DeptMapper deptMapper,
                                   DataScopeService dataScopeService) {
        this.userMapper = userMapper;
        this.deptMapper = deptMapper;
        this.dataScopeService = dataScopeService;
    }

    @Override
    public UserStats currentUserStats(LocalDateTime todayStart, LocalDateTime yesterdayStart) {
        long activeTotal = countUsers(wrapper -> wrapper.in(UserDO::getStatus, 0, 1));
        long pending = countUsers(wrapper -> wrapper.eq(UserDO::getStatus, 2));
        long disabled = countUsers(wrapper -> wrapper.eq(UserDO::getStatus, 0));
        long todayNew = countUsers(wrapper -> wrapper.in(UserDO::getStatus, 0, 1)
                .ge(UserDO::getCreateTime, todayStart));
        long yesterdayNew = countUsers(wrapper -> wrapper.in(UserDO::getStatus, 0, 1)
                .ge(UserDO::getCreateTime, yesterdayStart)
                .lt(UserDO::getCreateTime, todayStart));
        return new UserStats(activeTotal, pending, disabled, todayNew, yesterdayNew);
    }

    @Override
    public DeptStats currentDeptStats(LocalDateTime todayStart, LocalDateTime yesterdayStart) {
        long total = countDepts(wrapper -> {
        });
        long todayNew = countDepts(wrapper -> wrapper.ge(DeptDO::getCreateTime, todayStart));
        long yesterdayNew = countDepts(wrapper -> wrapper.ge(DeptDO::getCreateTime, yesterdayStart)
                .lt(DeptDO::getCreateTime, todayStart));
        return new DeptStats(total, todayNew, yesterdayNew);
    }

    private long countUsers(Consumer<LambdaQueryWrapper<UserDO>> customizer) {
        LambdaQueryWrapper<UserDO> wrapper = new LambdaQueryWrapper<>();
        customizer.accept(wrapper);
        dataScopeService.applyUserScope(wrapper);
        Long count = userMapper.selectCount(wrapper);
        return count == null ? 0L : count;
    }

    private long countDepts(Consumer<LambdaQueryWrapper<DeptDO>> customizer) {
        LambdaQueryWrapper<DeptDO> wrapper = new LambdaQueryWrapper<>();
        customizer.accept(wrapper);
        dataScopeService.applyDeptScope(wrapper);
        Long count = deptMapper.selectCount(wrapper);
        return count == null ? 0L : count;
    }
}
