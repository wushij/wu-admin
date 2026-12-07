import type { AppModule } from '@/shared/contracts/module'

/** 支付业务域：拥有独立分包页面（pages/index），当前由系统配置中心跳转进入，不单独向工作台注册快捷入口 */
export default {
  name: 'payment',
} satisfies AppModule
