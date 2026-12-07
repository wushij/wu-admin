import { isWhiteRoute } from '@/shared/contracts/white-list'
import { hasToken } from '@/shared/security/token'
import { getCurrentPageUrl, getCurrentRoute } from '@/shared/nav/stack/navigate-back'
import { recordNavParent } from '@/shared/nav/stack/nav-history'
import { useUserStore } from '@/shared/session/user.store'
import { ROUTES } from '@/shared/contracts/routes'
import { registeredQuickEntries } from '@/app/bootstrap/registry'

const TAB_ROUTES = new Set<string>(Object.values(ROUTES.TABS))

let deferFromTabOnce = false

export function setupRouteGuard() {
  const pathPermMap = new Map<string, string>()
  for (const e of registeredQuickEntries) {
    if (e.path && e.permission) pathPermMap.set(e.path, e.permission)
  }

  uni.addInterceptor('navigateTo', {
    invoke(args: { url: string; events?: Record<string, (...args: unknown[]) => void> }) {
      if (deferFromTabOnce) {
        deferFromTabOnce = false
        return true
      }

      const path = args.url.split('?')[0]
      if (isWhiteRoute(path)) return true
      if (!hasToken()) {
        uni.reLaunch({ url: ROUTES.AUTH.LOGIN })
        return false
      }

      const requiredPerm = pathPermMap.get(path)
      if (requiredPerm) {
        const userStore = useUserStore()
        if (!userStore.hasMenuPermission(requiredPerm)) {
          uni.showToast({ title: '暂无权限访问', icon: 'none' })
          // 优先回到工作台功能入口页
          uni.switchTab({ url: ROUTES.TABS.WORK })
          return false
        }
      }

      const fromRoute = getCurrentRoute()
      const fromUrl = getCurrentPageUrl() || (fromRoute ? `/${fromRoute}` : '')
      recordNavParent(args.url, fromUrl)

      // #ifdef H5
      if (fromRoute && TAB_ROUTES.has(fromRoute)) {
        deferFromTabOnce = true
        setTimeout(() => uni.navigateTo(args), 0)
        return false
      }
      // #endif

      return true
    },
  })

  const redirectMethods = ['redirectTo', 'reLaunch', 'switchTab'] as const
  redirectMethods.forEach((method) => {
    uni.addInterceptor(method, {
      invoke(args: { url: string }) {
        const path = args.url.split('?')[0]
        if (isWhiteRoute(path)) return true
        if (!hasToken()) {
          uni.reLaunch({ url: ROUTES.AUTH.LOGIN })
          return false
        }
        const requiredPerm = pathPermMap.get(path)
        if (requiredPerm) {
          const userStore = useUserStore()
          if (!userStore.hasMenuPermission(requiredPerm)) {
            uni.showToast({ title: '暂无权限访问', icon: 'none' })
            uni.switchTab({ url: ROUTES.TABS.WORK })
            return false
          }
        }
        return true
      },
    })
  })
}

export async function bootstrapSession(refreshUser: () => Promise<void>) {
  if (!hasToken()) return
  try {
    await refreshUser()
  } catch {
    // 若会话加载失败且 Token 已被清理，且当前位于受保护页面，自动跳转至登录页
    if (!hasToken()) {
      const currentRoute = getCurrentRoute()
      if (!currentRoute || !isWhiteRoute(currentRoute)) {
        uni.reLaunch({ url: ROUTES.AUTH.LOGIN })
      }
    }
  }
}
