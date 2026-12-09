package com.admin.server.framework.storage;

import com.admin.server.framework.security.core.util.Sm4GcmUtil;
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
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * 国密文件落盘加密装饰器（v2 分块 SM4-GCM AEAD + v1 SM4-CTR 存量兼容）。
 *
 * <p><b>为什么升级为 v2 分块 SM4-GCM：</b>
 * <ul>
 *   <li>v1 采用纯 SM4-CTR 缺少认证标签（MAC），无法检验密文是否被比特翻转或截断；</li>
 *   <li>v2 按固定 64 KiB 分块执行标准 SM4-GCM（每块附带 16 字节 GMAC Tag），
 *       每块派生唯一 12 字节 Nonce，并将 {@code 魔数 + 版本 + 文件盐尾部 + 块序号 + 末块标记}
 *       纳入 AAD，彻底防御单字节篡改、块重排与文件截断攻击；</li>
 *   <li>仍保持 O(1) 的 HTTP Range 断点定位能力，视频拖拽只需解密目标块，无需扫描整文件。</li>
 * </ul></p>
 *
 * <p><b>存量兼容与可回滚：</b>
 * <ul>
 *   <li>读取时先嗅探 32 字节头部：非魔数按历史明文回放；v1 走历史 SM4-CTR 解密；v2 走分块 SM4-GCM 认证解密；</li>
 *   <li>{@code encryptEnabled} 仅控制「新上传是否加密」，关闭后仍可透明解密存量 v1/v2 密文；</li>
 *   <li>Fail-Closed：开启加密但密钥不可用时拒绝明文落盘；解密校验失败或密文被篡改时抛明确异常。</li>
 * </ul></p>
 */
@Slf4j
public class Sm4CipherFileStorageService implements FileStorageService {

    /** 8 字节魔数，用于识别本系统加密文件 */
    public static final byte[] MAGIC_HEADER = "WUADMENC".getBytes(StandardCharsets.US_ASCII);
    /** 头部总长度：8 魔数 + 1 主版本 + 1 次版本 + 4 密钥指纹 + 2 预留 + 16 IV/Salt */
    public static final int HEADER_SIZE = 32;
    /** SM4 分组长度 / 头部随机盐长度（字节） */
    public static final int IV_SIZE = 16;
    /** v1 历史格式主版本号（SM4-CTR，仅读取兼容） */
    public static final byte VERSION_MAJOR_V1 = 1;
    /** v2 当前写入格式主版本号（分块 SM4-GCM AEAD） */
    public static final byte VERSION_MAJOR_V2 = 2;
    /** 兼容常量：对外保留旧名指向当前主版本 */
    public static final byte VERSION_MAJOR = VERSION_MAJOR_V2;
    /** 头部格式次版本号 */
    public static final byte VERSION_MINOR = 0;

    /** v2 单块明文最大字节数（64 KiB） */
    public static final int CHUNK_PLAIN_SIZE = 64 * 1024;
    /** SM4-GCM 每块认证标签长度（16 字节 / 128 位） */
    public static final int GCM_TAG_SIZE = 16;
    /** v2 单块密文最大字节数（明文块 + 16 字节 Tag） */
    public static final int CHUNK_CIPHER_SIZE = CHUNK_PLAIN_SIZE + GCM_TAG_SIZE;
    /** SM4-GCM 每块 IV 长度（12 字节） */
    private static final int GCM_IV_SIZE = 12;
    /** 密钥指纹在头部中的偏移 */
    private static final int FINGERPRINT_OFFSET = 10;
    /** 密钥指纹长度（字节）：取密钥 SM3 的前 4 字节 */
    private static final int FINGERPRINT_LENGTH = 4;

    private final FileStorageService delegate;
    /** 解析后的 16 字节密钥；密钥未配置或非法时为 null（此时仍可读取明文文件） */
    private final byte[] keyBytes;
    private final boolean encryptEnabled;
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * @param delegate       底层存储驱动（local / minio / cos / oss）
     * @param rawKey         文件落盘加密密钥原文；关闭加密时可以为空（此时只能读明文文件）
     * @param encryptEnabled 是否对新上传文件加密
     * @throws IllegalArgumentException 开启加密但密钥不可用，或密钥长度不足 16 字节
     */
    public Sm4CipherFileStorageService(FileStorageService delegate, String rawKey, boolean encryptEnabled) {
        this.delegate = delegate;
        this.encryptEnabled = encryptEnabled;
        if (rawKey == null || rawKey.isBlank()) {
            if (encryptEnabled) {
                throw new IllegalArgumentException("文件落盘加密已启用，但密钥不可用");
            }
            this.keyBytes = null;
            return;
        }
        byte[] resolved;
        try {
            resolved = resolveKey16(rawKey);
        } catch (IllegalArgumentException e) {
            if (encryptEnabled) {
                throw e;
            }
            log.warn("[国密存储] 文件加密密钥非法（{}），关闭加密状态下仍可读写明文文件", e.getMessage());
            resolved = null;
        }
        this.keyBytes = resolved;
        if (encryptEnabled && (this.keyBytes == null || this.keyBytes.length != IV_SIZE)) {
            throw new IllegalArgumentException("文件落盘加密已启用，但密钥不可用");
        }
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
            throw new IllegalStateException("文件落盘加密已启用，但密钥不可用，禁止明文上传");
        }

        byte[] baseSalt = new byte[IV_SIZE];
        secureRandom.nextBytes(baseSalt);
        byte[] header = buildHeader(VERSION_MAJOR_V2, baseSalt);

        try {
            InputStream cipherBody = new ChunkedGcmEncryptInputStream(inputStream, keyBytes, baseSalt);
            InputStream payload = new SequenceInputStream(new ByteArrayInputStream(header), cipherBody);
            delegate.uploadFile(bucketName, objectName, payload, contentType);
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
        try {
            byte[] header = readAtMost(rawStream, HEADER_SIZE);
            if (header.length < HEADER_SIZE || !matchesMagic(header)) {
                return new SequenceInputStream(new ByteArrayInputStream(header), rawStream);
            }
            byte[] key = requireKeyForRead(objectName);
            verifyKeyFingerprint(header, key, objectName);
            byte major = header[8];
            byte[] ivOrSalt = Arrays.copyOfRange(header, 16, 16 + IV_SIZE);
            if (major == VERSION_MAJOR_V2) {
                return new ChunkedGcmDecryptInputStream(rawStream, key, ivOrSalt, 0L, -1L, objectName);
            }
            if (major == VERSION_MAJOR_V1) {
                return wrapCtrCipherStream(rawStream, key, ivOrSalt, false);
            }
            throw new IllegalStateException("不支持的加密文件版本 v" + (major & 0xFF) + ": " + objectName);
        } catch (IOException e) {
            closeQuietly(rawStream);
            throw new IllegalStateException("读取国密加密文件流失败: " + objectName, e);
        } catch (RuntimeException e) {
            closeQuietly(rawStream);
            throw e;
        }
    }

    /**
     * 区间读取：支持 v2 分块 SM4-GCM 认证随机访问与 v1 SM4-CTR 存量随机访问。
     */
    @Override
    public InputStream getFile(String bucketName, String objectName, long offset, long length) {
        if (offset < 0 || length <= 0) {
            return null;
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
        if (!encrypted) {
            if (offset >= rawSize) {
                return null;
            }
            long readableLength = Math.min(length, rawSize - offset);
            return delegate.getFile(bucketName, objectName, offset, readableLength);
        }

        byte[] key = requireKeyForRead(objectName);
        verifyKeyFingerprint(header, key, objectName);
        byte major = header[8];
        byte[] ivOrSalt = Arrays.copyOfRange(header, 16, 16 + IV_SIZE);

        if (major == VERSION_MAJOR_V2) {
            return readV2Range(bucketName, objectName, rawSize, offset, length, key, ivOrSalt);
        }
        if (major == VERSION_MAJOR_V1) {
            return readV1Range(bucketName, objectName, rawSize, offset, length, key, ivOrSalt);
        }
        throw new IllegalStateException("不支持的加密文件版本 v" + (major & 0xFF) + ": " + objectName);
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
     * 对外逻辑长度：v2 扣除 32 字节头部与每块 16 字节 GMAC 标签；v1 扣除 32 字节头部；明文原样返回。
     */
    @Override
    public long getFileSize(String bucketName, String objectName) {
        long rawSize = delegate.getFileSize(bucketName, objectName);
        if (rawSize < 0) {
            return rawSize;
        }
        byte[] header = readHeader(bucketName, objectName);
        if (header != null && header.length == HEADER_SIZE && matchesMagic(header)) {
            byte major = header[8];
            if (major == VERSION_MAJOR_V2) {
                return computeV2LogicalSize(rawSize, objectName);
            }
            if (major == VERSION_MAJOR_V1) {
                return Math.max(0L, rawSize - HEADER_SIZE);
            }
        }
        return rawSize;
    }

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

    // ---------------------------------------------------------------- v2 分块 SM4-GCM 逻辑

    /** 计算 v2 分块密文对应的逻辑明文长度，同时检测非法截断 */
    private static long computeV2LogicalSize(long rawSize, String objectName) {
        long cipherBodyLen = rawSize - HEADER_SIZE;
        if (cipherBodyLen < GCM_TAG_SIZE) {
            throw new IllegalStateException("加密文件已损坏或被截断: " + objectName);
        }
        long fullChunks = cipherBodyLen / CHUNK_CIPHER_SIZE;
        long remainder = cipherBodyLen % CHUNK_CIPHER_SIZE;
        if (remainder == 0L) {
            return fullChunks * (long) CHUNK_PLAIN_SIZE;
        }
        if (remainder < GCM_TAG_SIZE) {
            throw new IllegalStateException("加密文件尾块已损坏或被截断: " + objectName);
        }
        return fullChunks * (long) CHUNK_PLAIN_SIZE + (remainder - GCM_TAG_SIZE);
    }

    private InputStream readV2Range(String bucketName, String objectName, long rawSize,
                                    long offset, long length, byte[] key, byte[] baseSalt) {
        long logicalSize = computeV2LogicalSize(rawSize, objectName);
        if (offset >= logicalSize) {
            return null;
        }
        long readableLength = Math.min(length, logicalSize - offset);
        long totalChunks = logicalSize == 0L ? 1L : ((logicalSize - 1L) / CHUNK_PLAIN_SIZE) + 1L;
        long startChunk = offset / CHUNK_PLAIN_SIZE;
        long endChunk = (offset + readableLength - 1L) / CHUNK_PLAIN_SIZE;
        long inChunkOffset = offset % CHUNK_PLAIN_SIZE;

        long cipherOffset = HEADER_SIZE + startChunk * (long) CHUNK_CIPHER_SIZE;
        long cipherLength = (endChunk == totalChunks - 1L)
                ? (rawSize - cipherOffset)
                : (endChunk - startChunk + 1L) * (long) CHUNK_CIPHER_SIZE;

        InputStream cipherRange = delegate.getFile(bucketName, objectName, cipherOffset, cipherLength);
        if (cipherRange == null) {
            return null;
        }
        try {
            InputStream plainStream = new ChunkedGcmDecryptInputStream(
                    cipherRange, key, baseSalt, startChunk, totalChunks, objectName);
            skipFully(plainStream, inChunkOffset);
            return new BoundedInputStream(plainStream, readableLength);
        } catch (Exception e) {
            closeQuietly(cipherRange);
            if (e instanceof IllegalStateException ise) {
                throw ise;
            }
            throw new IllegalStateException("范围认证解密失败: " + objectName, e);
        }
    }

    private InputStream readV1Range(String bucketName, String objectName, long rawSize,
                                    long offset, long length, byte[] key, byte[] iv) {
        long logicalSize = Math.max(0L, rawSize - HEADER_SIZE);
        if (offset >= logicalSize) {
            return null;
        }
        long readableLength = Math.min(length, logicalSize - offset);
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
            InputStream plainStream = wrapCtrCipherStream(cipherRange, key, counter, false);
            skipFully(plainStream, inBlockOffset);
            return new BoundedInputStream(plainStream, readableLength);
        } catch (Exception e) {
            closeQuietly(cipherRange);
            log.warn("[国密存储] v1 范围读取定位失败 [object={}, msg={}]", objectName, e.getMessage());
            return null;
        }
    }

    /** 构造 v2 块的 12 字节唯一 IV：baseSalt[0..11] 后 8 字节与块序号大端异或 */
    static byte[] deriveChunkIv(byte[] baseSalt, long chunkIndex) {
        byte[] iv = Arrays.copyOf(baseSalt, GCM_IV_SIZE);
        for (int i = 0; i < 8; i++) {
            iv[4 + i] ^= (byte) (chunkIndex >>> (56 - 8 * i));
        }
        return iv;
    }

    /** 构造 v2 块的认证关联数据 AAD：绑定魔数、版本、文件盐尾部、块序号与末块标记 */
    static byte[] buildChunkAad(byte[] baseSalt, long chunkIndex, boolean finalChunk) {
        ByteBuffer buf = ByteBuffer.allocate(MAGIC_HEADER.length + 2 + 4 + 8 + 1);
        buf.put(MAGIC_HEADER);
        buf.put(VERSION_MAJOR_V2);
        buf.put(VERSION_MINOR);
        buf.put(baseSalt, GCM_IV_SIZE, IV_SIZE - GCM_IV_SIZE);
        buf.putLong(chunkIndex);
        buf.put((byte) (finalChunk ? 1 : 0));
        return buf.array();
    }

    /**
     * v2 分块 SM4-GCM 加密输入流：每读满 64 KiB 加密输出一块（含 16 字节 Tag），
     * 使用 1 字节前瞻准确识别末块，避免在整数倍大小文件末尾多写冗余空块。
     */
    private static final class ChunkedGcmEncryptInputStream extends InputStream {
        private final InputStream source;
        private final byte[] key;
        private final byte[] baseSalt;
        private long chunkIndex = 0L;
        private byte[] currentOut;
        private int currentPos = 0;
        private int lookahead = -2; // -2 表示尚未初始化读取
        private boolean finished = false;

        private ChunkedGcmEncryptInputStream(InputStream source, byte[] key, byte[] baseSalt) {
            this.source = source;
            this.key = key;
            this.baseSalt = baseSalt;
        }

        @Override
        public int read() throws IOException {
            if (!ensureChunk()) {
                return -1;
            }
            return currentOut[currentPos++] & 0xFF;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len <= 0) {
                return 0;
            }
            if (!ensureChunk()) {
                return -1;
            }
            int avail = currentOut.length - currentPos;
            int toCopy = Math.min(len, avail);
            System.arraycopy(currentOut, currentPos, b, off, toCopy);
            currentPos += toCopy;
            return toCopy;
        }

        private boolean ensureChunk() throws IOException {
            if (currentOut != null && currentPos < currentOut.length) {
                return true;
            }
            if (finished) {
                return false;
            }
            if (lookahead == -2) {
                lookahead = source.read();
            }
            // 空文件（0 字节）：写入 1 块 0 字节明文的末块（16 字节纯认证标签）
            if (lookahead == -1 && chunkIndex == 0L) {
                currentOut = encryptBlock(new byte[0], 0, 0L, true);
                currentPos = 0;
                finished = true;
                return true;
            }
            if (lookahead == -1) {
                finished = true;
                return false;
            }

            byte[] plainBuf = new byte[CHUNK_PLAIN_SIZE];
            plainBuf[0] = (byte) lookahead;
            int filled = 1;
            while (filled < CHUNK_PLAIN_SIZE) {
                int r = source.read(plainBuf, filled, CHUNK_PLAIN_SIZE - filled);
                if (r < 0) {
                    break;
                }
                filled += r;
            }
            lookahead = source.read();
            boolean isFinal = (lookahead == -1);
            currentOut = encryptBlock(plainBuf, filled, chunkIndex, isFinal);
            currentPos = 0;
            chunkIndex++;
            if (isFinal) {
                finished = true;
            }
            return true;
        }

        private byte[] encryptBlock(byte[] plainBuf, int length, long index, boolean isFinal) throws IOException {
            try {
                byte[] plain = (length == plainBuf.length) ? plainBuf : Arrays.copyOf(plainBuf, length);
                byte[] iv = deriveChunkIv(baseSalt, index);
                byte[] aad = buildChunkAad(baseSalt, index, isFinal);
                return Sm4GcmUtil.encrypt(key, iv, plain, aad);
            } catch (Exception e) {
                throw new IOException("分块 SM4-GCM 加密失败 (chunk=" + index + "): " + e.getMessage(), e);
            }
        }

        @Override
        public void close() throws IOException {
            source.close();
        }
    }

    /**
     * v2 分块 SM4-GCM 认证解密输入流：同时支持全量读取（{@code totalChunks == -1}）与
     * Range 片段读取（已知 {@code totalChunks}），逐块校验 GMAC Tag、块序号与末块标记。
     */
    private static final class ChunkedGcmDecryptInputStream extends InputStream {
        private final InputStream source;
        private final byte[] key;
        private final byte[] baseSalt;
        private final long totalChunks;
        private final String objectName;
        private long chunkIndex;
        private byte[] currentPlain;
        private int currentPos = 0;
        private int lookahead = -2;
        private boolean finished = false;

        private ChunkedGcmDecryptInputStream(InputStream source, byte[] key, byte[] baseSalt,
                                             long startChunk, long totalChunks, String objectName) {
            this.source = source;
            this.key = key;
            this.baseSalt = baseSalt;
            this.chunkIndex = startChunk;
            this.totalChunks = totalChunks;
            this.objectName = objectName;
        }

        @Override
        public int read() throws IOException {
            if (!ensureChunk()) {
                return -1;
            }
            return currentPlain[currentPos++] & 0xFF;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len <= 0) {
                return 0;
            }
            if (!ensureChunk()) {
                return -1;
            }
            int avail = currentPlain.length - currentPos;
            int toCopy = Math.min(len, avail);
            System.arraycopy(currentPlain, currentPos, b, off, toCopy);
            currentPos += toCopy;
            return toCopy;
        }

        private boolean ensureChunk() throws IOException {
            while (currentPlain == null || currentPos >= currentPlain.length) {
                if (finished) {
                    return false;
                }
                if (lookahead == -2) {
                    lookahead = source.read();
                }
                if (lookahead == -1) {
                    if (totalChunks < 0 && chunkIndex == 0L) {
                        throw new IOException("国密加密文件被截断（缺失有效密文块）: " + objectName);
                    }
                    finished = true;
                    return false;
                }

                byte[] cipherBuf = new byte[CHUNK_CIPHER_SIZE];
                cipherBuf[0] = (byte) lookahead;
                int filled = 1;
                while (filled < CHUNK_CIPHER_SIZE) {
                    int r = source.read(cipherBuf, filled, CHUNK_CIPHER_SIZE - filled);
                    if (r < 0) {
                        break;
                    }
                    filled += r;
                }
                lookahead = source.read();
                boolean streamEof = (lookahead == -1);
                boolean isFinal = (totalChunks >= 0) ? (chunkIndex == totalChunks - 1L) : streamEof;

                if (filled < GCM_TAG_SIZE) {
                    throw new IOException("国密加密文件块长度非法或被截断 (chunk=" + chunkIndex + "): " + objectName);
                }
                if (!isFinal && filled != CHUNK_CIPHER_SIZE) {
                    throw new IOException("国密加密文件非末块长度不完整 (chunk=" + chunkIndex + "): " + objectName);
                }

                byte[] cipherBlock = (filled == cipherBuf.length) ? cipherBuf : Arrays.copyOf(cipherBuf, filled);
                byte[] iv = deriveChunkIv(baseSalt, chunkIndex);
                byte[] aad = buildChunkAad(baseSalt, chunkIndex, isFinal);
                try {
                    currentPlain = Sm4GcmUtil.decrypt(key, iv, cipherBlock, aad);
                } catch (Exception e) {
                    throw new IOException("国密加密文件完整性校验失败（文件可能被篡改或截断，chunk="
                            + chunkIndex + "）: " + objectName, e);
                }
                currentPos = 0;
                chunkIndex++;
                if (streamEof) {
                    finished = true;
                }
                if (currentPlain.length > 0) {
                    return true;
                }
                // 0 字节空文件：唯一块认证通过但明文为空，结束流返回 EOF
                if (finished) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public void close() throws IOException {
            source.close();
        }
    }

    // ---------------------------------------------------------------- 头部与公共辅助方法

    byte[] buildHeader(byte majorVersion, byte[] ivOrSalt) {
        byte[] header = new byte[HEADER_SIZE];
        System.arraycopy(MAGIC_HEADER, 0, header, 0, MAGIC_HEADER.length);
        header[8] = majorVersion;
        header[9] = VERSION_MINOR;
        System.arraycopy(keyFingerprint(keyBytes), 0, header, FINGERPRINT_OFFSET, FINGERPRINT_LENGTH);
        System.arraycopy(ivOrSalt, 0, header, 16, IV_SIZE);
        return header;
    }

    private byte[] requireKeyForRead(String objectName) {
        if (keyBytes == null || keyBytes.length != IV_SIZE) {
            throw new IllegalStateException(
                    "文件 [" + objectName + "] 已加密，但服务端未配置可用的文件加密密钥，无法解密读取");
        }
        return keyBytes;
    }

    private void verifyKeyFingerprint(byte[] header, byte[] key, String objectName) {
        byte[] recorded = Arrays.copyOfRange(header, FINGERPRINT_OFFSET, FINGERPRINT_OFFSET + FINGERPRINT_LENGTH);
        if (isAllZero(recorded)) {
            return;
        }
        if (!Arrays.equals(recorded, keyFingerprint(key))) {
            throw new IllegalStateException(
                    "文件 [" + objectName + "] 的加密密钥与当前配置不一致，需恢复原密钥后才能读取");
        }
    }

    private static byte[] keyFingerprint(byte[] key) {
        SM3Digest digest = new SM3Digest();
        digest.update(key, 0, key.length);
        byte[] hash = new byte[digest.getDigestSize()];
        digest.doFinal(hash, 0);
        return Arrays.copyOf(hash, FINGERPRINT_LENGTH);
    }

    private static boolean isAllZero(byte[] bytes) {
        for (byte b : bytes) {
            if (b != 0) {
                return false;
            }
        }
        return true;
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

    /** 仅用于 v1 存量 SM4-CTR 密文只读兼容 */
    static InputStream wrapCtrCipherStream(InputStream in, byte[] key, byte[] iv, boolean forEncryption) {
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
            // 清理失败不影响主流程异常处理
        }
    }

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
