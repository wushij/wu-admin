import type { AppModule } from '@/shared/contracts/module'
import { supportRoutes } from './routes'
import { supportRecycleContributors } from './recycle'

/** support 模块自注册描述（file/recycle/operlog/monitor/job/gen/api-doc 七子域） */
const supportModule = {
  name: 'support',
  routes: supportRoutes,
  recycleContributors: supportRecycleContributors,
} satisfies AppModule

export default supportModule
