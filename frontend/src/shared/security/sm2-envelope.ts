/**
 * 前端国密 SM2 + SM4-GCM 混合数字信封（模式 B）。
 *
 * <p>与后端 {@code Sm2EnvelopeService} 严格逐字节对齐。协议流程：</p>
 * <ol>
 *   <li>本地生成 32 字节密码学随机种子 {@code k}；</li>
 *   <li>用平台 SM2 公钥加密 {@code {k, ts, nonce}} 放入请求头 {@code X-Sm2-Envelope}；</li>
 *   <li>用 {@code HMAC-SM3(k, 请求盐)} 前 16 字节做请求体加密密钥；</li>
 *   <li>用 {@code HMAC-SM3(k, 响应盐)} 前 16 字节做响应体解密密钥；</li>
 *   <li>SM4-GCM 的 AAD 绑定 {@code 方法\n路径\n时间戳\nNonce\n密钥版本}，
 *       响应侧再追加 {@code \nRESP}。</li>
 * </ol>
 *
 * <p><b>为什么每次请求都换密钥：</b>密钥不落服务端任何存储，即使服务端被入侵，
 * 攻击者也无法解出历史流量。代价是每个高危请求多一次 SM2 解密，
 * 因此只用于登录、注册、改密这类低频高敏操作。</p>
 */
import { sm2, sm3 } from 'sm-crypto'
import {
  bytesToBase64,
  generateRandomBytes,
  sm4GcmDecrypt,
  sm4GcmEncrypt,
  stringToUtf8Bytes,
} from './sm4'
import { bindComplianceNotice } from './compliance'

/** 协议标识，与后端 Sm2EnvelopeService.PROTOCOL_MODE 一致 */
export const SM2_ENVELOPE_PROTOCOL = 'SM2-SM4-GCM'
/** 请求头名，与后端一致 */
export const ENVELOPE_HEADER = 'X-Sm2-Envelope'
/** 密钥版本请求头名 */
export const KEY_VERSION_HEADER = 'X-Sm2-Key-Version'
/** 请求方向派生盐，必须与后端 REQUEST_KEY_SALT 完全一致 */
export const REQUEST_KEY_SALT = 'WuAdmin#SM2EnvReq@2026'
/** 响应方向派生盐，必须与后端 RESPONSE_KEY_SALT 完全一致 */
export const RESPONSE_KEY_SALT = 'WuAdmin#SM2EnvResp@2026'

/** 平台 SM2 公钥与版本，由 /auth/sm2-public-key 下发 */
export interface Sm2PublicKeyInfo {
  enabled: boolean
  keyVersion: number
  publicKey: string
  protocol: string
}

/** 封装后的请求载荷 */
export interface SealedRequest {
  /** SM4-GCM 加密后的请求体（Base64） */
  cipherBody: string
  /** SM2 加密后的信封（hex） */
  envelopeHex: string
  /** 密钥版本 */
  keyVersion: number
  /** 信封内时间戳 */
  timestamp: number
  /** 信封内 nonce */
  nonce: string
  /** 响应解密子密钥（16 字节 Latin-1 字符串） */
  responseKey16: string
  /** 响应侧 AAD */
  responseAad: Uint8Array
}

/**
 * 校验并归一化 SM2 公钥为 130 位小写未压缩 hex。
 *
 * @throws Error 公钥格式非法时抛出，避免用坏公钥加密后才发现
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
 * 以原始字节为密钥计算 HMAC-SM3（与后端 Sm3HmacUtil.hmac 对齐）。
 *
 * <p>sm-crypto 的 {@code sm3(content, {key})} 要求 key 为 hex 字符串，
 * 因此这里先把字节数组转 hex 再传入，等价于直接以字节为密钥。</p>
 *
 * @param keyBytes 密钥字节
 * @param content 待认证内容
 * @returns 64 位小写 hex
 */
function hmacSm3Bytes(keyBytes: Uint8Array, content: string): string {
  const hexKey = Array.from(keyBytes, (b) => b.toString(16).padStart(2, '0')).join('')
  return sm3(content, { key: hexKey })
}

/**
 * 把 64 位 hex 摘要的前 32 位（16 字节）转成 Latin-1 单字节字符串。
 *
 * <p>Latin-1 下每个字符恰好编码为 1 字节，可完整承载 0x00~0xFF，
 * 这是前后端共享 16 字节密钥的约定格式。</p>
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
 * 构建请求侧 AAD，必须与后端 buildRequestAad 逐字节一致。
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
 * 构建响应侧 AAD，必须与后端 buildResponseAad 逐字节一致。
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
 *
 * @param params 请求上下文
 * @returns 密文体、信封、双向密钥与 AAD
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

  // 1. 32 字节高熵随机种子：每个请求独立，用完即弃
  const seedBytes = generateRandomBytes(32)
  const { requestKey16, responseKey16 } = deriveEnvelopeSubKeys(seedBytes)

  // 2. 构建双向 AAD
  const requestAad = buildRequestAad(method, signedPath, timestamp, nonce, version)
  const responseAad = buildResponseAad(method, signedPath, timestamp, nonce, version)

  // 3. 用请求子密钥 + 请求 AAD 加密请求体
  const cipherBody = sm4GcmEncrypt(requestKey16, plainJson, undefined, requestAad)

  // 4. 用 SM2 公钥封装种子与上下文
  const envelopePlain = JSON.stringify({
    k: bytesToBase64(seedBytes),
    ts: timestamp,
    nonce,
  })
  // sm-crypto 的 C1C3C2 输出省略 04 前缀，这里补上以与后端严格对齐
  const envelopeHex = '04' + sm2.doEncrypt(envelopePlain, publicKey, 1).toLowerCase()

  return { cipherBody, envelopeHex, keyVersion: version, timestamp, nonce, responseKey16, responseAad }
}

/**
 * 解密模式 B 响应体。
 *
 * @param sealed 原始请求的封装上下文（含响应子密钥与 AAD）
 * @param cipherBase64 响应体密文
 * @returns 明文 JSON 字符串
 * @throws Error Tag 校验失败或密钥不匹配时抛出（Fail-Closed）
 */
export function decryptSealedResponse(sealed: SealedRequest, cipherBase64: string): string {
  if (!cipherBase64) {
    return ''
  }
  return sm4GcmDecrypt(sealed.responseKey16, cipherBase64.trim(), sealed.responseAad)
}

bindComplianceNotice(createSealedRequest)
