import type { AppModule } from '@/shared/contracts/module'
import { securityRoutes } from './routes'

/** security 模块自注册描述（单切片：风控事件与蜜罐日志） */
const securityModule = {
  name: 'security',
  routes: securityRoutes,
} satisfies AppModule

export default securityModule
