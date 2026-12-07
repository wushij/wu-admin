package com.admin.server.platform.iam.application.post;

import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.platform.iam.infrastructure.persistence.po.PostDO;
import com.admin.server.platform.iam.interfaces.vo.PostCreateReqVO;
import com.admin.server.platform.iam.interfaces.vo.PostUpdateReqVO;

import java.util.List;

public interface PostService {

    List<PostDO> tree();

    List<PostDO> listEnabled();

    PostDO getById(Long id);

    void create(PostCreateReqVO reqVO);

    void update(PostUpdateReqVO reqVO);

    void delete(Long id);

    void move(Long id, Long parentId);

    PageResult<PostDO> recyclePage(PageParam pageParam, String postName, Integer status);

    void restore(Long id);

    void deletePermanent(Long id);
}
