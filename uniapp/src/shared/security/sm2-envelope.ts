/**
 * 移动端国密 SM2 + SM4-GCM 混合数字信封（模式 B）。
 *
 * <p>与 PC 端 {@code frontend/src/utils/security/sm2-envelope.ts}
 * 及后端 {@code Sm2EnvelopeService} 严格逐字节对齐。两端实现必须保持同源，
 * 任一处盐值、AAD 拼接顺序或编码方式变化都会导致认证失败。</p>
 *
 * <p>协议流程：客户端生成一次性随机种子 → SM2 公钥封装 → HMAC-SM3 派生双向子密钥
 * → SM4-GCM 加解密，AAD 绑定方法/路径/时间戳/Nonce/密钥版本。</p>
 */
import { sm2, sm3 } from 'sm-crypto'
import {
  bytesToBase64,
  generateRandomBytes,
  sm4GcmDecrypt,
  sm4GcmEncrypt,
  stringToUtf8Bytes,
} from '@/shared/security/sm4'
import { bindComplianceNotice } from '@/shared/security/compliance'

/** 协议标识，与后端一致 */
export const SM2_ENVELOPE_PROTOCOL = 'SM2-SM4-GCM'
/** 信封请求头名 */
export const ENVELOPE_HEADER = 'X-Sm2-Envelope'
/** 密钥版本请求头名 */
export const KEY_VERSION_HEADER = 'X-Sm2-Key-Version'
/** 请求方向派生盐，必须与后端完全一致 */
export const REQUEST_KEY_SALT = 'WuAdmin#SM2EnvReq@2026'
/** 响应方向派生盐，必须与后端完全一致 */
export const RESPONSE_KEY_SALT = 'WuAdmin#SM2EnvResp@2026'

/** 平台 SM2 公钥信息 */
export interface Sm2PublicKeyInfo {
  enabled: boolean
  keyVersion: number
  publicKey: string
  protocol: string
}

/** 封装后的请求载荷 */
export interface SealedRequest {
  cipherBody: string
  envelopeHex: string
  keyVersion: number
  timestamp: number
  nonce: string
  responseKey16: string
  responseAad: Uint8Array
}

/**
 * 归一化并校验 SM2 公钥为 130 位未压缩 hex。
 */
function normalizePublicKey(publicKeyHex: string): string {
  let clean = (publicKeyHex || '').trim().replace(/^0x/i, '').toLowerCase()
  if (clean.length === 128) {
    clean = '04' + clean
  }
  if (!/^04[0-9a-f]{128}$/.test(clean)) {
    throw new Error('SM2 公钥格式无效，必须是 130 位未压缩 hex')
  }
  return clean
}

/**
 * 以原始字节为密钥计算 HMAC-SM3。
 *
 * <p>sm-crypto 的 key 参数要求 hex 字符串，因此先把字节转 hex，
 * 等价于直接以字节为密钥，与后端 {@code Sm3HmacUtil.hmac} 一致。</p>
 */
function hmacSm3Bytes(keyBytes: Uint8Array, content: string): string {
  const hexKey = Array.from(keyBytes, (b) => b.toString(16).padStart(2, '0')).join('')
  return sm3(content, { key: hexKey })
}

/**
 * 64 位 hex 摘要前 32 位转 Latin-1 单字节字符串（16 字节密钥）。
 */
function hex32ToKey16(hashHex: string): string {
  let key16 = ''
  for (let i = 0; i < 32; i += 2) {
    key16 += String.fromCharCode(parseInt(hashHex.substring(i, i + 2), 16))
  }
  return key16
}

/**
 * 由会话种子派生双向子密钥。
 */
export function deriveEnvelopeSubKeys(seedBytes: Uint8Array): {
  requestKey16: string
  responseKey16: string
} {
  if (!seedBytes || seedBytes.length < 16) {
    throw new Error('SM2 信封会话种子长度不得少于 16 字节')
  }
  return {
    requestKey16: hex32ToKey16(hmacSm3Bytes(seedBytes, REQUEST_KEY_SALT)),
    responseKey16: hex32ToKey16(hmacSm3Bytes(seedBytes, RESPONSE_KEY_SALT)),
  }
}

/**
 * 构建请求侧 AAD，与后端逐字节一致。
 */
export function buildRequestAad(
  method: string,
  signedPath: string,
  timestamp: number,
  nonce: string,
  keyVersion: number,
): Uint8Array {
  const m = (method || 'POST').trim().toUpperCase()
  const p = signedPath || '/'
  return stringToUtf8Bytes(`${m}\n${p}\n${timestamp}\n${nonce}\n${keyVersion}`)
}

/**
 * 构建响应侧 AAD，与后端逐字节一致。
 */
export function buildResponseAad(
  method: string,
  signedPath: string,
  timestamp: number,
  nonce: string,
  keyVersion: number,
): Uint8Array {
  const m = (method || 'POST').trim().toUpperCase()
  const p = signedPath || '/'
  return stringToUtf8Bytes(`${m}\n${p}\n${timestamp}\n${nonce}\n${keyVersion}\nRESP`)
}

/**
 * 生成完整的模式 B 加密请求载荷。
 */
export function createSealedRequest(params: {
  method: string
  signedPath: string
  plainJson: string
  publicKeyHex: string
  keyVersion: number
  timestamp: number
  nonce: string
}): SealedRequest {
  const { method, signedPath, plainJson, keyVersion, timestamp, nonce } = params
  const publicKey = normalizePublicKey(params.publicKeyHex)
  const version = keyVersion > 0 ? keyVersion : 1

  // 每请求一次性 32 字节随机种子，用完即弃，不落任何存储
  const seedBytes = generateRandomBytes(32)
  const { requestKey16, responseKey16 } = deriveEnvelopeSubKeys(seedBytes)

  const requestAad = buildRequestAad(method, signedPath, timestamp, nonce, version)
  const responseAad = buildResponseAad(method, signedPath, timestamp, nonce, version)

  const cipherBody = sm4GcmEncrypt(requestKey16, plainJson, undefined, requestAad)

  const envelopePlain = JSON.stringify({
    k: bytesToBase64(seedBytes),
    ts: timestamp,
    nonce,
  })
  // sm-crypto 的 C1C3C2 输出省略 04 前缀，补齐后与后端严格对齐
  const envelopeHex = '04' + sm2.doEncrypt(envelopePlain, publicKey, 1).toLowerCase()

  return { cipherBody, envelopeHex, keyVersion: version, timestamp, nonce, responseKey16, responseAad }
}

/**
 * 解密模式 B 响应体。
 *
 * @throws Error Tag 校验失败时抛出（Fail-Closed）
 */
export function decryptSealedResponse(sealed: SealedRequest, cipherBase64: string): string {
  if (!cipherBase64) {
    return ''
  }
  return sm4GcmDecrypt(sealed.responseKey16, cipherBase64.trim(), sealed.responseAad)
}

bindComplianceNotice(createSealedRequest)
