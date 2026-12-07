import type { AppModule } from '@/shared/contracts/module'
import { ROUTES } from '@/shared/contracts/routes'

export default {
  name: 'security',
  quickEntries: [
    {
      key: 'security',
      group: 'audit',
      order: 32,
      name: '安全风控',
      desc: '拦截与封禁',
      permission: 'system:security:list',
      icon: 'shield-o',
      theme: 'log',
      path: ROUTES.SECURITY.LIST,
    },
  ],
} satisfies AppModule
