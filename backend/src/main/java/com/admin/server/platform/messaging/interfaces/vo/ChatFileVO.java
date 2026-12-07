package com.admin.server.platform.messaging.interfaces.vo;

import lombok.Data;

/**
 * 聊天附件上传响应视图。
 *
 * <p>只暴露聊天场景需要的字段，不把文件模块的 {@code SysFileVO} 带进消息上下文。</p>
 */
@Data
public class ChatFileVO {

    private Long id;

    private String originalName;

    private String fileName;

    private String filePath;

    private Long fileSize;
}
