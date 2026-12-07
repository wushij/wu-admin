import type { AppModule } from '@/shared/contracts/module'
import { ROUTES } from '@/shared/contracts/routes'
import { messagingRecycleContributors } from './recycle'

export default {
  name: 'messaging',
  quickEntries: [
    {
      key: 'chat',
      group: 'messaging',
      order: 40,
      name: '企业 IM',
      desc: '私聊群聊',
      permission: 'system:chat:list',
      icon: 'chat-o',
      theme: 'chat',
      path: ROUTES.MESSAGING.CHAT_LIST,
    },
    {
      key: 'notice',
      group: 'messaging',
      order: 41,
      name: '通知管理',
      desc: '发布与推送',
      permission: 'system:announce:list',
      icon: 'bell',
      theme: 'notice',
      path: ROUTES.MESSAGING.ANNOUNCE_ADMIN_LIST,
    },
  ],
  recycleContributors: messagingRecycleContributors,
} satisfies AppModule
