package com.admin.server.platform.support.application.recycle.impl;
import lombok.RequiredArgsConstructor;

import com.admin.server.platform.support.interfaces.vo.RecycleSummaryVO;
import com.admin.server.platform.support.infrastructure.persistence.mapper.RecycleCenterMapper;
import com.admin.server.platform.support.application.recycle.RecycleCenterService;
import com.admin.server.shared.application.port.RecycleSummaryContributor;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 回收站汇总。
 *
 * <p>底座只统计自身负责的通用数据；业务表（工单、审批单等）由各模块实现
 * {@link RecycleSummaryContributor} 主动贡献，新增业务时本类无需改动。</p>
 */
@Service
@RequiredArgsConstructor
public class RecycleCenterServiceImpl implements RecycleCenterService {

    private final RecycleCenterMapper recycleCenterMapper;

    private final List<RecycleSummaryContributor> contributors;

    @Override
    public RecycleSummaryVO summary() {
        RecycleSummaryVO vo = new RecycleSummaryVO();
        vo.setUser(recycleCenterMapper.countDeletedUsers());
        vo.setRole(recycleCenterMapper.countDeletedRoles());
        vo.setMenu(recycleCenterMapper.countDeletedMenus());
        vo.setDept(recycleCenterMapper.countDeletedDepts());
        vo.setPost(recycleCenterMapper.countDeletedPosts());
        vo.setDict(recycleCenterMapper.countDeletedDictTypes());
        vo.setDictData(recycleCenterMapper.countDeletedDictData());
        vo.setAnnounce(recycleCenterMapper.countDeletedAnnounces());
        vo.setJob(recycleCenterMapper.countDeletedJobs());
        vo.setJobLog(recycleCenterMapper.countDeletedJobLogs());
        vo.setFile(recycleCenterMapper.countDeletedFiles());
        vo.setGen(recycleCenterMapper.countDeletedGenTables());

        // 业务表由各模块贡献，底座不硬编码
        Map<String, Long> contributed = contributors == null ? Map.of()
                : contributors.stream().collect(Collectors.toMap(
                        RecycleSummaryContributor::bizType,
                        RecycleSummaryContributor::countDeleted,
                        Long::sum));
        vo.setTicket(contributed.getOrDefault(RecycleSummaryContributor.BIZ_TICKET, 0L));
        vo.setApproval(contributed.getOrDefault(RecycleSummaryContributor.BIZ_APPROVAL, 0L));

        vo.setTotal(vo.getUser() + vo.getRole() + vo.getMenu() + vo.getDept()
                + vo.getPost() + vo.getTicket() + vo.getApproval() + vo.getDict()
                + vo.getDictData() + vo.getAnnounce() + vo.getJob() + vo.getJobLog()
                + vo.getFile() + vo.getGen());
        return vo;
    }
}
