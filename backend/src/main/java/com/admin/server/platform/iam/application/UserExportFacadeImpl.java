package com.admin.server.platform.iam.application;

import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.platform.iam.api.UserExportFacade;
import com.admin.server.platform.iam.application.user.UserQueryService;
import com.admin.server.platform.iam.application.user.dto.UserView;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 用户分页导出契约实现。
 */
@Service
public class UserExportFacadeImpl implements UserExportFacade {

    private final UserQueryService userService;

    public UserExportFacadeImpl(UserQueryService userService) {
        this.userService = userService;
    }

    @Override
    public PageResult<UserExportInfo> pageUsers(UserPageQuery query) {
        PageParam pageParam = new PageParam();
        pageParam.setPageNo(query.pageNo() <= 0 ? 1 : query.pageNo());
        pageParam.setPageSize(query.pageSize() <= 0 ? 10 : query.pageSize());

        PageResult<UserView> page = userService.page(pageParam, query.keyword(), query.username(),
                query.mobile(), query.status(), query.deptId(), query.postId(), null);
        List<UserExportInfo> list = page.getList() == null ? List.of() : page.getList().stream()
                .map(user -> new UserExportInfo(
                        user.getId(),
                        user.getUsername(),
                        user.getNickname(),
                        user.getMobile(),
                        user.getEmail(),
                        user.getStatus(),
                        user.getDeptName(),
                        user.getRoleIds(),
                        user.getPostNames(),
                        user.getCreateTime()))
                .toList();
        return PageResult.of(list, page.getTotal());
    }
}
