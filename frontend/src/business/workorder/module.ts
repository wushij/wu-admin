import type { AppModule } from '@/shared/contracts/module'
import { workorderRoutes } from './routes'
import { workorderRecycleContributors } from './recycle'

/** workorder 模块自注册描述（ticket / approval 两个子域） */
const workorderModule = {
  name: 'workorder',
  routes: workorderRoutes,
  recycleContributors: workorderRecycleContributors,
} satisfies AppModule

export default workorderModule
