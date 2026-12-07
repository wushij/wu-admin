package com.admin.server.platform.messaging.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.common.core.CommonResult;
import com.admin.server.common.util.BeanMappingUtils;
import com.admin.server.platform.messaging.interfaces.vo.NoticeVO;
import com.admin.server.framework.security.core.service.SecurityUtils;
import com.admin.server.platform.messaging.infrastructure.persistence.po.NoticeDO;
import com.admin.server.platform.messaging.application.NoticeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import lombok.Data;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "站内消息")
@RestController
@RequestMapping("/system/notice")
@RequiredArgsConstructor
public class NoticeController {

    private final NoticeService noticeService;

    @Operation(summary = "我的未读数")
    @GetMapping("/unread-count")
    public CommonResult<Long> unreadCount() {
        return CommonResult.success(noticeService.unreadCount(SecurityUtils.getLoginUserIdOrZero()));
    }

    @Operation(summary = "我的消息列表")
    @GetMapping("/my-list")
    public CommonResult<List<NoticeVO>> myList() {
        return CommonResult.success(BeanMappingUtils.copyListProperties(
                noticeService.myList(SecurityUtils.getLoginUserIdOrZero()), NoticeVO.class));
    }

    @Operation(summary = "标记消息已读")
    @PutMapping("/read")
    public CommonResult<Boolean> read(@RequestBody NoticeReadReqVO reqVO) {
        noticeService.markRead(SecurityUtils.getLoginUserIdOrZero(), reqVO.getId());
        return CommonResult.success(true);
    }

    @Operation(summary = "全部标记已读")
    @PutMapping("/read-all")
    public CommonResult<Boolean> readAll() {
        noticeService.markAllRead(SecurityUtils.getLoginUserIdOrZero());
        return CommonResult.success(true);
    }

    @Operation(summary = "删除单条消息")
    @DeleteMapping("/{id}")
    public CommonResult<Boolean> deleteNotice(@PathVariable("id") Long id) {
        noticeService.deleteNotice(SecurityUtils.getLoginUserIdOrZero(), id);
        return CommonResult.success(true);
    }

    @Data
    public static class NoticeReadReqVO {
        private Long id;
    }
}
