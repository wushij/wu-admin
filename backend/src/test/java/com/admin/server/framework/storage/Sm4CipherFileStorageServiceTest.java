package com.admin.server.framework.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 文件落盘 SM4-CTR 加密装饰器测试。
 *
 * <p>覆盖：加密落盘、透明解密、逻辑长度、Range 随机访问、存量明文兼容、
 * 关闭开关透传、弱密钥拒绝七条路径。</p>
 */
class Sm4CipherFileStorageServiceTest {

    private static final String KEY = "unit-test-file-key-2026";

    @Test
    @DisplayName("上传后底层为密文，读取可还原明文")
    void encryptThenDecrypt() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        Sm4CipherFileStorageService service = new Sm4CipherFileStorageService(raw, KEY, true);

        String plain = "国密文件加密测试内容：Hello SM4-CTR! 0123456789";
        String url = service.uploadFile("local", "docs/test.txt",
                new ByteArrayInputStream(plain.getBytes(StandardCharsets.UTF_8)), "text/plain");

        byte[] stored = raw.store.get("docs/test.txt");
        assertNotNull(stored);
        // 落盘内容带魔数头，且不是明文
        assertArrayEquals(Sm4CipherFileStorageService.MAGIC_HEADER,
                java.util.Arrays.copyOf(stored, Sm4CipherFileStorageService.MAGIC_HEADER.length));
        assertFalse(new String(stored, StandardCharsets.UTF_8).contains("国密文件加密测试内容"));

        assertEquals(plain, new String(service.getFileBytes("local", "docs/test.txt"), StandardCharsets.UTF_8));
        assertEquals("/api/storage/files/local/docs/test.txt", url);
    }

    @Test
    @DisplayName("逻辑文件长度等于明文长度，不含 32 字节头部")
    void logicalSizeExcludesHeader() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        Sm4CipherFileStorageService service = new Sm4CipherFileStorageService(raw, KEY, true);

        byte[] plain = new byte[1000];
        new java.util.Random(42).nextBytes(plain);
        service.uploadFile("local", "bin/data.bin", new ByteArrayInputStream(plain), "application/octet-stream");

        assertEquals(1000, service.getFileSize("local", "bin/data.bin"));
        assertEquals(1000 + Sm4CipherFileStorageService.HEADER_SIZE,
                raw.getFileSize("local", "bin/data.bin"));
    }

    @Test
    @DisplayName("Range 读取在任意偏移（含非块边界）返回正确明文")
    void rangeReadAcrossBlockBoundary() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        Sm4CipherFileStorageService service = new Sm4CipherFileStorageService(raw, KEY, true);

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 500; i++) {
            sb.append((char) ('a' + (i % 26)));
        }
        byte[] plain = sb.toString().getBytes(StandardCharsets.UTF_8);
        service.uploadFile("local", "range.txt", new ByteArrayInputStream(plain), "text/plain");

        // 覆盖块内偏移、跨块、末尾截断三种情况
        int[][] cases = {{0, 16}, {5, 20}, {15, 2}, {31, 100}, {499, 10}};
        for (int[] c : cases) {
            int offset = c[0];
            int length = c[1];
            int expectedLength = Math.min(length, plain.length - offset);
            try (InputStream in = service.getFile("local", "range.txt", offset, length)) {
                assertNotNull(in, "offset=" + offset);
                byte[] actual = in.readAllBytes();
                assertEquals(expectedLength, actual.length, "offset=" + offset);
                assertArrayEquals(java.util.Arrays.copyOfRange(plain, offset, offset + expectedLength),
                        actual, "offset=" + offset);
            } catch (Exception e) {
                fail("Range 读取异常 offset=" + offset + ": " + e.getMessage());
            }
        }
    }

    @Test
    @DisplayName("存量明文文件读取时透明回放，不破坏历史资产")
    void legacyPlaintextIsTransparent() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        byte[] legacy = "历史未加密文件内容".getBytes(StandardCharsets.UTF_8);
        raw.store.put("legacy/old.txt", legacy);

        Sm4CipherFileStorageService service = new Sm4CipherFileStorageService(raw, KEY, true);

        assertArrayEquals(legacy, service.getFileBytes("local", "legacy/old.txt"));
        assertEquals(legacy.length, service.getFileSize("local", "legacy/old.txt"));
    }

    @Test
    @DisplayName("关闭加密开关时完全透传，落盘为明文")
    void disabledPassThrough() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        Sm4CipherFileStorageService service = new Sm4CipherFileStorageService(raw, KEY, false);

        byte[] plain = "明文透传".getBytes(StandardCharsets.UTF_8);
        service.uploadFile("local", "plain.txt", new ByteArrayInputStream(plain), "text/plain");

        assertArrayEquals(plain, raw.store.get("plain.txt"));
        assertArrayEquals(plain, service.getFileBytes("local", "plain.txt"));
    }

    @Test
    @DisplayName("密钥不足 16 字节时构造即失败")
    void weakKeyRejected() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        assertThrows(IllegalArgumentException.class,
                () -> new Sm4CipherFileStorageService(raw, "short-key", true));
    }

    /** 内存版存储驱动，便于不依赖真实磁盘验证加解密行为 */
    private static final class InMemoryFileStorage implements FileStorageService {
        private final Map<String, byte[]> store = new ConcurrentHashMap<>();

        @Override
        public String uploadFile(String bucketName, String objectName, InputStream inputStream, String contentType) {
            try {
                store.put(objectName, inputStream.readAllBytes());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return "/api/storage/files/" + bucketName + "/" + objectName;
        }

        @Override
        public InputStream getFile(String bucketName, String objectName) {
            byte[] data = store.get(objectName);
            return data == null ? null : new ByteArrayInputStream(data);
        }

        @Override
        public byte[] getFileBytes(String bucketName, String objectName) {
            return store.getOrDefault(objectName, new byte[0]);
        }

        @Override
        public void deleteFile(String bucketName, String objectName) {
            store.remove(objectName);
        }

        @Override
        public long getFileSize(String bucketName, String objectName) {
            byte[] data = store.get(objectName);
            return data == null ? -1L : data.length;
        }
    }
}
