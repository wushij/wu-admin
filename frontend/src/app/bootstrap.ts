import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import '@/shared/styles/admin-page.scss'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import VueParticles from '@tsparticles/vue3'
import { loadSlim } from '@tsparticles/slim'

import App from './App.vue'
import router from './router'
import { configureHttp } from '@/shared/http/request'
import { requestRiskChallenge } from './risk-challenge'
import { useUserStore } from '@/shared/session/user.store'
import { setupRecycleContributors } from './recycle-registry'
import { setupPermissionDirectives } from '@/shared/session/directive'
import { setupGlobalTooltip } from './plugins/tooltip'
import { getCurrentTheme, applyTheme } from '@/shared/site/theme'
import { DictSelect, DictTag } from '@/platform/iam'

import { useSiteStore } from '@/shared/site/site.store'

/**
 * 应用组合根：创建 Vue/Pinia、注册插件与全局组件、装配 HTTP 回调与回收站 SPI，
 * 加载站点公开配置后挂载应用。
 */
export function bootstrapApp(): void {
  const app = createApp(App)
  const pinia = createPinia()

  // 注册 Pinia
  app.use(pinia)

  // 装配 HTTP 运行时回调：HTTP 层不直接依赖路由与 store，
  // 401 时由组合根统一清理会话并跳转登录页（斩断 http ↔ router ↔ userStore 循环）。
  configureHttp({
    isLoggedIn: () => !!useUserStore().isLoggedIn,
    onUnauthorized: () => {
      try {
        useUserStore().logout()
      } catch {
        /* store 可能尚未初始化 */
      }
      if (router.currentRoute.value.path !== '/login') {
        void router.push('/login')
      }
    },
    onRiskChallenge: () => requestRiskChallenge(),
  })

  // 注册路由
  app.use(router)

  // 汇总各业务模块的回收站资源贡献（SPI 注册表，回收中心只消费注册表）
  setupRecycleContributors()

  // 注册 Element Plus，并覆盖业务模板 <el-tooltip> 的默认行为（1s 延迟 + 点击/失焦立即收起）
  app.use(ElementPlus)
  setupGlobalTooltip(app)

  // 注册 VueParticles 插件
  app.use(VueParticles, {
    init: async (engine) => {
      await loadSlim(engine)
    },
  })

  // 注册所有图标
  for (const [key, component] of Object.entries(ElementPlusIconsVue)) {
    app.component(key, component)
  }

  // 注册权限控制指令
  setupPermissionDirectives(app)

  // 字典组件（业务表单与列表统一使用）
  app.component('DictSelect', DictSelect)
  app.component('DictTag', DictTag)

  // 初始化主题（含亮/暗双模式）
  const currentTheme = getCurrentTheme()
  applyTheme(currentTheme)

  void (async () => {
    const siteStore = useSiteStore()
    await siteStore.loadConfig()
    if (siteStore.disableDevtool) {
      const mod = await import('disable-devtool')
      mod.default()
    }
    app.mount('#app')
  })()
}
