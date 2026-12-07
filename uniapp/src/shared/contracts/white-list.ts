/**
 * 免登录白名单注册表（L0 契约）。
 *
 * 认证子域在 module.ts 中通过 ROUTES 注册，避免任何裸路径硬编码；
 * 组合根 bootstrap/registry 统一调用 registerWhiteRoutes。
 */
const whiteRoutes = new Set<string>()

/** 注册免登录路由（可重复调用，自动去重） */
export function registerWhiteRoutes(list: string[]): void {
  for (const route of list) {
    if (route) whiteRoutes.add(route)
  }
}

/** 判断当前 URL 是否命中免登录白名单 */
export function isWhiteRoute(url: string): boolean {
  const path = url.split('?')[0]
  for (const item of whiteRoutes) {
    if (path === item || path.endsWith(item)) return true
  }
  return false
}

/** 当前白名单快照（供测试与调试） */
export function getWhiteRoutes(): string[] {
  return [...whiteRoutes]
}
