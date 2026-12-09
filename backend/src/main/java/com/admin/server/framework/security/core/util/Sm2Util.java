package com.admin.server.framework.security.core.util;

import cn.hutool.core.util.HexUtil;
import cn.hutool.core.util.StrUtil;
import org.bouncycastle.asn1.gm.GMNamedCurves;
import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.CipherParameters;
import org.bouncycastle.crypto.digests.SM3Digest;
import org.bouncycastle.crypto.engines.SM2Engine;
import org.bouncycastle.crypto.generators.ECKeyPairGenerator;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECKeyGenerationParameters;
import org.bouncycastle.crypto.params.ECPrivateKeyParameters;
import org.bouncycastle.crypto.params.ECPublicKeyParameters;
import org.bouncycastle.crypto.params.ParametersWithRandom;
import org.bouncycastle.crypto.signers.SM2Signer;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.math.ec.ECPoint;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.Security;

/**
 * 国密 SM2 满血标准非对称密码算法工具类
 *
 * <p>标准依据：GM/T 0003-2012《SM2 椭圆曲线公钥密码算法》
 * 特性：
 * 1. 密文格式：严格遵循国家商用密码标准 C1C3C2 模式；
 * 2. 公钥格式：支持 04 开头的 65 字节（130 位十六进制）未压缩格式，或 64 位无 04 坐标格式；
 * 3. 私钥格式：32 字节（64 位十六进制）大整数标量；
 * 4. 签名验签：基于 SM3 摘要与默认 IDA（1234567812345678）的 SM2 椭圆曲线数字签名；
 * 5. 与前端/移动端 sm-crypto（cipherMode=1，即 C1C3C2）互通：
 *    前端加密的密文可直接由本类解密（sm-crypto 的 C1 不带 04 前缀，本类自动兼容）；
 * 6. 安全校验：公钥点与密文 C1 点均执行无穷远点、曲线方程与子群阶校验，
 *    私钥标量校验必须落在 [1, n-2] 区间，用于防范无效曲线攻击（Invalid Curve Attack）。</p>
 */
public final class Sm2Util {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final X9ECParameters SM2_PARAMS = GMNamedCurves.getByName("sm2p256v1");
    private static final ECDomainParameters DOMAIN_PARAMS = new ECDomainParameters(
            SM2_PARAMS.getCurve(), SM2_PARAMS.getG(), SM2_PARAMS.getN(), SM2_PARAMS.getH());

    /** 未压缩点字节数：1 字节标识 + 32 字节 X + 32 字节 Y */
    private static final int UNCOMPRESSED_POINT_BYTES = 65;
    /** 压缩点字节数：1 字节标识 + 32 字节 X */
    private static final int COMPRESSED_POINT_BYTES = 33;
    /** SM3 摘要字节数（C3 长度） */
    private static final int SM3_HASH_BYTES = 32;

    static {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    private Sm2Util() {}

    /**
     * SM2 密钥对载体
     */
    public record Sm2KeyPair(String publicKeyHex, String privateKeyHex) {}

    /**
     * 生成全新的满血标准 SM2 密钥对
     * @return 包含 130 位 Hex 公钥（04 开头未压缩）与 64 位 Hex 私钥的密钥对对象
     */
    public static Sm2KeyPair generateKeyPair() {
        ECKeyPairGenerator generator = new ECKeyPairGenerator();
        generator.init(new ECKeyGenerationParameters(DOMAIN_PARAMS, SECURE_RANDOM));
        AsymmetricCipherKeyPair pair = generator.generateKeyPair();

        ECPublicKeyParameters pub = (ECPublicKeyParameters) pair.getPublic();
        ECPrivateKeyParameters pri = (ECPrivateKeyParameters) pair.getPrivate();

        // 导出 04 开头 65 字节未压缩公钥
        byte[] pubBytes = pub.getQ().getEncoded(false);
        String pubHex = HexUtil.encodeHexStr(pubBytes);

        // 导出 32 字节私钥
        byte[] priBytes = pri.getD().toByteArray();
        // 抹除 BigInteger 前导符号位 00
        if (priBytes.length == 33 && priBytes[0] == 0) {
            byte[] tmp = new byte[32];
            System.arraycopy(priBytes, 1, tmp, 0, 32);
            priBytes = tmp;
        } else if (priBytes.length < 32) {
            byte[] tmp = new byte[32];
            System.arraycopy(priBytes, 0, tmp, 32 - priBytes.length, priBytes.length);
            priBytes = tmp;
        }
        String priHex = HexUtil.encodeHexStr(priBytes);

        return new Sm2KeyPair(pubHex, priHex);
    }

    /**
     * 解析公钥为 ECPublicKeyParameters。
     *
     * <p>除格式解析外，额外执行三项密码学校验，防止攻击者用无效曲线点实施攻击：
     * <ul>
     *   <li>无穷远点校验：O 点不能作为公钥；</li>
     *   <li>曲线方程校验：点必须落在 sm2p256v1 曲线上；</li>
     *   <li>子群阶校验：点乘以曲线阶 n 必须为无穷远点，排除小子群点。</li>
     * </ul></p>
     *
     * @throws IllegalArgumentException 公钥为空、格式非法或未通过曲线校验
     */
    public static ECPublicKeyParameters parsePublicKey(String publicKeyHex) {
        if (StrUtil.isBlank(publicKeyHex)) {
            throw new IllegalArgumentException("SM2 公钥不能为空");
        }
        String hex = publicKeyHex.trim();
        // 去掉可选的 0x 前缀，统一小写，避免上游大小写混用导致解码差异
        if (hex.startsWith("0x") || hex.startsWith("0X")) {
            hex = hex.substring(2);
        }
        // 如果未带 04 前缀且为 128 位十六进制，自动补齐 04 未压缩标识
        if (hex.length() == 128) {
            hex = "04" + hex;
        }
        if (hex.length() != UNCOMPRESSED_POINT_BYTES * 2 && hex.length() != COMPRESSED_POINT_BYTES * 2) {
            throw new IllegalArgumentException("SM2 公钥 Hex 长度非法（期望 130 位未压缩或 66 位压缩公钥）");
        }
        byte[] pubBytes = HexUtil.decodeHex(hex);
        ECPoint point;
        try {
            point = DOMAIN_PARAMS.getCurve().decodePoint(pubBytes);
        } catch (Exception e) {
            throw new IllegalArgumentException("SM2 公钥解码失败，不是合法的椭圆曲线点", e);
        }
        validateCurvePoint(point, "SM2 公钥");
        return new ECPublicKeyParameters(point, DOMAIN_PARAMS);
    }

    /**
     * 解析私钥为 ECPrivateKeyParameters。
     *
     * <p>按 GM/T 0003-2012 校验私钥标量取值范围 {@code 1 <= d <= n-2}：
     * d=0 无意义，d >= n-1 会退化为可预测标量，两者都必须拒绝。</p>
     *
     * @throws IllegalArgumentException 私钥为空、格式非法或数值越界
     */
    public static ECPrivateKeyParameters parsePrivateKey(String privateKeyHex) {
        if (StrUtil.isBlank(privateKeyHex)) {
            throw new IllegalArgumentException("SM2 私钥不能为空");
        }
        String hex = privateKeyHex.trim();
        if (hex.startsWith("0x") || hex.startsWith("0X")) {
            hex = hex.substring(2);
        }
        if (hex.length() > 64 || !HexUtil.isHexNumber(hex)) {
            throw new IllegalArgumentException("SM2 私钥格式非法（期望不超过 64 位十六进制字符）");
        }
        BigInteger d = new BigInteger(1, HexUtil.decodeHex(hex));
        BigInteger n = DOMAIN_PARAMS.getN();
        // GM/T 0003-2012 合法私钥范围：1 <= d <= n-2
        if (d.compareTo(BigInteger.ONE) < 0 || d.compareTo(n.subtract(BigInteger.ONE)) >= 0) {
            throw new IllegalArgumentException("SM2 私钥数值越界，必须位于 [1, n-2] 区间内");
        }
        return new ECPrivateKeyParameters(d, DOMAIN_PARAMS);
    }

    /**
     * 由 SM2 私钥推导未压缩公钥 Hex（130 位，04 开头，小写）。
     *
     * <p>用于启动期公私钥一致性校验：配置里同时写了 publicKey 与 privateKey 时，
     * 必须确认两者确实是一对，否则会出现「用 A 公钥加密、用 B 私钥解密」的静默失败。</p>
     *
     * @param privateKeyHex 64 位十六进制私钥
     * @return 130 位小写未压缩公钥 hex
     */
    public static String derivePublicKeyHex(String privateKeyHex) {
        ECPrivateKeyParameters priv = parsePrivateKey(privateKeyHex);
        ECPoint q = DOMAIN_PARAMS.getG().multiply(priv.getD()).normalize();
        validateCurvePoint(q, "由私钥推导的 SM2 公钥");
        return HexUtil.encodeHexStr(q.getEncoded(false)).toLowerCase();
    }

    /**
     * 归一化公钥为 130 位小写未压缩 hex（04 开头）。
     *
     * <p>接受 128 位裸 X||Y、130 位未压缩、66 位压缩三种输入，统一输出未压缩格式，
     * 保证下游比较与下发时格式一致。</p>
     *
     * @param publicKeyHex 任意合法 SM2 公钥编码
     * @return 130 位小写未压缩公钥 hex
     */
    public static String normalizePublicKeyHex(String publicKeyHex) {
        ECPublicKeyParameters pub = parsePublicKey(publicKeyHex);
        return HexUtil.encodeHexStr(pub.getQ().getEncoded(false)).toLowerCase();
    }

    /**
     * 校验椭圆曲线点合法性：非空、非无穷远点、满足曲线方程且属于正确子群。
     *
     * @param point 待校验的点
     * @param label 用于异常信息的对象名称
     */
    private static void validateCurvePoint(ECPoint point, String label) {
        if (point == null || point.isInfinity()) {
            throw new IllegalArgumentException(label + "不可为无穷远点");
        }
        if (!point.isValid()) {
            throw new IllegalArgumentException(label + "未通过 sm2p256v1 曲线方程或子群阶校验");
        }
    }

    /**
     * SM2 非对称加密（标准 C1C3C2 模式）
     *
     * @param publicKeyHex 130 位或 128 位十六进制公钥
     * @param plainText 待加密明文字符串
     * @return 包含 C1C3C2 模式密文的十六进制字符串（通常以 04 开头，表示未压缩的点 C1）
     */
    public static String encryptHex(String publicKeyHex, String plainText) throws Exception {
        if (plainText == null) {
            return null;
        }
        ECPublicKeyParameters pubKey = parsePublicKey(publicKeyHex);
        SM2Engine engine = new SM2Engine(new SM3Digest(), SM2Engine.Mode.C1C3C2);
        CipherParameters params = new ParametersWithRandom(pubKey, SECURE_RANDOM);
        engine.init(true, params);

        byte[] plainBytes = plainText.getBytes(StandardCharsets.UTF_8);
        byte[] cipherBytes = engine.processBlock(plainBytes, 0, plainBytes.length);
        return HexUtil.encodeHexStr(cipherBytes);
    }

    /**
     * SM2 非对称解密（标准 C1C3C2 模式）
     *
     * @param privateKeyHex 64 位十六进制私钥
     * @param cipherHex C1C3C2 模式密文（十六进制字符串，若带 04 前缀或未带均可自动适配）
     * @return 解密还原的 UTF-8 明文字符串
     */
    public static String decryptHex(String privateKeyHex, String cipherHex) throws Exception {
        if (StrUtil.isBlank(cipherHex)) {
            return cipherHex;
        }
        String hex = cipherHex.trim();
        if (hex.startsWith("0x") || hex.startsWith("0X")) {
            hex = hex.substring(2);
        }
        ECPrivateKeyParameters priKey = parsePrivateKey(privateKeyHex);

        // 兼容两种 C1 表示：
        // 1) BouncyCastle encryptHex 输出：04 || x || y || C3 || C2
        // 2) sm-crypto doEncrypt 输出：x || y || C3 || C2（不带 04）
        // 不能仅凭首字节是否为 "04" 判断：无前缀密文的 x 首字节也可能恰好是 0x04。
        // 因此两种形态都尝试，但每个候选都先做 C1 曲线点校验再进入解密。
        Exception last = null;
        for (String candidate : new String[] { hex, "04" + hex }) {
            try {
                byte[] cipherBytes = HexUtil.decodeHex(candidate);
                validateCipherC1Point(cipherBytes);
                SM2Engine engine = new SM2Engine(new SM3Digest(), SM2Engine.Mode.C1C3C2);
                engine.init(false, priKey);
                byte[] plainBytes = engine.processBlock(cipherBytes, 0, cipherBytes.length);
                return new String(plainBytes, StandardCharsets.UTF_8);
            } catch (Exception e) {
                last = e;
            }
        }
        throw last != null ? last : new IllegalArgumentException("SM2 密文格式非法");
    }

    /**
     * 校验 C1C3C2 密文的长度与 C1 点合法性。
     *
     * <p>C1 固定为 65 字节未压缩点，C3 固定为 32 字节 SM3 摘要，C2 至少 1 字节，
     * 因此最短合法密文为 98 字节。校验 C1 点可提前拒绝构造的无效曲线密文，
     * 避免把攻击者可控的点直接送入 {@code SM2Engine}。</p>
     */
    private static void validateCipherC1Point(byte[] cipherBytes) {
        int minLength = UNCOMPRESSED_POINT_BYTES + SM3_HASH_BYTES + 1;
        if (cipherBytes == null || cipherBytes.length < minLength) {
            throw new IllegalArgumentException("SM2 密文长度非法，最短需 " + minLength + " 字节");
        }
        byte[] c1Bytes = new byte[UNCOMPRESSED_POINT_BYTES];
        System.arraycopy(cipherBytes, 0, c1Bytes, 0, UNCOMPRESSED_POINT_BYTES);
        ECPoint c1Point;
        try {
            c1Point = DOMAIN_PARAMS.getCurve().decodePoint(c1Bytes);
        } catch (Exception e) {
            throw new IllegalArgumentException("SM2 密文 C1 点解码失败，存在无效曲线点风险", e);
        }
        validateCurvePoint(c1Point, "SM2 密文 C1 点");
    }

    /**
     * SM2 数字签名（私钥签名，带 SM3 摘要）
     *
     * @param privateKeyHex 64 位十六进制私钥
     * @param dataBytes 待签名数据明文
     * @return BouncyCastle 的 DER 编码签名（十六进制）。
     *         注意：这不是前端 sm-crypto 使用的 64 字节 r||s 拼接格式；
     *         如需与 sm-crypto.doSignature 互通，须额外做 DER 解码并按 32 字节定长拼接 r、s。
     */
    public static String signHex(String privateKeyHex, byte[] dataBytes) throws Exception {
        ECPrivateKeyParameters priKey = parsePrivateKey(privateKeyHex);
        SM2Signer signer = new SM2Signer(new SM3Digest());
        signer.init(true, new ParametersWithRandom(priKey, SECURE_RANDOM));
        signer.update(dataBytes, 0, dataBytes.length);
        byte[] derSignature = signer.generateSignature();

        // 当前返回 BouncyCastle 的 DER 编码签名；与前端 sm-crypto 的 64 字节 r||s 格式不通用，
        // 如需互通，调用方必须先做 DER 解码并按 32 字节定长拼接 r、s。
        return HexUtil.encodeHexStr(derSignature);
    }

    /**
     * SM2 数字签名验签（公钥验签）
     *
     * @param publicKeyHex 130 位或 128 位十六进制公钥
     * @param dataBytes 待验证明文数据
     * @param signatureHex 签名十六进制串（DER 编码）
     * @return 验签通过返回 true，失败返回 false
     */
    public static boolean verifyHex(String publicKeyHex, byte[] dataBytes, String signatureHex) {
        try {
            ECPublicKeyParameters pubKey = parsePublicKey(publicKeyHex);
            SM2Signer signer = new SM2Signer(new SM3Digest());
            signer.init(false, pubKey);
            signer.update(dataBytes, 0, dataBytes.length);
            byte[] sigBytes = HexUtil.decodeHex(signatureHex.trim());
            return signer.verifySignature(sigBytes);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 解析并解密客户端提交的用户口令（密码）。
     * <p>若客户端采用国密 SM2 满血标准公钥加密（支持 sm2: 前缀或标准十六进制密文），
     * 使用系统 SM2 椭圆私钥解密为原始明文；
     * 若未加密或非 SM2 密文格式，安全原样返回，确保向后兼容与绝对零回归。</p>
     *
     * @param privateKeyHex 服务端 SM2 椭圆私钥
     * @param rawPassword 原始传入密码字符串
     * @return 解密后的明文密码
     */
    public static String decryptPasswordIfEncrypted(String privateKeyHex, String rawPassword) {
        if (StrUtil.isBlank(rawPassword)) {
            return rawPassword;
        }
        String trimmed = rawPassword.trim();
        // 私钥未配置时，明文口令原样放行（兼容未启用 SM2 口令加密的部署），与此前行为一致
        if (StrUtil.isBlank(privateKeyHex)) {
            if (trimmed.startsWith("sm2:")) {
                // 口令已是密文而服务端没有私钥：绝不能把密文当成明文口令去比对或落库，
                // 否则注册会把密文的哈希存进库，该账号从此无法登录
                throw new com.admin.server.common.exception.BusinessException(500, "服务端未配置 SM2 私钥，无法解密口令");
            }
            return rawPassword;
        }
        // 1. 显式包含 sm2: 标识前缀的满血国密密文
        if (trimmed.startsWith("sm2:")) {
            String cipherHex = trimmed.substring(4);
            try {
                return decryptHex(privateKeyHex, cipherHex);
            } catch (Exception e) {
                throw new com.admin.server.common.exception.BusinessException(400, "密码解密失败，请刷新页面后重试");
            }
        }
        // 2. 无前缀但长度符合 SM2 C1C3C2 密文特征。
        //    带 04 前缀最短为 130(C1)+64(C3)+2(C2)=196；sm-crypto 无前缀最短为 128+64+2=194，
        //    这里取 192 作为保守下限，避免漏判短口令密文。
        if (trimmed.length() >= 192 && HexUtil.isHexNumber(trimmed)) {
            try {
                return decryptHex(privateKeyHex, trimmed);
            } catch (Exception ignored) {
                // 解密不成功则按原样作为明文（避免极端情况下普通密码被误判）
            }
        }
        return trimmed;
    }
}
