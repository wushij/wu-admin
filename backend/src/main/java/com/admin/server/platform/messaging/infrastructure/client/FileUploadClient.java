package com.admin.server.platform.messaging.infrastructure.client;

import com.admin.server.platform.messaging.application.port.FileUploadPort;
import com.admin.server.platform.support.api.FileFacade;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * 聊天附件上传端口实现（防腐层）。
 *
 * <p>只依赖 {@code platform/support/api/FileFacade}，把 Spring
 * {@code MultipartFile} 转换为纯数据入参后调用。</p>
 */
@Component
public class FileUploadClient implements FileUploadPort {

    private final FileFacade fileFacade;

    public FileUploadClient(FileFacade fileFacade) {
        this.fileFacade = fileFacade;
    }

    @Override
    public StoredFile uploadChatImage(MultipartFile file) {
        return toStored(fileFacade.uploadChatImage(toData(file)));
    }

    @Override
    public StoredFile uploadChatFile(MultipartFile file) {
        return toStored(fileFacade.uploadChatFile(toData(file)));
    }

    private FileFacade.FileUploadData toData(MultipartFile file) {
        try {
            return new FileFacade.FileUploadData(
                    file.getOriginalFilename(), file.getContentType(), file.getBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("读取上传文件失败", e);
        }
    }

    private StoredFile toStored(FileFacade.FileInfo file) {
        if (file == null) {
            return null;
        }
        return new StoredFile(file.id(), file.originalName(), file.fileName(),
                file.filePath(), file.fileSize());    }
}
