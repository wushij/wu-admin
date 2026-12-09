import type { App as VueApp } from 'vue'
import pinia from '../plugins/pinia'
import { installGlobalErrorHandler } from '../plugins/global-error-handler'
import { configureHttp } from '@/shared/http/client'
import { useUserStore } from '@/shared/session/user.store'
import { ROUTES } from '@/shared/contracts/routes'
import { registerAllModules } from './registry'
import { registerSessionServiceEvents } from './session-services'
import { requestRiskChallenge } from '../risk-challenge'

/**
 * 组合根装配（由 main.ts 传入已创建的 SSR App 实例）：
 * - Pinia / 全局错误处理
 * - 请求层 401 回调（清理会话并回到登录页）
 * - 模块自注册（白名单 + 回收站 SPI）
 * - 登录成功事件 -> 启动会话服务
 */
export function bootstrapApp(app: VueApp) {
  app.use(pinia)
  installGlobalErrorHandler(app)

  configureHttp({
    onUnauthorized: () => {
      useUserStore().logout()
      uni.reLaunch({ url: ROUTES.AUTH.LOGIN })
    },
    onRiskChallenge: requestRiskChallenge,
  })

  registerAllModules()
  registerSessionServiceEvents()
}
