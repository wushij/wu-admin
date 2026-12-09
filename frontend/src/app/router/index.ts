import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '@/shared/session/user.store'
import { useSiteStore } from '@/shared/site/site.store'
import { hasMenuPermission } from '@/shared/session/permission'
import { isSessionAuthFailureError } from '@/shared/security/security-config'
import { getErrorMessage, isErrorToastShown } from '@/shared/http/axiosError'
import type { AppModule } from '@/shared/contracts/module'
import { errorRoutes } from './error-routes'

/**
 * 模块自注册聚合：新增 platform/business 模块只需提供 module.ts，
 * 无需修改本文件。
 */
const moduleFiles = import.meta.glob<{ default: AppModule }>(
  ['../../platform/*/module.ts', '../../business/*/module.ts'],
  { eager: true },
)

const modules = Object.values(moduleFiles)
  .map((mod) => mod.default)
  .sort((a, b) => a.name.localeCompare(b.name))

const publicRoutes: RouteRecordRaw[] = modules.flatMap((m) => m.publicRoutes ?? [])
const layoutChildren: RouteRecordRaw[] = modules.flatMap((m) => m.routes ?? [])

/**
 * 历史路径兼容跳转（业务路由已全部由各模块 module.ts 自注册）。
 */
const compatRedirects: RouteRecordRaw[] = [
  {
    path: 'system/ai-model',
    redirect: '/ai/model',
  },
]

const routes: RouteRecordRaw[] = [
  ...publicRoutes,
  ...errorRoutes,
  {
    path: '/',
    // 保持懒加载！严禁同步 import，避免登录页首屏打入后台壳与 AI 助手
    component: () => import('@/app/layouts/index.vue'),
    redirect: '/dashboard',
    children: [...layoutChildren, ...compatRedirects],
  },
  // 兜底：未匹配的路径统一进入 404
  {
    path: '/:pathMatch(.*)*',
    redirect: '/404',
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

/** 路由页访问仅以启用菜单树为准，避免 permissions 别名导致停用菜单仍可直链进入 */
function hasRoutePermission(userStore: ReturnType<typeof useUserStore>, required?: unknown): boolean {
  if (!required) return true
  const requiredPerm = String(required)
  if (!requiredPerm) return true
  return hasMenuPermission(userStore.menus || [], requiredPerm)
}

router.beforeEach(async (to) => {
  const siteStore = useSiteStore()
  await siteStore.ensureConfigLoaded()

  const userStore = useUserStore()

  document.title = to.meta.title ? `${to.meta.title} - Admin Platform` : 'Admin Platform'

  if (to.meta.requiresAuth === false) {
    if (to.path === '/login' && userStore.isLoggedIn) {
      return '/'
    }
    return
  }

  if (!userStore.isLoggedIn || !userStore.menus?.length) {
    try {
      // 登录成功时已拉取过用户信息与菜单，这里直接复用；仅冷启动/会话恢复才真正请求
      await userStore.ensureUserLoaded()
    } catch (error) {
      console.error('获取用户信息失败:', error)
      if (!isSessionAuthFailureError(error)) {
        // 已登录状态在 SPA 内路由切换时遇到网络/5xx 抖动：留在当前页，绝不误踢至登录页
        if (userStore.isLoggedIn) {
          if (!isErrorToastShown(error)) {
            ElMessage.error(getErrorMessage(error) || '网络连接异常，请稍后重试')
          }
          return false
        }
        // 冷启动恢复会话时遇到网络/5xx 抖动：引导至可重试页保留原目标路由，不误踢到登录页
        if (!isErrorToastShown(error)) {
          ElMessage.error(getErrorMessage(error) || '网络连接异常或服务暂不可用，请重试')
        }
        const safeRedirect =
          to.fullPath && to.fullPath.startsWith('/') && !to.fullPath.startsWith('//') && to.fullPath !== '/503'
            ? to.fullPath
            : '/dashboard'
        return `/503?redirect=${encodeURIComponent(safeRedirect)}`
      }
      return '/login'
    }
  }

  if (!userStore.isLoggedIn) {
    return '/login'
  }

  const required = to.matched
    .slice()
    .reverse()
    .find((record) => record.meta.permission)?.meta.permission

  if (required && !hasRoutePermission(userStore, required)) {
    return '/403'
  }
})

export default router
export { modules as registeredModules }
