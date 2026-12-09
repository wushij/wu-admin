package com.admin.server.platform.support.interfaces.controller;

import com.admin.server.framework.storage.FileContentTypes;
import com.admin.server.framework.storage.FileStorageProperties;
import com.admin.server.framework.storage.FileStorageService;
import com.admin.server.framework.storage.RoutingFileStorageService;
import com.admin.server.framework.storage.StorageObjectAccessGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * 本地文件访问 GET /files/**
 *
 * <p>统一经由 {@link RoutingFileStorageService} 的本地存储驱动流式读取与透明解密，
 * 避免开启文件落盘加密后直接向客户端吐出原始密文；同时强制执行符号链接真实路径校验、
 * 业务归属校验与 {@code X-Content-Type-Options: nosniff} 防护。</p>
 */
@Tag(name = "本地文件访问")
@RestController
@RequestMapping("/files")
@RequiredArgsConstructor
public class FileAccessController {

    private final FileStorageProperties fileStorageProperties;

    private final List<StorageObjectAccessGuard> accessGuards;

    private final RoutingFileStorageService routingFileStorageService;

    @Operation(summary = "本地文件访问与透明解密预览")
    @GetMapping("/**")
    public ResponseEntity<Resource> getFile(HttpServletRequest request) throws IOException {
        String uri = request.getRequestURI();
        int idx = uri.indexOf("/files/");
        String relative = idx >= 0 ? uri.substring(idx + "/files/".length()) : "";
        int q = relative.indexOf('?');
        if (q >= 0) {
            relative = relative.substring(0, q);
        }
        int hash = relative.indexOf('#');
        if (hash >= 0) {
            relative = relative.substring(0, hash);
        }
        try {
            // getRequestURI() 返回未解码的原始路径，中文、空格、百分号文件名必须显式解码
            relative = UriUtils.decode(relative, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        }
        // 统一分隔符并按路径段拒绝 ..，防止 public/../files 绕过归属校验
        String safeRelative = relative.replace('\\', '/');
        while (safeRelative.startsWith("/")) {
            safeRelative = safeRelative.substring(1);
        }
        if (!StringUtils.hasText(safeRelative) || hasTraversalSegment(safeRelative)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        String basePath = fileStorageProperties.getLocalPath();
        Path base = Paths.get(basePath).normalize().toAbsolutePath();
        Path full = base.resolve(safeRelative).normalize();
        if (!full.startsWith(base) || !Files.isRegularFile(full)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }

        // 符号链接真实路径校验：防止目录内存在指向宿主机敏感文件的软链接造成任意文件读取
        Path realBase;
        Path realFull;
        try {
            realBase = base.toRealPath();
            realFull = full.toRealPath();
        } catch (NoSuchFileException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        if (!realFull.startsWith(realBase) || !Files.isRegularFile(realFull)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        // 使用归一化后的相对路径判断 public/ 前缀，避免原始路径中的 . / .. 段影响判断
        String normalizedRelative = realBase.relativize(realFull).toString().replace('\\', '/');
        boolean isPublicObject = normalizedRelative.startsWith("public/");
        if (!isPublicObject && !canReadPrivateObject(normalizedRelative)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        FileStorageService localDriver = resolveLocalDriver();
        long size = localDriver != null
                ? localDriver.getFileSize("local", normalizedRelative)
                : Files.size(realFull);

        long start = 0L;
        long end = size > 0 ? size - 1 : -1L;
        boolean partial = false;
        String rangeHeader = request.getHeader(HttpHeaders.RANGE);
        if (size > 0 && StringUtils.hasText(rangeHeader) && rangeHeader.startsWith("bytes=")) {
            try {
                String spec = rangeHeader.substring("bytes=".length()).split(",")[0].trim();
                int dash = spec.indexOf('-');
                if (dash < 0) {
                    throw new NumberFormatException("缺少范围分隔符");
                }
                if (dash == 0) {
                    long suffixLength = Long.parseLong(spec.substring(1).trim());
                    if (suffixLength <= 0) {
                        throw new NumberFormatException("非法的后缀范围");
                    }
                    start = Math.max(0L, size - suffixLength);
                    end = size - 1;
                } else {
                    start = Long.parseLong(spec.substring(0, dash).trim());
                    String endPart = spec.substring(dash + 1).trim();
                    end = endPart.isEmpty() ? size - 1 : Long.parseLong(endPart);
                }
                if (start < 0 || start >= size || end < start) {
                    throw new NumberFormatException("范围超出文件大小");
                }
                end = Math.min(end, size - 1);
                partial = true;
            } catch (Exception e) {
                return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                        .header(HttpHeaders.CONTENT_RANGE, "bytes */" + size)
                        .build();
            }
        }

        long contentLength = partial ? (end - start + 1) : (size >= 0 ? size : -1L);
        InputStream stream;
        if (localDriver != null) {
            stream = partial
                    ? localDriver.getFile("local", normalizedRelative, start, contentLength)
                    : localDriver.getFile("local", normalizedRelative);
        } else {
            stream = Files.newInputStream(realFull);
            if (partial && start > 0) {
                long skipped = stream.skip(start);
                while (skipped < start) {
                    long more = stream.skip(start - skipped);
                    if (more <= 0) {
                        break;
                    }
                    skipped += more;
                }
            }
        }
        if (stream == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }

        String storageName = realFull.getFileName().toString();
        String probed = Files.probeContentType(realFull);
        String contentType = FileContentTypes.resolve(storageName, null, probed);

        String filenameParam = request.getParameter("filename");
        String dispositionParam = request.getParameter("disposition");
        boolean forceAttachment = "attachment".equalsIgnoreCase(dispositionParam)
                || FileContentTypes.shouldForceDownload(contentType);
        String responseContentType = forceAttachment ? "application/octet-stream" : contentType;

        ResponseEntity.BodyBuilder builder = ResponseEntity.status(
                        partial ? HttpStatus.PARTIAL_CONTENT : HttpStatus.OK)
                .header(HttpHeaders.CONTENT_TYPE, responseContentType)
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL,
                        isPublicObject ? "public, max-age=86400" : "private, max-age=3600");
        if (contentLength >= 0) {
            builder.contentLength(contentLength);
        }
        if (partial) {
            builder.header(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + size);
        }
        if (forceAttachment) {
            String downloadName = StringUtils.hasText(filenameParam) ? filenameParam : storageName;
            ContentDisposition cd = ContentDisposition.attachment()
                    .filename(downloadName, StandardCharsets.UTF_8)
                    .build();
            builder.header(HttpHeaders.CONTENT_DISPOSITION, cd.toString());
        }
        return builder.body(new InputStreamResource(stream));
    }

    private FileStorageService resolveLocalDriver() {
        if (routingFileStorageService == null) {
            return null;
        }
        return routingFileStorageService.driverFor("local");
    }

    /**
     * 判断相对路径是否包含 .. 路径段，防止 public/../files 之类的绕过。
     */
    private boolean hasTraversalSegment(String path) {
        if (!StringUtils.hasText(path)) {
            return false;
        }
        for (String segment : path.split("/")) {
            if ("..".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 依次询问业务模块的归属校验器；没有任何校验器负责该前缀时按 Fail-Closed 拒绝访问。
     * 旧路由只服务本地磁盘，无法确定 bucket，传 null 让守卫按 objectKey 匹配。
     */
    private boolean canReadPrivateObject(String objectName) {
        return StorageObjectAccessGuard.allowPrivateRead(accessGuards, null, objectName);
    }
}
