/** 解析 API 根路径：H5 环境优先使用相对路径 /api (结合 Vite / Nginx 反向代理) */
export function resolveApiBaseUrl(): string {
  // #ifdef H5
  return '/api'
  // #endif

  const configured = import.meta.env.VITE_API_BASE_URL || '/api'

  // #ifdef MP-WEIXIN
  if (import.meta.env.PROD && configured.startsWith('/')) {
    const origin = (import.meta.env.VITE_API_PRODUCTION_ORIGIN || '').replace(/\/$/, '')
    if (origin) return `${origin}${configured}`
  }
  // #endif

  return configured
}
