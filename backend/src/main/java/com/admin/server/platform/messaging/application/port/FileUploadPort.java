package com.admin.server.platform.messaging.application.port;

import org.springframework.web.multipart.MultipartFile;

/**
 * 聊天附件上传端口。
 *
 * <p>文件存储属于平台支撑能力；消息上下文通过本端口上传，不直接依赖
 * {@code SysFileService} 与 {@code SysFileDO}。</p>
 */
public interface FileUploadPort {

    record StoredFile(Long id, String originalName, String fileName, String filePath, Long fileSize) {
    }

    StoredFile uploadChatImage(MultipartFile file);

    StoredFile uploadChatFile(MultipartFile file);
}
