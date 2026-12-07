package com.admin.server.platform.assistant.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.common.core.CommonResult;
import com.admin.server.framework.security.core.service.SecurityUtils;
import com.admin.server.platform.assistant.interfaces.vo.AiChatAttachmentVO;
import com.admin.server.platform.assistant.interfaces.vo.AiChatHistoryItemVO;
import com.admin.server.platform.assistant.interfaces.vo.AiChatStreamReqVO;
import com.admin.server.platform.assistant.interfaces.vo.AiConversationVO;
import com.admin.server.platform.assistant.interfaces.vo.AiModelRespVO;
import com.admin.server.platform.assistant.application.AiChatAttachmentService;
import com.admin.server.platform.assistant.application.AiChatLogService;
import com.admin.server.platform.assistant.application.AiChatService;
import com.admin.server.platform.assistant.application.AiModelService;
import com.admin.server.platform.assistant.application.search.WebSearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;

/**
 * AI wu助手对话 API（登录即可使用，无需菜单权限）
 */
@Tag(name = "AI wu助手对话")
@RestController
@RequestMapping("/ai/chat")
@RequiredArgsConstructor
public class AiChatController {

    private final AiChatService aiChatService;

    private final AiModelService aiModelService;

    private final AiChatLogService aiChatLogService;

    private final AiChatAttachmentService aiChatAttachmentService;

    private final WebSearchService webSearchService;

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "流式对话（SSE 增量推送，事件: delta/done/error）")
    public SseEmitter stream(@RequestBody AiChatStreamReqVO reqVO, HttpServletResponse response) {
        // 关闭反代缓冲：Nginx 尊重 X-Accel-Buffering:no 对本响应禁用 proxy_buffering，
        // 否则 SSE 会被整段缓冲导致“非流式”（本地直连无代理故正常）
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-cache");
        Long userId = SecurityUtils.getLoginUserIdOrZero();
        String username = SecurityUtils.getLoginUsername();
        return aiChatService.stream(reqVO, userId, username);
    }

    @GetMapping("/models")
    @Operation(summary = "启用中的模型列表（悬浮窗模型选择器）")
    public CommonResult<List<AiModelRespVO>> models() {
        return CommonResult.success(aiModelService.listEnabled());
    }

    @GetMapping("/capabilities")
    @Operation(summary = "查询 AI 助手当前联网搜索可用能力与生效引擎摘要")
    public CommonResult<Map<String, Object>> capabilities() {
        boolean enabled = webSearchService.isCapabilityEnabled();
        String summary = enabled ? webSearchService.resolveActiveSummary() : "未启用联网搜索";
        return CommonResult.success(Map.of(
                "webSearchEnabled", enabled,
                "engineSummary", summary
        ));
    }

    @GetMapping("/conversations")
    @Operation(summary = "我的历史会话列表（仅本人，最近优先）")
    public CommonResult<List<AiConversationVO>> conversations() {
        Long userId = SecurityUtils.getLoginUserIdOrZero();
        return CommonResult.success(aiChatLogService.listConversations(userId));
    }

    @GetMapping("/history")
    @Operation(summary = "指定会话的问答序列（仅本人，用于恢复续聊）")
    public CommonResult<List<AiChatHistoryItemVO>> history(@RequestParam String conversationId) {
        Long userId = SecurityUtils.getLoginUserIdOrZero();
        return CommonResult.success(aiChatLogService.listHistory(userId, conversationId));
    }

    @DeleteMapping("/conversations/clean")
    @Operation(summary = "清空我的所有历史会话（仅本人）")
    public CommonResult<Boolean> cleanConversations() {
        Long userId = SecurityUtils.getLoginUserIdOrZero();
        if (userId <= 0) {
            return CommonResult.error(401, "请先登录");
        }
        aiChatLogService.cleanUserConversations(userId);
        return CommonResult.success(true);
    }

    @DeleteMapping("/conversations/{conversationId}")
    @Operation(summary = "删除指定历史会话（仅本人）")
    public CommonResult<Boolean> deleteConversation(@PathVariable String conversationId) {
        Long userId = SecurityUtils.getLoginUserIdOrZero();
        if (userId <= 0) {
            return CommonResult.error(401, "请先登录");
        }
        aiChatLogService.deleteConversation(userId, conversationId);
        return CommonResult.success(true);
    }

    @PostMapping(value = "/attachment", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "上传并解析对话附件（图片/文档，登录即可使用）")
    public CommonResult<AiChatAttachmentVO> uploadAttachment(@RequestParam("file") MultipartFile file) {
        Long userId = SecurityUtils.getLoginUserIdOrZero();
        if (userId <= 0) {
            return CommonResult.error(401, "请先登录后使用附件上传");
        }
        return CommonResult.success(aiChatAttachmentService.uploadAndParse(file));
    }

    @DeleteMapping("/messages/{logId}")
    @Operation(summary = "删除本人的单轮问答记录（同步移除该轮上下文）")
    public CommonResult<Map<String, Object>> deleteMessage(@PathVariable Long logId) {
        Long userId = SecurityUtils.getLoginUserIdOrZero();
        if (userId <= 0) {
            return CommonResult.error(401, "请先登录");
        }
        boolean deleted = aiChatLogService.deleteMessageRound(userId, logId);
        return CommonResult.success(Map.of(
                "deleted", deleted,
                "deletedIds", deleted ? List.of(logId) : List.of()
        ));
    }

    @DeleteMapping("/conversations/{conversationId}/last-round")
    @Operation(summary = "删除指定会话的最后一条记录（中断/失败轮次兜底）")
    public CommonResult<Boolean> deleteLastRound(@PathVariable String conversationId) {
        Long userId = SecurityUtils.getLoginUserIdOrZero();
        if (userId <= 0) {
            return CommonResult.error(401, "请先登录");
        }
        return CommonResult.success(aiChatLogService.deleteLastRound(userId, conversationId));
    }
}
