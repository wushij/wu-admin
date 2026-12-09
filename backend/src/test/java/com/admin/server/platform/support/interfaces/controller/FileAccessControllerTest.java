package com.admin.server.platform.support.interfaces.controller;

import com.admin.server.framework.storage.FileStorageProperties;
import com.admin.server.framework.storage.FileStorageService;
import com.admin.server.framework.storage.LocalFileStorageService;
import com.admin.server.framework.storage.RoutingFileStorageService;
import com.admin.server.framework.storage.Sm4CipherFileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FileAccessControllerTest {

    private static final String FILE_KEY = "unit-test-file-access-key-2026";

    @TempDir
    Path tempDir;

    private FileAccessController controller;
    private FileStorageService encryptedLocalDriver;

    @BeforeEach
    void setUp() throws Exception {
        Files.createDirectories(tempDir.resolve("files"));
        Files.writeString(tempDir.resolve("files/private.txt"), "secret");
        Files.createDirectories(tempDir.resolve("public"));
        Files.writeString(tempDir.resolve("public/logo.txt"), "logo");

        FileStorageProperties properties = new FileStorageProperties();
        properties.setLocalPath(tempDir.toString());

        LocalFileStorageService rawLocal = new LocalFileStorageService(tempDir.toString(), "");
        encryptedLocalDriver = new Sm4CipherFileStorageService(rawLocal, FILE_KEY, true);
        RoutingFileStorageService routing = mock(RoutingFileStorageService.class);
        when(routing.driverFor("local")).thenReturn(encryptedLocalDriver);

        controller = new FileAccessController(properties, List.of(), routing);
    }

    @Test
    @DisplayName("public/../files 路径穿越返回 403")
    void rejectsPlainTraversal() throws Exception {
        assertEquals(HttpStatus.FORBIDDEN,
                request("/api/files/public/../files/private.txt").getStatusCode());
    }

    @Test
    @DisplayName("public/%2e%2e/files 编码穿越返回 403")
    void rejectsEncodedTraversal() throws Exception {
        assertEquals(HttpStatus.FORBIDDEN,
                request("/api/files/public/%2e%2e/files/private.txt").getStatusCode());
    }

    @Test
    @DisplayName("public/ 明文文件正常访问返回 200 并带 nosniff 安全头")
    void servesPublicFile() throws Exception {
        ResponseEntity<Resource> resp = request("/api/files/public/logo.txt");
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        assertEquals("nosniff", resp.getHeaders().getFirst("X-Content-Type-Options"));
        assertNotNull(resp.getBody());
        assertEquals("logo", new String(resp.getBody().getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("落盘加密文件经 /files/** 读取时自动透明解密而非返回密文")
    void decryptsEncryptedLocalFileTransparently() throws Exception {
        String plain = "机密文档明文内容-SM4-GCM-Chunked-2026";
        encryptedLocalDriver.uploadFile("local", "public/encrypted.txt",
                new ByteArrayInputStream(plain.getBytes(StandardCharsets.UTF_8)), "text/plain");

        // 确认磁盘上落盘内容确实以加密魔数开头
        byte[] onDisk = Files.readAllBytes(tempDir.resolve("public/encrypted.txt"));
        assertEquals("WUADMENC", new String(onDisk, 0, 8, StandardCharsets.US_ASCII));

        ResponseEntity<Resource> resp = request("/api/files/public/encrypted.txt");
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        assertNotNull(resp.getBody());
        assertEquals(plain, new String(resp.getBody().getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("支持 Range 断点读取加密文件并返回 206")
    void supportsRangeForEncryptedFile() throws Exception {
        String plain = "0123456789abcdefghijklmnopqrstuvwxyz";
        encryptedLocalDriver.uploadFile("local", "public/range.txt",
                new ByteArrayInputStream(plain.getBytes(StandardCharsets.UTF_8)), "text/plain");

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRequestURI("/api/files/public/range.txt");
        req.addHeader(HttpHeaders.RANGE, "bytes=10-15");

        ResponseEntity<Resource> resp = controller.getFile(req);
        assertEquals(HttpStatus.PARTIAL_CONTENT, resp.getStatusCode());
        assertEquals("bytes 10-15/36", resp.getHeaders().getFirst(HttpHeaders.CONTENT_RANGE));
        assertNotNull(resp.getBody());
        assertEquals("abcdef", new String(resp.getBody().getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("SVG 或 attachment 强制下载时仅输出唯一一个 application/octet-stream Content-Type 头")
    void forceAttachmentEmitsSingleOctetStreamContentTypeHeader() throws Exception {
        Files.writeString(tempDir.resolve("public/xss.svg"), "<svg onload='alert(1)'/>", StandardCharsets.UTF_8);

        ResponseEntity<Resource> resp = request("/api/files/public/xss.svg");
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        assertEquals(java.util.List.of("application/octet-stream"), resp.getHeaders().get(HttpHeaders.CONTENT_TYPE));
        assertNotNull(resp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
        assertTrue(resp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION).startsWith("attachment"));
    }

    @Test
    @DisplayName("私有目录无守卫认领时按 Fail-Closed 默认返回 403 拒绝读取")
    void privateFileWithoutMatchingGuardIsForbiddenFailClosed() throws Exception {
        assertEquals(HttpStatus.FORBIDDEN,
                request("/api/files/files/private.txt").getStatusCode());

        Files.createDirectories(tempDir.resolve("ai-knowledge/1"));
        Files.writeString(tempDir.resolve("ai-knowledge/1/doc.txt"), "confidential");
        assertEquals(HttpStatus.FORBIDDEN,
                request("/api/files/ai-knowledge/1/doc.txt").getStatusCode());
    }

    private ResponseEntity<Resource> request(String uri) throws Exception {
        MockHttpServletRequest servletRequest = new MockHttpServletRequest();
        servletRequest.setRequestURI(uri);
        return controller.getFile(servletRequest);
    }
}
