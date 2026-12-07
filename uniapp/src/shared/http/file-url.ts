import { getToken } from '@/shared/security/token'
import { resolveApiBaseUrl } from '@/shared/http/api-base'

/** 移动端 img/video 须通过 query 携带 Token（幂等：已携带时替换而非重复追加） */
export function withTokenQuery(url: string): string {
  if (!url?.trim()) return ''
  const token = getToken()
  if (!token) return url
  const encoded = `Authorization=${encodeURIComponent(token)}`
  if (/[?&]Authorization=[^&]*/.test(url)) {
    return url.replace(/Authorization=[^&]*/, encoded)
  }
  const sep = url.includes('?') ? '&' : '?'
  return `${url}${sep}${encoded}`
}

const isH5 = import.meta.env.UNI_PLATFORM === 'h5'

function resolveApiOrigin(): string {
  const base = resolveApiBaseUrl()
  if (base.startsWith('http://') || base.startsWith('https://')) {
    return base.replace(/\/api\/?$/, '')
  }
  // #ifdef H5
  if (typeof window !== 'undefined') {
    return window.location.origin
  }
  // #endif
  return ''
}

/** 小程序/App 的 image/video 须完整 URL；H5 同域可继续用 /api 相对路径 */
function toAbsoluteApiUrl(path: string): string {
  const trimmed = path.trim()
  if (trimmed.startsWith('http://') || trimmed.startsWith('https://')) return trimmed

  let apiPath = trimmed.startsWith('/') ? trimmed : `/${trimmed}`
  if (apiPath.startsWith('/files/')) apiPath = `/api${apiPath}`

  const base = resolveApiBaseUrl()
  if (isH5 && !base.startsWith('http')) {
    return apiPath
  }

  const origin = resolveApiOrigin()
  if (!origin) return apiPath
  return `${origin}${apiPath}`
}

function normalizeFileApiUrl(url: string): string {
  if (!url) return ''
  const trimmed = url.trim()
  if (trimmed.startsWith('http://') || trimmed.startsWith('https://')) return trimmed
  // 后端存的路径通常已是 /api/files/...，不可再拼 VITE_API_BASE_URL，否则会 /api/api/...
  if (trimmed.startsWith('/api/') || trimmed === '/api') return toAbsoluteApiUrl(trimmed)
  if (trimmed.startsWith('api/')) return toAbsoluteApiUrl(`/${trimmed}`)
  if (trimmed.startsWith('files/')) return toAbsoluteApiUrl(`/api/${trimmed}`)
  if (trimmed.startsWith('/files/')) return toAbsoluteApiUrl(`/api${trimmed}`)
  const base = resolveApiBaseUrl()
  const merged = trimmed.startsWith('/') ? `${base}${trimmed}` : `${base}/${trimmed}`
  if (merged.startsWith('http://') || merged.startsWith('https://')) {
    return merged.replace(/\/api\/api\//, '/api/')
  }
  return toAbsoluteApiUrl(merged)
}

export function fileDisplayUrl(url?: string): string {
  if (!url?.trim()) return ''
  return withTokenQuery(normalizeFileApiUrl(url.trim()))
}

export function getPreviewApiUrl(id: number) {
  return withTokenQuery(toAbsoluteApiUrl(`/api/system/file/preview/${id}`))
}

export function getDownloadApiUrl(id: number) {
  return withTokenQuery(toAbsoluteApiUrl(`/api/system/file/download/${id}`))
}

/** 根据记录中的 bucket + objectKey 生成稳定的后端代理地址，兼容切换存储引擎前的旧记录 */
export function buildStorageProxyUrl(file: { filePath?: string; bucketName?: string }): string {
  if (!file.filePath || !file.bucketName) return ''
  const key = file.filePath
    .replace(/^\/+/, '')
    .split('/')
    .map(encodeURIComponent)
    .join('/')
  return toAbsoluteApiUrl(`/api/storage/files/${encodeURIComponent(file.bucketName)}/${key}`)
}

/** 流式预览 URL（对齐 PC getStreamPreviewUrl） */
export function getStreamPreviewUrl(file: {
  filePath?: string
  bucketName?: string
  fileType?: string
  url?: string
  id?: number
}): string {
  if (!file) return ''
  const proxy = buildStorageProxyUrl(file)
  if (proxy) {
    return withTokenQuery(proxy)
  }
  const type = file.fileType || ''
  if (file.url) {
    const direct = fileDisplayUrl(file.url)
    if (type.startsWith('image/') || type.startsWith('video/') || type.startsWith('audio/')) {
      return direct
    }
  }
  if (file.id) return getPreviewApiUrl(file.id)
  return file.url ? fileDisplayUrl(file.url) : ''
}

/** 解析用户/聊天头像地址（相对路径补 /api 前缀并携带 Token） */
export function resolveAvatarUrl(url?: string | null): string | undefined {
  if (!url?.trim()) return undefined
  const u = url.trim()
  if (u.startsWith('http://') || u.startsWith('https://')) return withTokenQuery(u)
  const path = u.startsWith('/api') ? u : u.startsWith('/') ? `/api${u}` : `/api/${u}`
  return withTokenQuery(path)
}

export function buildUserAvatarMap(entries: Array<{ userId: number; avatar?: string | null }>) {
  const map = new Map<number, string>()
  entries.forEach(({ userId, avatar }) => {
    if (userId && avatar) map.set(userId, avatar)
  })
  return map
}

export function resolveChatAvatar(
  userId: number | undefined,
  avatarMap: Map<number, string>,
  storedAvatar?: string | null,
) {
  let raw: string | undefined
  if (userId != null) raw = avatarMap.get(userId)
  if (!raw) raw = storedAvatar || undefined
  return resolveAvatarUrl(raw)
}
