package com.admin.server.platform.iam.application.post.impl;
import lombok.RequiredArgsConstructor;

import com.admin.server.common.exception.BusinessException;
import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.common.util.BeanMappingUtils;
import com.admin.server.platform.iam.infrastructure.persistence.po.PostDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.PostUserCountVO;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserPostDO;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.PostMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserPostMapper;
import com.admin.server.platform.iam.application.post.PostService;
import com.admin.server.platform.iam.interfaces.vo.PostCreateReqVO;
import com.admin.server.platform.iam.interfaces.vo.PostUpdateReqVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.admin.server.framework.log.core.OperLogDiffUtils;
import com.admin.server.framework.log.core.OperLogContext;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PostServiceImpl extends ServiceImpl<PostMapper, PostDO> implements PostService {

    private final UserPostMapper userPostMapper;

    @Override
    public List<PostDO> tree() {
        List<PostDO> list = list(new LambdaQueryWrapper<PostDO>().orderByAsc(PostDO::getSort));
        fillUserCount(list);
        return buildTree(list, 0L);
    }

    @Override
    public List<PostDO> listEnabled() {
        return list(new LambdaQueryWrapper<PostDO>()
                .eq(PostDO::getStatus, 1)
                .orderByAsc(PostDO::getSort));
    }

    @Override
    public PostDO getById(Long id) {
        PostDO post = super.getById(id);
        if (post == null) {
            throw new BusinessException(404, "岗位不存在");
        }
        return post;
    }

    @Override
    public void create(PostCreateReqVO reqVO) {
        PostDO post = BeanMappingUtils.copyProperties(reqVO, PostDO.class);
        assertPostCodeUnique(post.getPostCode(), null);
        if (post.getParentId() == null) {
            post.setParentId(0L);
        }
        if (post.getStatus() == null) {
            post.setStatus(1);
        }
        save(post);
    }

    @Override
    public void update(PostUpdateReqVO reqVO) {
        PostDO post = BeanMappingUtils.copyProperties(reqVO, PostDO.class);
        PostDO oldPost = super.getById(post.getId());
        if (oldPost == null) {
            throw new BusinessException(404, "岗位不存在");
        }
        
        // 计算变更明细并记录操作日志
        List<String> diffItems = OperLogDiffUtils.diff(oldPost, post);
        if (!diffItems.isEmpty()) {
            OperLogContext.setDiffItems(diffItems);
            OperLogContext.setAction("修改岗位「" + oldPost.getPostName() + "」: " + String.join("；", diffItems));
        }

        assertPostCodeUnique(post.getPostCode(), post.getId());
        Long parentId = post.getParentId();
        if (parentId != null && parentId.equals(post.getId())) {
            throw new BusinessException("上级岗位不能选择自己");
        }
        updateById(post);
    }

    @Override
    public void delete(Long id) {
        PostDO post = super.getById(id);
        long childCount = count(new LambdaQueryWrapper<PostDO>().eq(PostDO::getParentId, id));
        if (childCount > 0) {
            throw new BusinessException("存在子岗位，无法删除");
        }
        long userCount = userPostMapper.selectCount(new LambdaQueryWrapper<UserPostDO>().eq(UserPostDO::getPostId, id));
        if (userCount > 0) {
            throw new BusinessException("岗位下仍有 " + userCount + " 名关联用户，无法删除");
        }
        OperLogContext.setAction("删除岗位「" + OperLogContext.displayName(post == null ? null : post.getPostName(), id) + "」");
        removeById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void move(Long id, Long parentId) {
        PostDO post = super.getById(id);
        if (post == null) {
            throw new BusinessException(404, "岗位不存在");
        }
        parentId = parentId == null ? 0L : parentId;
        if (id.equals(parentId)) {
            throw new BusinessException("不能移动到自身");
        }
        if (parentId > 0 && isDescendant(id, parentId)) {
            throw new BusinessException("不能移动到子岗位下");
        }
        post.setParentId(parentId);
        updateById(post);
    }

    @Override
    public PageResult<PostDO> recyclePage(PageParam pageParam, String postName, Integer status) {
        Page<PostDO> page = new Page<>(pageParam.getPageNo(), pageParam.getPageSize());
        Page<PostDO> deletedPage = (Page<PostDO>) baseMapper.selectDeletedPage(page, postName, status);
        return PageResult.of(deletedPage.getRecords(), deletedPage.getTotal());
    }

    @Override
    public void restore(Long id) {
        OperLogContext.setAction("恢复岗位");
        int rows = baseMapper.restoreById(id);
        if (rows == 0) {
            throw new BusinessException(404, "回收站岗位不存在");
        }
    }

    @Override
    public void deletePermanent(Long id) {
        OperLogContext.setAction("彻底删除岗位");
        int rows = baseMapper.deletePhysicalById(id);
        if (rows == 0) {
            throw new BusinessException(404, "回收站岗位不存在");
        }
    }

    private boolean isDescendant(Long ancestorId, Long nodeId) {
        PostDO node = super.getById(nodeId);
        while (node != null && node.getParentId() != null && node.getParentId() > 0) {
            if (node.getParentId().equals(ancestorId)) {
                return true;
            }
            node = super.getById(node.getParentId());
        }
        return false;
    }

    private void assertPostCodeUnique(String postCode, Long excludeId) {
        LambdaQueryWrapper<PostDO> wrapper = new LambdaQueryWrapper<PostDO>().eq(PostDO::getPostCode, postCode);
        if (excludeId != null) {
            wrapper.ne(PostDO::getId, excludeId);
        }
        if (count(wrapper) > 0) {
            throw new BusinessException("岗位编码已存在");
        }
    }

    private void fillUserCount(List<PostDO> posts) {
        if (posts.isEmpty()) {
            return;
        }
        List<Long> postIds = posts.stream().map(PostDO::getId).filter(java.util.Objects::nonNull).toList();
        Map<Long, Long> countMap = userPostMapper.selectUserCountByPostIds(postIds).stream()
                .collect(Collectors.toMap(PostUserCountVO::getPostId, PostUserCountVO::getUserCount));
        posts.forEach(p -> p.setUserCount(countMap.getOrDefault(p.getId(), 0L)));
    }

    private List<PostDO> buildTree(List<PostDO> list, Long parentId) {
        List<PostDO> tree = new ArrayList<>();
        for (PostDO post : list) {
            Long pid = post.getParentId() == null ? 0L : post.getParentId();
            if (pid.equals(parentId)) {
                post.setChildren(buildTree(list, post.getId()));
                tree.add(post);
            }
        }
        return tree;
    }
}
