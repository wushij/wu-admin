import type { AppModule } from '@/shared/contracts/module'
import { messagingRoutes } from './routes'
import { messagingRecycleContributors } from './recycle'

/** messaging 模块自注册描述（chat / announce / notice 三个子域） */
const messagingModule = {
  name: 'messaging',
  routes: messagingRoutes,
  recycleContributors: messagingRecycleContributors,
} satisfies AppModule

export default messagingModule
