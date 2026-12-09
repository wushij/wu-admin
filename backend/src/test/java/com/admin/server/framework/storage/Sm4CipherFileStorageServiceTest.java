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
 * 关闭开关透传、弱密钥拒绝、关闭开关后仍可读存量密文、密钥变更与密钥缺失的明确报错。</p>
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
    @DisplayName("逻辑文件长度等于明文长度，不含 32 字节头部与每块 16 字节认证标签")
    void logicalSizeExcludesHeader() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        Sm4CipherFileStorageService service = new Sm4CipherFileStorageService(raw, KEY, true);

        byte[] plain = new byte[1000];
        new java.util.Random(42).nextBytes(plain);
        service.uploadFile("local", "bin/data.bin", new ByteArrayInputStream(plain), "application/octet-stream");

        assertEquals(1000, service.getFileSize("local", "bin/data.bin"));
        assertEquals(1000 + Sm4CipherFileStorageService.HEADER_SIZE + Sm4CipherFileStorageService.GCM_TAG_SIZE,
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
    @DisplayName("关闭加密时非法短密钥不影响明文读写")
    void disabledWithWeakKeyStillServesPlainText() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        // 关闭开关时密钥非法只影响存量加密文件的读取，不能阻断明文读写
        Sm4CipherFileStorageService service = new Sm4CipherFileStorageService(raw, "short-key", false);

        byte[] plain = "关闭加密时的明文".getBytes(StandardCharsets.UTF_8);
        service.uploadFile("local", "plain-weak-key.txt", new ByteArrayInputStream(plain), "text/plain");

        assertArrayEquals(plain, service.getFileBytes("local", "plain-weak-key.txt"));
    }

    @Test
    @DisplayName("密钥不足 16 字节时构造即失败")
    void weakKeyRejected() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        assertThrows(IllegalArgumentException.class,
                () -> new Sm4CipherFileStorageService(raw, "short-key", true));
    }

    @Test
    @DisplayName("关闭开关后仍能读取此前加密的文件，回滚不会读出乱码")
    void encryptedFileReadableAfterSwitchOff() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        Sm4CipherFileStorageService enabled = new Sm4CipherFileStorageService(raw, KEY, true);
        byte[] plain = "回滚后仍要能读的存量加密文件".getBytes(StandardCharsets.UTF_8);
        enabled.uploadFile("local", "rollback.txt", new ByteArrayInputStream(plain), "text/plain");

        // 关闭开关只影响「新上传是否加密」，存量加密文件仍按魔数识别并解密
        Sm4CipherFileStorageService disabled = new Sm4CipherFileStorageService(raw, KEY, false);
        assertArrayEquals(plain, disabled.getFileBytes("local", "rollback.txt"));
        assertEquals(plain.length, disabled.getFileSize("local", "rollback.txt"),
                "关闭开关后逻辑长度也必须扣掉加密头部");
    }

    @Test
    @DisplayName("换密钥后读取存量加密文件报明确错误，而不是返回乱码")
    void changedKeyReportsExplicitError() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        new Sm4CipherFileStorageService(raw, KEY, true)
                .uploadFile("local", "changed.txt",
                        new ByteArrayInputStream("secret".getBytes(StandardCharsets.UTF_8)), "text/plain");

        Sm4CipherFileStorageService otherKey = new Sm4CipherFileStorageService(raw, "another-16b-key!", false);
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> otherKey.getFileBytes("local", "changed.txt"));
        assertTrue(ex.getMessage().contains("密钥"), "错误信息应指出密钥不一致: " + ex.getMessage());
    }

    @Test
    @DisplayName("未配置密钥时读取加密文件报明确错误")
    void missingKeyReportsExplicitError() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        new Sm4CipherFileStorageService(raw, KEY, true)
                .uploadFile("local", "nokey.txt",
                        new ByteArrayInputStream("secret".getBytes(StandardCharsets.UTF_8)), "text/plain");

        Sm4CipherFileStorageService noKey = new Sm4CipherFileStorageService(raw, "", false);
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> noKey.getFileBytes("local", "nokey.txt"));
        assertTrue(ex.getMessage().contains("未配置"), "错误信息应指出密钥未配置: " + ex.getMessage());

        // 没有密钥时明文文件仍可正常读取
        byte[] plain = "无密钥也能读明文".getBytes(StandardCharsets.UTF_8);
        raw.store.put("plain-without-key.txt", plain);
        assertArrayEquals(plain, noKey.getFileBytes("local", "plain-without-key.txt"));
    }

    @Test
    @DisplayName("头部记录密钥指纹，用于识别密钥变更")
    void headerRecordsKeyFingerprint() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        new Sm4CipherFileStorageService(raw, KEY, true)
                .uploadFile("local", "fp.txt",
                        new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8)), "text/plain");

        byte[] stored = raw.store.get("fp.txt");
        boolean fingerprintPresent = false;
        for (int i = 10; i < 14; i++) {
            fingerprintPresent |= stored[i] != 0;
        }
        assertTrue(fingerprintPresent, "头部保留区应写入密钥指纹，否则换密钥后只能解出乱码");
    }

    @Test
    @DisplayName("v2 分块 SM4-GCM：篡改任意单字节或截断密文必须触发完整性校验失败")
    void v2DetectsBitFlipAndTruncation() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        Sm4CipherFileStorageService service = new Sm4CipherFileStorageService(raw, KEY, true);

        // 构造跨块文件（超过 64 KiB），同时覆盖中间块与尾块
        byte[] plain = new byte[Sm4CipherFileStorageService.CHUNK_PLAIN_SIZE + 512];
        new java.util.Random(7).nextBytes(plain);
        service.uploadFile("local", "multi.bin", new ByteArrayInputStream(plain), "application/octet-stream");

        assertEquals(plain.length, service.getFileSize("local", "multi.bin"));
        assertArrayEquals(plain, service.getFileBytes("local", "multi.bin"));

        // 跨块 Range 读取
        int offset = Sm4CipherFileStorageService.CHUNK_PLAIN_SIZE - 100;
        int len = 300;
        try (InputStream in = service.getFile("local", "multi.bin", offset, len)) {
            assertNotNull(in);
            assertArrayEquals(java.util.Arrays.copyOfRange(plain, offset, offset + len), in.readAllBytes());
        } catch (Exception e) {
            fail("跨块 Range 读取失败: " + e.getMessage());
        }

        // 1. 翻转密文第 1 块中某 1 比特，必须认证失败
        byte[] tampered = raw.store.get("multi.bin").clone();
        tampered[Sm4CipherFileStorageService.HEADER_SIZE + 100] ^= 0x01;
        raw.store.put("multi-tampered.bin", tampered);
        assertThrows(IllegalStateException.class, () -> service.getFileBytes("local", "multi-tampered.bin"),
                "SM4-GCM 必须检出单比特篡改");

        // 2. 截断掉第二块（仅保留头部 + 第 1 块完整密文），因末块标记 AAD 不符必须认证失败
        byte[] truncated = java.util.Arrays.copyOf(raw.store.get("multi.bin"),
                Sm4CipherFileStorageService.HEADER_SIZE + Sm4CipherFileStorageService.CHUNK_CIPHER_SIZE);
        raw.store.put("multi-truncated.bin", truncated);
        assertThrows(IllegalStateException.class, () -> service.getFileBytes("local", "multi-truncated.bin"),
                "SM4-GCM 必须检出整块截断攻击");
    }

    @Test
    @DisplayName("v2 分块 SM4-GCM：空文件与恰好整块（64 KiB）文件读写及长度均准确")
    void v2HandlesEmptyAndExactChunkFiles() {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        Sm4CipherFileStorageService service = new Sm4CipherFileStorageService(raw, KEY, true);

        // 空文件
        service.uploadFile("local", "empty.bin", new ByteArrayInputStream(new byte[0]), "application/octet-stream");
        assertEquals(0L, service.getFileSize("local", "empty.bin"));
        assertEquals(0, service.getFileBytes("local", "empty.bin").length);

        // 恰好 64 KiB
        byte[] exact = new byte[Sm4CipherFileStorageService.CHUNK_PLAIN_SIZE];
        new java.util.Random(99).nextBytes(exact);
        service.uploadFile("local", "exact.bin", new ByteArrayInputStream(exact), "application/octet-stream");
        assertEquals(exact.length, service.getFileSize("local", "exact.bin"));
        assertArrayEquals(exact, service.getFileBytes("local", "exact.bin"));
    }

    @Test
    @DisplayName("向下兼容读取存量 v1 SM4-CTR 密文与 Range 断点读取")
    void readsLegacyV1CtrCiphertext() throws Exception {
        InMemoryFileStorage raw = new InMemoryFileStorage();
        Sm4CipherFileStorageService service = new Sm4CipherFileStorageService(raw, KEY, true);

        byte[] plain = "存量 v1 SM4-CTR 历史加密文件兼容性验证内容-0123456789".getBytes(StandardCharsets.UTF_8);
        byte[] key16 = Sm4CipherFileStorageService.resolveKey16(KEY);
        byte[] iv = new byte[Sm4CipherFileStorageService.IV_SIZE];
        new java.util.Random(123).nextBytes(iv);
        byte[] header = service.buildHeader(Sm4CipherFileStorageService.VERSION_MAJOR_V1, iv);
        byte[] cipherBody = Sm4CipherFileStorageService
                .wrapCtrCipherStream(new ByteArrayInputStream(plain), key16, iv, true)
                .readAllBytes();
        byte[] v1File = new byte[header.length + cipherBody.length];
        System.arraycopy(header, 0, v1File, 0, header.length);
        System.arraycopy(cipherBody, 0, v1File, header.length, cipherBody.length);
        raw.store.put("legacy-v1.txt", v1File);

        assertEquals(plain.length, service.getFileSize("local", "legacy-v1.txt"));
        assertArrayEquals(plain, service.getFileBytes("local", "legacy-v1.txt"));
        try (InputStream rangeIn = service.getFile("local", "legacy-v1.txt", 4, 10)) {
            assertNotNull(rangeIn);
            assertArrayEquals(java.util.Arrays.copyOfRange(plain, 4, 14), rangeIn.readAllBytes());
        }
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
