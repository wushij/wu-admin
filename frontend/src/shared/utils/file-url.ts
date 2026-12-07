/**
 * 文件资源 URL 工具（纯函数，无业务依赖）。
 *
 * <p>同域资源 URL（img/video 等）依赖 httpOnly Cookie 鉴权，不再拼接 Token 查询参数；
 * 非绝对地址统一补 `/api` 前缀。从 api/system/file 抽离后，
 * shared 与页面层可复用而不反向依赖文件业务模块。</p>
 */

/** 同域资源 URL：保留原样（鉴权由 httpOnly Cookie 承担） */
export function withTokenQuery(url: string): string {
  return url || ''
}

/** 将后端返回的相对文件地址规范为同源 `/api` 地址；绝对地址与已带前缀的地址原样返回 */
export function normalizeFileApiUrl(url: string): string {
  if (!url) return ''
  if (url.startsWith('http')) return url
  if (url.startsWith('/api')) return url
  return url.startsWith('/') ? `/api${url}` : `/api/${url}`
}
