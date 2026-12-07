package com.admin.server.framework.storage;

import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.crypto.digests.SM3Digest;
import org.bouncycastle.crypto.engines.SM4Engine;
import org.bouncycastle.crypto.io.CipherInputStream;
import org.bouncycastle.crypto.modes.CTRModeCipher;
import org.bouncycastle.crypto.modes.SICBlockCipher;
import org.bouncycastle.crypto.params.KeyParameter;
import org.bouncycastle.crypto.params.ParametersWithIV;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * 国密 SM4-CTR 文件落盘加密装饰器。
 *
 * <p><b>解决的问题：</b>对象存储或本地磁盘上的课件、工单附件、聊天文件此前以明文落盘。
 * 一旦存储层（MinIO 桶、云对象存储、服务器磁盘）被直接读取，所有文件内容即刻泄露，
 * 与数据库字段已加密的防护级别不匹配。</p>
 *
 * <p><b>为什么用 SM4-CTR 而不是 SM4-GCM：</b>文件需要支持 HTTP Range 断点播放。
 * CTR 是流式分组模式，把计数器推进到目标块即可从任意偏移解密，无需从头读整文件；
 * GCM 的认证标签覆盖完整密文，无法对片段单独验签。落盘完整性由 32 字节头部的
 * 魔数与版本号做格式校验，传输完整性仍由 HTTPS 保障。</p>
 *
 * <p><b>存量兼容：</b>读取时先嗅探前 8 字节魔数。命中 {@code WUADMENC} 才解密，
 * 否则原样回放已读字节按明文返回。因此升级前上传的历史文件无需任何迁移。</p>
 *
 * <p><b>Fail-Closed：</b>加密开关开启但密钥不可用时，上传直接抛异常拒绝明文落盘，
 * 绝不静默降级——否则「以为加密了、实际是明文」比完全不加密更危险。</p>
 */
@Slf4j
public class Sm4CipherFileStorageService implements FileStorageService {

    /** 8 字节魔数，用于识别本系统加密文件 */
    public static final byte[] MAGIC_HEADER = "WUADMENC".getBytes(StandardCharsets.US_ASCII);
    /** 头部总长度：8 魔数 + 1 主版本 + 1 次版本 + 4 保留 + 2 预留 + 16 IV */
    public static final int HEADER_SIZE = 32;
    /** SM4 分组长度，同时也是 CTR 计数器长度 */
    public static final int IV_SIZE = 16;
    /** 头部格式主版本号 */
    public static final byte VERSION_MAJOR = 1;
    /** 头部格式次版本号 */
    public static final byte VERSION_MINOR = 0;

    private final FileStorageService delegate;
    private final byte[] keyBytes;
    private final boolean encryptEnabled;
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * @param delegate        底层存储驱动（local / minio / cos / oss）
     * @param rawKey          文件落盘加密密钥原文，开启加密时不可为空
     * @param encryptEnabled  是否启用落盘加密
     */
    public Sm4CipherFileStorageService(FileStorageService delegate, String rawKey, boolean encryptEnabled) {
        this.delegate = delegate;
        this.encryptEnabled = encryptEnabled;
        this.keyBytes = encryptEnabled ? resolveKey16(rawKey) : null;
    }

    @Override
    public String uploadFile(String bucketName, String objectName, InputStream inputStream, String contentType) {
        if (inputStream == null) {
            return null;
        }
        if (!encryptEnabled) {
            return delegate.uploadFile(bucketName, objectName, inputStream, contentType);
        }
        if (keyBytes == null || keyBytes.length != IV_SIZE) {
            // Fail-Closed：加密已开启但密钥不可用，禁止明文落盘
            throw new IllegalStateException("文件落盘加密已启用，但密钥不可用，禁止明文上传");
        }

        byte[] iv = new byte[IV_SIZE];
        secureRandom.nextBytes(iv);
        byte[] header = buildHeader(iv);

        try {
            InputStream cipherBody = wrapCipherStream(inputStream, keyBytes, iv, true);
            InputStream payload = new SequenceInputStream(new ByteArrayInputStream(header), cipherBody);
            delegate.uploadFile(bucketName, objectName, payload, contentType);
            // 加密文件必须经后端解密代理访问，不能把底层直链交给浏览器（直链返回的是密文）
            String bucket = bucketName != null && !bucketName.isBlank() ? bucketName : "local";
            return StorageObjectKeyBuilder.storageFileUrl(bucket, objectName);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("国密文件落盘加密失败: " + objectName, e);
        }
    }

    @Override
    public InputStream getFile(String bucketName, String objectName) {
        InputStream rawStream = delegate.getFile(bucketName, objectName);
        if (rawStream == null) {
            return null;
        }
        if (!encryptEnabled) {
            return rawStream;
        }
        try {
            byte[] header = readAtMost(rawStream, HEADER_SIZE);
            // 不足头部长度或魔数不匹配：历史明文资产，原样回放
            if (header.length < HEADER_SIZE || !matchesMagic(header)) {
                return new SequenceInputStream(new ByteArrayInputStream(header), rawStream);
            }
            byte[] iv = Arrays.copyOfRange(header, 16, 16 + IV_SIZE);
            return wrapCipherStream(rawStream, keyBytes, iv, false);
        } catch (IOException e) {
            closeQuietly(rawStream);
            throw new IllegalStateException("读取国密加密文件流失败: " + objectName, e);
        } catch (RuntimeException e) {
            closeQuietly(rawStream);
            throw e;
        }
    }

    /**
     * 区间读取：SM4-CTR 支持随机访问，把计数器推进到目标块再解密，无需全量拉取。
     *
     * <p>底层驱动不支持精确长度时返回 null，由调用方回退全量 200；
     * 在这里退化成「从头解密再 skip」会让一次视频 seek 变成读完整部文件。</p>
     */
    @Override
    public InputStream getFile(String bucketName, String objectName, long offset, long length) {
        if (offset < 0 || length <= 0) {
            return null;
        }
        if (!encryptEnabled) {
            return delegate.getFile(bucketName, objectName, offset, length);
        }
        long rawSize = delegate.getFileSize(bucketName, objectName);
        if (rawSize < 0) {
            return null;
        }
        byte[] header = readHeader(bucketName, objectName);
        if (header == null) {
            return null;
        }
        boolean encrypted = header.length == HEADER_SIZE && matchesMagic(header);
        long logicalSize = encrypted ? Math.max(0L, rawSize - HEADER_SIZE) : rawSize;
        if (offset >= logicalSize) {
            return null;
        }
        long readableLength = Math.min(length, logicalSize - offset);
        if (!encrypted) {
            return delegate.getFile(bucketName, objectName, offset, readableLength);
        }

        byte[] iv = Arrays.copyOfRange(header, 16, 16 + IV_SIZE);
        long blockIndex = offset / IV_SIZE;
        int inBlockOffset = (int) (offset % IV_SIZE);
        long cipherOffset = HEADER_SIZE + blockIndex * IV_SIZE;
        long cipherLength = inBlockOffset + readableLength;

        InputStream cipherRange = delegate.getFile(bucketName, objectName, cipherOffset, cipherLength);
        if (cipherRange == null) {
            return null;
        }
        try {
            byte[] counter = incrementCounter(iv, blockIndex);
            InputStream plainStream = wrapCipherStream(cipherRange, keyBytes, counter, false);
            skipFully(plainStream, inBlockOffset);
            return new BoundedInputStream(plainStream, readableLength);
        } catch (Exception e) {
            closeQuietly(cipherRange);
            log.warn("[国密存储] 范围读取定位失败 [object={}, msg={}]", objectName, e.getMessage());
            return null;
        }
    }

    @Override
    public byte[] getFileBytes(String bucketName, String objectName) {
        try (InputStream in = getFile(bucketName, objectName)) {
            if (in == null) {
                return new byte[0];
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("读取文件字节失败: " + e.getMessage(), e);
        }
    }

    @Override
    public void deleteFile(String bucketName, String objectName) {
        delegate.deleteFile(bucketName, objectName);
    }

    /**
     * 对外逻辑长度 = 密文长度 - 32 字节头部；明文文件原样返回。
     * <p>不能把密文长度直接当明文长度返回，否则视频结尾会多出 32 字节乱码。</p>
     */
    @Override
    public long getFileSize(String bucketName, String objectName) {
        long rawSize = delegate.getFileSize(bucketName, objectName);
        if (rawSize < 0 || !encryptEnabled) {
            return rawSize;
        }
        byte[] header = readHeader(bucketName, objectName);
        if (header != null && header.length == HEADER_SIZE && matchesMagic(header)) {
            return Math.max(0L, rawSize - HEADER_SIZE);
        }
        return rawSize;
    }

    /**
     * 返回底层驱动的真实类型，而不是 "sm4-local"。
     * <p>路由门面用类型作为驱动缓存 key 与回退判断依据，包装层改类型会导致
     * 同一引擎被重复创建，历史文件回退读取也会失效。</p>
     */
    @Override
    public String getStorageType() {
        return delegate.getStorageType();
    }

    @Override
    public boolean testConnection() {
        return delegate.testConnection();
    }

    @Override
    public String testConnectionDetail() {
        return delegate.testConnectionDetail();
    }

    // ---------------------------------------------------------------- 内部实现

    private byte[] buildHeader(byte[] iv) {
        byte[] header = new byte[HEADER_SIZE];
        System.arraycopy(MAGIC_HEADER, 0, header, 0, MAGIC_HEADER.length);
        header[8] = VERSION_MAJOR;
        header[9] = VERSION_MINOR;
        // 10..15 保留位（当前全 0），16..31 为 IV
        System.arraycopy(iv, 0, header, 16, IV_SIZE);
        return header;
    }

    private static boolean matchesMagic(byte[] header) {
        if (header == null || header.length < MAGIC_HEADER.length) {
            return false;
        }
        for (int i = 0; i < MAGIC_HEADER.length; i++) {
            if (header[i] != MAGIC_HEADER[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * 读取文件头部 32 字节；优先走范围读取，避免为判断加密标记把整个文件拉下来。
     */
    private byte[] readHeader(String bucketName, String objectName) {
        InputStream ranged = delegate.getFile(bucketName, objectName, 0, HEADER_SIZE);
        if (ranged != null) {
            try (InputStream in = ranged) {
                return readAtMost(in, HEADER_SIZE);
            } catch (IOException e) {
                log.debug("[国密存储] 范围读取头部失败 [object={}, msg={}]", objectName, e.getMessage());
            }
        }
        try (InputStream in = delegate.getFile(bucketName, objectName)) {
            return in == null ? null : readAtMost(in, HEADER_SIZE);
        } catch (IOException e) {
            log.debug("[国密存储] 读取头部失败 [object={}, msg={}]", objectName, e.getMessage());
            return null;
        }
    }

    private static byte[] readAtMost(InputStream in, int max) throws IOException {
        byte[] buffer = new byte[max];
        int total = 0;
        while (total < max) {
            int read = in.read(buffer, total, max - total);
            if (read == -1) {
                break;
            }
            total += read;
        }
        return Arrays.copyOf(buffer, total);
    }

    /**
     * 128 位大端计数器加法：{@code counter = iv + blockIndex}。
     * <p>必须与 BouncyCastle {@code SICBlockCipher} 的自增方向一致（大端逐字节进位），
     * 否则解出的片段整体错位。</p>
     */
    private static byte[] incrementCounter(byte[] iv, long blockIndex) {
        byte[] counter = iv.clone();
        long carry = blockIndex;
        int index = counter.length - 1;
        while (index >= 0 && carry != 0) {
            long sum = (counter[index] & 0xFFL) + (carry & 0xFFL);
            counter[index] = (byte) sum;
            carry = (carry >>> 8) + (sum >>> 8);
            index--;
        }
        return counter;
    }

    private static InputStream wrapCipherStream(InputStream in, byte[] key, byte[] iv, boolean forEncryption) {
        CTRModeCipher cipher = SICBlockCipher.newInstance(new SM4Engine());
        cipher.init(forEncryption, new ParametersWithIV(new KeyParameter(key), iv));
        return new CipherInputStream(in, cipher);
    }

    private static void skipFully(InputStream in, long bytes) throws IOException {
        long remaining = bytes;
        while (remaining > 0) {
            long skipped = in.skip(remaining);
            if (skipped <= 0) {
                if (in.read() < 0) {
                    throw new IOException("跳过块内偏移时到达流末尾");
                }
                remaining--;
            } else {
                remaining -= skipped;
            }
        }
    }

    private static void closeQuietly(InputStream in) {
        try {
            in.close();
        } catch (IOException ignored) {
            // 清理失败不影响已确定的降级结果
        }
    }

    /**
     * 归一化为严格 16 字节 SM4 密钥。
     * <p>与 {@code SecurityCryptoProperties.requireKey16} 保持同一规则：
     * 恰好 16 字节直接使用；超过 16 字节取 SM3 杂凑前 16 字节；不足 16 字节拒绝。</p>
     */
    static byte[] resolveKey16(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new IllegalArgumentException("文件落盘加密密钥不能为空");
        }
        byte[] rawBytes = rawKey.trim().getBytes(StandardCharsets.UTF_8);
        if (rawBytes.length == IV_SIZE) {
            return rawBytes;
        }
        if (rawBytes.length > IV_SIZE) {
            byte[] digest = new byte[32];
            SM3Digest sm3 = new SM3Digest();
            sm3.update(rawBytes, 0, rawBytes.length);
            sm3.doFinal(digest, 0);
            return Arrays.copyOf(digest, IV_SIZE);
        }
        throw new IllegalArgumentException(
                "文件落盘加密密钥长度不足 16 字节（当前 " + rawBytes.length + " 字节），请配置高强度密钥");
    }

    /**
     * 限定长度的输入流，避免 Range 请求多吐字节。
     */
    private static final class BoundedInputStream extends InputStream {
        private final InputStream delegate;
        private long remaining;

        private BoundedInputStream(InputStream delegate, long limit) {
            this.delegate = delegate;
            this.remaining = limit;
        }

        @Override
        public int read() throws IOException {
            if (remaining <= 0) {
                return -1;
            }
            int value = delegate.read();
            if (value >= 0) {
                remaining--;
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (remaining <= 0) {
                return -1;
            }
            int toRead = (int) Math.min(length, remaining);
            int read = delegate.read(buffer, offset, toRead);
            if (read > 0) {
                remaining -= read;
            }
            return read;
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }
    }
}
