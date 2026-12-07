package com.admin.server.business.workorder.infrastructure.client;

import com.admin.server.business.workorder.application.port.AttachmentStoragePort;
import com.admin.server.framework.storage.FileStorageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

/**
 * 附件存储端口实现。
 *
 * <p>把 {@code (bucket, object)} 收敛在实现内部，对外只暴露单一 storageKey。
 * 同时兼容两类存量数据：
 * <ul>
 *   <li>新数据：{@code ticket/<object>}；</li>
 *   <li>历史数据：绝对路径（旧实现直接写本地磁盘）。</li>
 * </ul></p>
 */
@Slf4j
@Component
public class AttachmentStorageClient implements AttachmentStoragePort {

    /** 固定桶名，避免业务层感知桶概念 */
    private static final String BUCKET = "ticket";

    private final FileStorageService fileStorageService;

    public AttachmentStorageClient(FileStorageService fileStorageService) {
        this.fileStorageService = fileStorageService;
    }

    @Override
    public String store(String originalName, InputStream content, long size, String contentType) {
        String objectName = UUID.randomUUID().toString().replace("-", "") + "_" + sanitize(originalName);
        fileStorageService.uploadFile(BUCKET, objectName, content, contentType);
        return BUCKET + "/" + objectName;
    }

    @Override
    public InputStream load(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return null;
        }
        if (isLegacyAbsolutePath(storageKey)) {
            return loadLegacyPath(storageKey);
        }
        String[] parts = splitKey(storageKey);
        if (parts == null) {
            return null;
        }
        return fileStorageService.getFile(parts[0], parts[1]);
    }

    @Override
    public void delete(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return;
        }
        if (isLegacyAbsolutePath(storageKey)) {
            try {
                Files.deleteIfExists(Paths.get(storageKey));
            } catch (IOException e) {
                log.warn("历史附件删除失败 path={}", storageKey, e);
            }
            return;
        }
        String[] parts = splitKey(storageKey);
        if (parts != null) {
            fileStorageService.deleteFile(parts[0], parts[1]);
        }
    }

    private InputStream loadLegacyPath(String absolutePath) {
        try {
            return Files.newInputStream(Paths.get(absolutePath));
        } catch (IOException e) {
            log.warn("历史附件读取失败 path={}", absolutePath, e);
            return null;
        }
    }

    /**
     * 把 {@code bucket/object} 拆成两段；存量绝对路径返回 {@code null}。
     */
    private String[] splitKey(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return null;
        }
        if (isLegacyAbsolutePath(storageKey)) {
            return null;
        }
        int idx = storageKey.indexOf('/');
        if (idx <= 0) {
            return new String[]{BUCKET, storageKey};
        }
        return new String[]{storageKey.substring(0, idx), storageKey.substring(idx + 1)};
    }

    private boolean isLegacyAbsolutePath(String key) {
        return key.startsWith("/") || key.contains(":\\");
    }

    private String sanitize(String originalName) {
        if (originalName == null || originalName.isBlank()) {
            return "file";
        }
        Path path = Paths.get(originalName);
        Path fileName = path.getFileName();
        return fileName == null ? "file" : fileName.toString();
    }
}
