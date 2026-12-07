import type { AppModule } from '@/shared/contracts/module'
import { assistantRoutes } from './routes'

/** assistant 模块自注册描述（chat / model / knowledge 三个子域） */
const assistantModule = {
  name: 'assistant',
  routes: assistantRoutes,
} satisfies AppModule

export default assistantModule
