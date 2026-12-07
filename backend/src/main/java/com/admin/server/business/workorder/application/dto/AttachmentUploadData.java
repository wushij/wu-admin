package com.admin.server.business.workorder.application.dto;

import java.io.InputStream;

/**
 * 附件上传的应用层入参。
 *
 * <p>刻意不接收 {@code MultipartFile}：应用层不得依赖 Web 类型，
 * 由接口层完成协议对象到流的转换。</p>
 */
public record AttachmentUploadData(
        String originalName,
        InputStream content,
        long size,
        String contentType) {
}
