package com.admin.server.platform.support.application;
import com.admin.server.platform.support.api.FileFacade;

import com.admin.server.platform.support.application.file.SysFileService;
import com.admin.server.platform.support.infrastructure.persistence.po.SysFileDO;
import org.springframework.stereotype.Service;
import org.springframework.util.FileCopyUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;

/**
 * 文件能力契约实现：把纯数据上传入参适配为内部 {@link MultipartFile}。
 */
@Service
public class FileFacadeImpl implements FileFacade {

    private final SysFileService sysFileService;

    public FileFacadeImpl(SysFileService sysFileService) {
        this.sysFileService = sysFileService;
    }

    @Override
    public FileInfo uploadChatImage(FileUploadData data) {
        return toInfo(sysFileService.uploadChatImage(toMultipart(data)));
    }

    @Override
    public FileInfo uploadChatFile(FileUploadData data) {
        return toInfo(sysFileService.uploadChatFile(toMultipart(data)));
    }

    @Override
    public FileInfo uploadAiChatFile(FileUploadData data) {
        return toInfo(sysFileService.uploadAiChatFile(toMultipart(data)));
    }

    @Override
    public FileInfo uploadAiKnowledgeFile(FileUploadData data, Long knowledgeBaseId) {
        return toInfo(sysFileService.uploadAiKnowledgeFile(toMultipart(data), knowledgeBaseId));
    }

    @Override
    public FileInfo getById(Long id) {
        if (id == null || id <= 0) {
            return null;
        }
        SysFileDO file = sysFileService.getById(id);
        return file == null ? null : toInfo(file);
    }

    @Override
    public byte[] getFileBytesInternal(Long fileId) {
        return sysFileService.getFileBytesInternal(fileId);
    }

    @Override
    public long countForGroupSidebar(Long groupId, Boolean ungrouped, String fileCategory) {
        return sysFileService.countForGroupSidebar(groupId, ungrouped, fileCategory);
    }

    private FileInfo toInfo(SysFileDO file) {
        if (file == null) {
            return null;
        }
        return new FileInfo(file.getId(), file.getOriginalName(), file.getFileName(),
                file.getFilePath(), file.getUrl(), file.getFileSize(), file.getFileSuffix());
    }

    private MultipartFile toMultipart(FileUploadData data) {
        if (data == null) {
            throw new IllegalArgumentException("上传内容不能为空");
        }
        return new ByteArrayMultipartFile(
                "file",
                data.originalName() == null ? "file" : data.originalName(),
                data.contentType(),
                data.content() == null ? new byte[0] : data.content());
    }

    /**
     * 纯内存 MultipartFile 适配器，避免把 Spring Web 类型带入 api 契约。
     */
    private static final class ByteArrayMultipartFile implements MultipartFile {

        private final String name;
        private final String originalFilename;
        private final String contentType;
        private final byte[] content;

        private ByteArrayMultipartFile(String name, String originalFilename, String contentType, byte[] content) {
            this.name = name;
            this.originalFilename = originalFilename;
            this.contentType = contentType;
            this.content = content;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public String getOriginalFilename() {
            return originalFilename;
        }

        @Override
        public String getContentType() {
            return contentType;
        }

        @Override
        public boolean isEmpty() {
            return content.length == 0;
        }

        @Override
        public long getSize() {
            return content.length;
        }

        @Override
        public byte[] getBytes() {
            return content;
        }

        @Override
        public InputStream getInputStream() {
            return new ByteArrayInputStream(content);
        }

        @Override
        public void transferTo(File dest) throws IOException {
            FileCopyUtils.copy(content, dest);
        }
    }
}
