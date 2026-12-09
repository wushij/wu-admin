import { sm2, sm3 } from 'sm-crypto'
import { sm4GcmEncrypt, sm4GcmDecrypt } from '@/shared/security/sm4'
import { getSecurityConfig } from '@/shared/security/security-config'
import { bindComplianceNotice } from '@/shared/security/compliance'

/** 无标准 Web Crypto 环境下的同步递增计数器，避免同毫秒内重复 */
let fallbackNonceSeq = 0

/**
 * 生成 32 位随机 Nonce 字符串（优先使用密码学强随机数生成器）
 *
 * <p>在 H5/标准运行时优先调用 {@code globalThis.crypto.getRandomValues}；
 * 在缺少同步 Web Crypto 的小程序运行时，将时间戳、高精度计时、多轮随机数与单调计数器
 * 经国密 SM3 摘要混淆后输出 32 位不可预测十六进制串，避免直接暴露裸 Math.random()。</p>
 */
export function generateNonce(): string {
  const bytes = new Uint8Array(16)
  const webCrypto =
    typeof globalThis !== 'undefined' && typeof globalThis.crypto?.getRandomValues === 'function'
      ? globalThis.crypto
      : typeof window !== 'undefined' && typeof window.crypto?.getRandomValues === 'function'
        ? window.crypto
        : null
  if (webCrypto) {
    webCrypto.getRandomValues(bytes)
    let nonce = ''
    for (let i = 0; i < bytes.length; i++) {
      nonce += bytes[i].toString(16).padStart(2, '0')
    }
    return nonce
  }
  fallbackNonceSeq = (fallbackNonceSeq + 1) % 0x1_0000_0000
  const perfNow =
    typeof performance !== 'undefined' && typeof performance.now === 'function'
      ? performance.now()
      : 0
  const seed = `${Date.now()}:${perfNow}:${fallbackNonceSeq}:${Math.random()}:${Math.random()}:${Math.random()}`
  return sm3(seed).slice(0, 32)
}

/**
 * 获取当前毫秒时间戳字符串
 */
export function getTimestamp(): string {
  return Date.now().toString()
}

/**
 * 将任意 UTF-8 字符串按原始字节转为十六进制，用于 HMAC-SM3 密钥编码。
 *
 * <p>与后端 {@code signKey.getBytes(StandardCharsets.UTF_8)} 保持严格字节一致：
 * 即使密钥本身恰好为 32 位十六进制字符，也必须按 UTF-8 文本字节（32 字节）而非
 * 原始 16 字节二进制解码，否则两端 HMAC-SM3 摘要会失配。</p>
 */
function utf8ToHex(rawKey: string): string {
  if (typeof TextEncoder !== 'undefined') {
    const bytes = new TextEncoder().encode(rawKey)
    let hex = ''
    for (let i = 0; i < bytes.length; i++) {
      hex += bytes[i].toString(16).padStart(2, '0')
    }
    return hex
  }
  const encoded = encodeURIComponent(rawKey)
  let hex = ''
  for (let i = 0; i < encoded.length; i++) {
    if (encoded[i] === '%' && i + 2 < encoded.length) {
      hex += encoded.slice(i + 1, i + 3).toLowerCase()
      i += 2
    } else {
      hex += encoded.charCodeAt(i).toString(16).padStart(2, '0')
    }
  }
  return hex
}

/**
 * SM4 加密（全面升级为满血标准 SM4-GCM 认证加密模式）
 * 12 字节安全随机 IV + 16 字节 GMAC 认证 Tag
 * 输出格式：Base64(IV + Ciphertext + Tag)
 */
export function encryptSm4(plainText: string, secretKey: string): string {
  if (!plainText) return ''
  if (!secretKey) {
    throw new Error('SM4 加密失败：密钥未下发')
  }
  return sm4GcmEncrypt(secretKey, plainText)
}

/**
 * SM4-GCM 认证解密（Fail-Closed）。
 *
 * <p>只接受 Base64(IV[12] + Ciphertext + Tag[16]) 格式；Tag 校验失败、密钥缺失或
 * 密文被篡改时一律抛异常，不再降级到 CBC/ECB，避免削弱 AEAD 的完整性保护。</p>
 */
export function decryptSm4(cipherText: string, secretKey: string): string {
  if (!cipherText) return ''
  if (!secretKey) {
    throw new Error('移动端 SM4 密钥未下发，无法解密响应数据')
  }
  return sm4GcmDecrypt(secretKey, cipherText.trim())
}

/**
 * 满血国密 SM2 非对称加密（GM/T 0003-2012 C1C3C2 模式）
 * 用于登录、注册等高敏感场景口令传输，杜绝明文或残血模式传输
 *
 * <p><b>失败即中止：</b>服务端明确关闭口令加密时原样返回；
 * 一旦处于「启用口令加密」状态，公钥缺失或加密失败都必须抛错——
 * 把明文口令发出去比让用户重试危险得多。</p>
 *
 * @param plainText 待加密明文字符串（如登录口令）
 * @param explicitPublicKey 可选显式指定的 04 开头或无前缀 128/130 位十六进制公钥
 * @returns 加密后的密文，统一携带 sm2: 前缀
 * @throws Error 公钥未就绪或加密失败
 */
export function encryptSm2(plainText: string, explicitPublicKey?: string): string {
  if (!plainText) return ''
  // 避免对已加密口令重复加密
  if (plainText.startsWith('sm2:')) {
    return plainText
  }

  const secConfig = getSecurityConfig()
  const publicKey = (explicitPublicKey || secConfig.sm2PublicKey || '').trim()

  // 服务端明确关闭了口令加密：原样放行，是否接受明文由部署方决定。
  // 注意这里不能要求 publicKey 为空：后端关闭开关时仍会下发公钥，若把公钥存在
  // 当作「已启用」继续加密，就与开关语义相反了
  if (explicitPublicKey === undefined && secConfig.sm2EncryptEnabled === false) {
    return plainText
  }
  if (!publicKey) {
    // 处于启用状态却没有公钥：说明配置接口异常或尚未加载完成，不能把明文发出去
    throw new Error('安全公钥尚未就绪，请返回重新进入页面后重试')
  }

  try {
    // 统一格式化为未压缩公钥格式（若缺失 04 前缀则补齐）
    let cleanKey = publicKey
    if (cleanKey.length === 128) {
      cleanKey = '04' + cleanKey
    }

    // sm-crypto cipherMode: 1 代表国家标准现行的 C1C3C2 顺序，0 代表旧版 C1C2C3
    const cipherHex = sm2.doEncrypt(plainText, cleanKey, 1)
    if (!cipherHex) {
      throw new Error('SM2 加密返回空结果')
    }
    return `sm2:${cipherHex}`
  } catch (err) {
    console.error('移动端 SM2 加密失败，已中止提交:', err)
    throw new Error('密码加密失败，请重试', { cause: err })
  }
}

/**
 * 国密 HMAC-SM3 签名计算
 */
export function signHmacSm3(content: string, signKey: string): string {
  if (!content || !signKey) return ''
  try {
    const hexKey = utf8ToHex(signKey)
    return sm3(content, { key: hexKey })
  } catch (err) {
    console.error('HMAC-SM3 签名失败:', err)
    return ''
  }
}

bindComplianceNotice(encryptSm4)
bindComplianceNotice(signHmacSm3)
bindComplianceNotice(encryptSm2)
