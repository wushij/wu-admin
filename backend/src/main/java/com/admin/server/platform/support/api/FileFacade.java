package com.admin.server.platform.support.api;

/**
 * 文件能力契约（供兄弟上下文上传/读取文件，不暴露 {@code SysFileDO} 与
 * Spring {@code MultipartFile}）。
 */
public interface FileFacade {

    record FileInfo(Long id, String originalName, String fileName, String filePath,
                    String url, Long fileSize, String fileSuffix) {
    }

    record FileUploadData(String originalName, String contentType, byte[] content) {
    }

    FileInfo uploadChatImage(FileUploadData data);

    FileInfo uploadChatFile(FileUploadData data);

    FileInfo uploadAiChatFile(FileUploadData data);

    FileInfo uploadAiKnowledgeFile(FileUploadData data, Long knowledgeBaseId);

    /** 按 ID 读取文件元数据（不做组织数据范围校验，仅供内部引用场景） */
    FileInfo getById(Long id);

    /** 读取文件字节内容（内部链路，不做组织数据范围校验） */
    byte[] getFileBytesInternal(Long fileId);

    long countForGroupSidebar(Long groupId, Boolean ungrouped, String fileCategory);
}
