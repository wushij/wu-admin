package com.admin.server.modules.infra.service.operlog.impl;

import com.admin.server.common.core.PageResult;
import com.admin.server.common.util.UserDisplayNames;
import com.admin.server.modules.infra.dal.dataobject.operlog.OperLogDO;
import com.admin.server.modules.system.dal.dataobject.user.UserDO;
import com.admin.server.modules.infra.dal.mysql.operlog.OperLogMapper;
import com.admin.server.modules.system.service.user.UserService;
import com.admin.server.modules.infra.service.operlog.OperLogService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import jakarta.annotation.Resource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class OperLogServiceImpl extends ServiceImpl<OperLogMapper, OperLogDO> implements OperLogService {

    /** 独立 logger：本类继承的 ServiceImpl 链上存在名为 log 的字段，直接用会与方法重载冲突 */
    private static final org.slf4j.Logger LOGGER =
            org.slf4j.LoggerFactory.getLogger(OperLogServiceImpl.class);

    /** 日志哈希链串行化锁：保证「读最新哈希 → 计算 → 写入」不被并发打断 */
    private static final Object LOG_CHAIN_LOCK = new Object();

    @Resource
    private UserService userService;

    @Resource
    private com.admin.server.modules.infra.framework.operlog.LogIntegrityService logIntegrityService;

    @Override
    public PageResult<OperLogDO> page(Integer pageNo, Integer pageSize, String title, String operName, Integer status) {
        Page<OperLogDO> pageParam = new Page<>(pageNo, pageSize);
        LambdaQueryWrapper<OperLogDO> wrapper = new LambdaQueryWrapper<>();
        wrapper.like(StringUtils.hasText(title), OperLogDO::getTitle, title)
                .eq(status != null, OperLogDO::getStatus, status);

        if (StringUtils.hasText(operName)) {
            String search = operName.trim();
            List<UserDO> matchedUsers = userService.searchUsersByKeyword(search);
            Set<String> searchKeys = new HashSet<>();
            searchKeys.add(search);
            for (UserDO u : matchedUsers) {
                if (StringUtils.hasText(u.getUsername())) {
                    searchKeys.add(u.getUsername());
                }
                if (StringUtils.hasText(u.getNickname())) {
                    searchKeys.add(u.getNickname());
                }
            }
            wrapper.and(w -> {
                int i = 0;
                for (String key : searchKeys) {
                    if (i++ > 0) {
                        w.or();
                    }
                    w.like(OperLogDO::getOperName, key);
                }
            });
        }

        wrapper.orderByDesc(OperLogDO::getOperTime);
        Page<OperLogDO> result = page(pageParam, wrapper);

        enrichOperName(result.getRecords());

        return PageResult.of(result.getRecords(), result.getTotal());
    }

    private void enrichOperName(List<OperLogDO> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        Set<String> operNames = records.stream()
                .map(OperLogDO::getOperName)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());
        if (operNames.isEmpty()) {
            return;
        }

        List<UserDO> users = userService.listUsersByUsernamesOrNicknames(operNames);

        Map<String, String> displayNameMap = new HashMap<>();
        for (UserDO u : users) {
            String displayName = UserDisplayNames.of(u.getNickname(), u.getUsername());
            if (StringUtils.hasText(u.getUsername())) {
                displayNameMap.put(u.getUsername(), displayName);
            }
            if (StringUtils.hasText(u.getNickname())) {
                displayNameMap.put(u.getNickname(), displayName);
            }
        }

        for (OperLogDO log : records) {
            if (StringUtils.hasText(log.getOperName()) && displayNameMap.containsKey(log.getOperName())) {
                log.setOperName(displayNameMap.get(log.getOperName()));
            }
        }
    }

    @Override
    @Async
    public void recordLog(OperLogDO operLog) {
        // 哈希链要求「读取最新哈希 → 计算 → 写入」三步原子，
        // 否则并发写入会让两条日志引用同一个 prevHash，形成分叉使链失效。
        // 这里用单实例内的同步块串行化；多实例部署时应改用数据库行锁或分布式锁，
        // 当前项目为单实例部署，同步块已足够且没有额外开销。
        synchronized (LOG_CHAIN_LOCK) {
            try {
                OperLogDO latest = getOne(new LambdaQueryWrapper<OperLogDO>()
                        .select(OperLogDO::getCurrHash)
                        .orderByDesc(OperLogDO::getId)
                        .last("LIMIT 1"));
                String latestHash = latest == null ? null : latest.getCurrHash();
                logIntegrityService.seal(operLog, latestHash);
            } catch (Exception e) {
                // 链哈希计算失败不应阻断日志落库：日志本身比链更重要
                LOGGER.warn("操作日志链哈希计算失败，本条日志将以无哈希形式写入: {}", e.getMessage());
            }
            save(operLog);
        }
    }

    @Override
    public void delete(Long id) {
        removeById(id);
    }

    @Override
    public void clean() {
        remove(new LambdaQueryWrapper<>());
    }
}
