import type { AppModule } from '@/shared/contracts/module'
import { ROUTES } from '@/shared/contracts/routes'

export default {
  name: 'config',
  quickEntries: [
    {
      key: 'config',
      group: 'system',
      order: 12,
      name: '系统配置',
      desc: '登录与会话',
      permission: 'system:config:list',
      icon: 'setting-o',
      theme: 'config',
      path: ROUTES.CONFIG.SETTINGS,
    },
    {
      key: 'login-log',
      group: 'audit',
      order: 31,
      name: '登录日志',
      desc: '登录审计',
      permission: 'system:loginLog:list',
      icon: 'contact-o',
      theme: 'log',
      path: ROUTES.CONFIG.LOGIN_LOG_LIST,
    },
  ],
} satisfies AppModule
