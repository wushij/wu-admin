import type { AppModule } from '@/shared/contracts/module'
import { configRoutes } from './routes'

/** config 模块自注册描述（dashboard / settings / login-log 三个子域） */
const configModule = {
  name: 'config',
  routes: configRoutes,
} satisfies AppModule

export default configModule
