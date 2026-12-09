import { isApiSuccessCode } from '@/shared/http/api-response'
import { ROUTES } from '@/shared/contracts/routes'
import type { ApiResult } from '@/shared/http/types'
import { getToken, removeToken } from '@/shared/security/token'
import { resolveApiBaseUrl } from '@/shared/http/api-base'
import http from '@/shared/http/client'
import { decryptSm4, generateNonce, getTimestamp, signHmacSm3 } from '@/shared/security/crypto'
import {
  clearSignKeys,
  getClientId,
  getSecurityConfig,
  requestSessionSignKey,
  resetSecurityConfig,
} from '@/shared/security/security-config'

const BASE_URL = resolveApiBaseUrl()

let lastForbiddenToastAt = 0

function handleUploadAuthError(code: number, message: string) {
  if (code === 401) {
    uni.showToast({ title: '登录已过期', icon: 'none' })
    // 同步清理会话密钥并轮换 clientId，避免跳回登录页后沿用旧账号绑定的 clientId 导致匿名协商 403
    resetSecurityConfig()
    removeToken()
    uni.reLaunch({ url: ROUTES.AUTH.LOGIN })
    return
  }
  if (code === 403) {
    const now = Date.now()
    if (now - lastForbiddenToastAt < 2000) return
    lastForbiddenToastAt = now
    uni.showToast({ title: message || '权限不足', icon: 'none' })
  }
}

/** 按 MIME 推断扩展名，兜底为 jpg（聊天/AI 附件压缩后均为图片） */
function extFromMime(mime: string): string {
  const sub = (mime || '').split('/')[1] || ''
  if (!sub) return 'jpg'
  const normalized = sub.toLowerCase().replace('jpeg', 'jpg').split('+')[0]
  return /^[a-z0-9]{2,5}$/.test(normalized) ? normalized : 'jpg'
}

/**
 * H5 端 canvas 压缩后通过原生 URL.createObjectURL 生成的 blob 地址，
 * uni.uploadFile 内部取不到文件名，会以「file-时间戳」无扩展名上传，
 * 导致后端扩展名校验失败（400 文件必须包含扩展名）。
 * 这里先取回 Blob 并包装成带扩展名的 File，再通过 files 字段上传。
 */
async function buildH5Files(
  filePath: string,
  fieldName: string,
): Promise<Array<{ name: string; file: File }> | null> {
  // #ifdef H5
  if (filePath.startsWith('blob:')) {
    try {
      const resp = await fetch(filePath)
      const blob = await resp.blob()
      const type = blob.type || 'image/jpeg'
      const file = new File([blob], `upload-${Date.now()}.${extFromMime(type)}`, { type })
      return [{ name: fieldName, file }]
    } catch {
      return null
    }
  }
  // #endif
  return null
}

/** 构造与后端 ApiSecurityFilter 一致的规范化签名路径 */
function buildUploadSignedPath(url: string): string {
  let fullPath = url || ''
  if (fullPath.startsWith('/api/')) {
    fullPath = fullPath.substring(4)
  } else if (!fullPath.startsWith('/')) {
    fullPath = '/' + fullPath
  }
  try {
    fullPath = decodeURIComponent(fullPath)
  } catch {
    /* 保留原始编码 */
  }
  return fullPath
}

/** 大小写不敏感读取响应头 */
function readHeaderIgnoreCase(
  headers: Record<string, string | number | boolean | null | undefined> | undefined,
  name: string,
): string | undefined {
  if (!headers) return undefined
  const target = name.toLowerCase()
  for (const [k, v] of Object.entries(headers)) {
    if (k.toLowerCase() === target && v != null) {
      return String(v)
    }
  }
  return undefined
}

/** 判断 403 提示是否因会话密钥过期引起 */
function isSignKeyExpiredMessage(message?: string): boolean {
  if (!message) return false
  return (
    message.includes('签名密钥') ||
    message.includes('加密会话密钥') ||
    message.includes('签名验证失败') ||
    message.includes('X-Signature')
  )
}

interface UploadResponseLike {
  data: string
  statusCode?: number
  header?: Record<string, string | number | boolean | null | undefined>
}

async function performUpload<T>(
  options: {
    url: string
    filePath: string
    name?: string
    formData?: Record<string, string>
  },
  isRetry: boolean,
): Promise<ApiResult<T>> {
  const token = getToken()
  const fieldName = options.name || 'file'

  // 确保会话签名/加密密钥就绪，避免触发网关 403
  if (token) {
    const existing = getSecurityConfig()
    if (!existing.sm3SignKey && !existing.sm4Key) {
      try {
        await requestSessionSignKey(http)
      } catch {
        /* 忽略异常，继续尝试发送 */
      }
    }
  }

  const timestamp = getTimestamp()
  const nonce = generateNonce()
  const secConfig = getSecurityConfig()
  const header: Record<string, string> = {
    'X-Timestamp': timestamp,
    'X-Nonce': nonce,
    'X-Client-Id': getClientId(),
    'X-Client-Platform': 'app',
  }
  if (token) {
    header.Authorization = token
  }

  // multipart 上传使用空体路径签名（METHOD\n路径\ntimestamp\nnonce\n），与后端 ApiSecurityFilter 对齐
  if (
    secConfig.sm3SignKey &&
    (secConfig.sm3SignEnabled !== false || secConfig.sm2SignEnabled !== false)
  ) {
    const signedPath = buildUploadSignedPath(options.url)
    const signContent = `POST\n${signedPath}\n${timestamp}\n${nonce}\n`
    const signature = signHmacSm3(signContent, secConfig.sm3SignKey)
    if (signature) {
      header['X-Signature'] = signature
    }
  }

  const activeSm4Key =
    secConfig.sm4Key && secConfig.sm4EncryptEnabled !== false ? secConfig.sm4Key : ''
  if (activeSm4Key) {
    header['X-Accept-Encrypted'] = '1'
  }

  const files = await buildH5Files(options.filePath, fieldName).catch(() => null)

  const res = await new Promise<UploadResponseLike>((resolve, reject) => {
    const payload = {
      url: `${BASE_URL}${options.url}`,
      filePath: options.filePath,
      name: fieldName,
      formData: options.formData,
      header,
      ...(files ? { files } : {}),
      success: (r: UploadResponseLike) => resolve(r),
      fail: (err: unknown) => reject(err),
    }
    uni.uploadFile(payload as unknown as UniApp.UploadFileOption)
  })

  // 401 优先于解密处理，避免会话失效时误弹响应解密失败提示
  if (res.statusCode === 401) {
    handleUploadAuthError(401, '登录已过期')
    throw new Error('登录已过期')
  }

  // 解密后端 SM4-GCM 加密响应（Fail-Closed，严禁裸抛未捕获异常）
  let rawText = typeof res.data === 'string' ? res.data : String(res.data ?? '')
  const encFlag = readHeaderIgnoreCase(res.header, 'x-encrypted')
  const encPayload = readHeaderIgnoreCase(res.header, 'x-encrypted-payload')
  const isEncrypted =
    encFlag === '1' || (typeof encPayload === 'string' && encPayload.toUpperCase() === 'SM4-GCM')
  if (isEncrypted && rawText) {
    const decryptKey = activeSm4Key || getSecurityConfig().sm4Key || ''
    try {
      rawText = decryptSm4(rawText, decryptKey)
    } catch {
      // 403 表示网关拦截尚未落盘（无副作用），允许刷新会话密钥静默重试一次
      if (!isRetry && res.statusCode === 403) {
        clearSignKeys()
        try {
          await requestSessionSignKey(http)
          return await performUpload<T>(options, true)
        } catch {
          /* 续期失败后按下方统一错误提示 */
        }
      }
      uni.showToast({ title: '响应数据认证解密失败，请重试', icon: 'none' })
      throw new Error('响应数据认证解密失败')
    }
  }

  let body: ApiResult<T>
  try {
    body = JSON.parse(rawText) as ApiResult<T>
  } catch {
    throw new Error('上传失败')
  }

  if (isApiSuccessCode(body.code)) {
    return body
  }

  const msg = body.message || body.msg || '上传失败'
  const effectiveCode = res.statusCode === 403 ? 403 : body.code
  // 会话签名/加密密钥失效时，静默刷新并重试一次
  if (!isRetry && effectiveCode === 403 && isSignKeyExpiredMessage(msg)) {
    clearSignKeys()
    try {
      await requestSessionSignKey(http)
      return await performUpload<T>(options, true)
    } catch {
      /* 续期失败后按原始错误提示 */
    }
  }

  handleUploadAuthError(effectiveCode, msg)
  throw new Error(msg)
}

export function uploadFile<T = unknown>(options: {
  url: string
  filePath: string
  name?: string
  formData?: Record<string, string>
}): Promise<ApiResult<T>> {
  return performUpload<T>(options, false)
}
