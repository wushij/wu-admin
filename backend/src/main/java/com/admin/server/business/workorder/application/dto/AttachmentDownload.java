package com.admin.server.business.workorder.application.dto;

import java.io.InputStream;

/**
 * 附件下载的应用层出参。
 */
public record AttachmentDownload(String fileName, InputStream content) {
}
