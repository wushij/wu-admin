package com.admin.server.business.workorder.application.port;

import java.io.InputStream;

/**
 * 附件存储端口。
 *
 * <p>把 {@code (bucket, object)} 双参数收敛为单一 {@code storageKey}，
 * 业务层不需要感知桶概念。实现方负责兼容存量绝对路径。</p>
 */
public interface AttachmentStoragePort {

    /**
     * 上传并返回 storageKey，格式为 {@code ticket/<uuid>_<原文件名>}。
     */
    String store(String originalName, InputStream content, long size, String contentType);

    /**
     * 按 storageKey 读取；不存在返回 {@code null}。
     */
    InputStream load(String storageKey);

    /**
     * 按 storageKey 删除。
     */
    void delete(String storageKey);
}
