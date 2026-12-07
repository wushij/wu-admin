import type { AppModule } from '@/shared/contracts/module'
import { iamPublicRoutes, iamRoutes } from './routes'
import { iamRecycleContributors } from './recycle'

/** iam 模块自注册描述（auth/profile/user/role/menu/org/dict 七子域） */
const iamModule = {
  name: 'iam',
  routes: iamRoutes,
  publicRoutes: iamPublicRoutes,
  recycleContributors: iamRecycleContributors,
} satisfies AppModule

export default iamModule
