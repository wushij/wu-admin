import { ROUTES } from '@/shared/contracts/routes'
import type { IconName } from '@/shared/contracts/icon'

export interface MessageChannel {
  key: string
  title: string
  desc: string
  icon: IconName
  theme: string
  path: string
  permission?: string
  countKey: 'announceCount' | 'inboxCount' | 'chatCount'
}

/** Tab 顺序：公告 → 企业 IM → 业务消息 */
export const MESSAGE_CHANNELS: MessageChannel[] = [
  {
    key: 'announce',
    title: '系统公告',
    desc: '平台通知与维护公告',
    icon: 'bell',
    theme: 'notice',
    path: ROUTES.MESSAGING.ANNOUNCE_LIST,
    permission: 'system:announce:list',
    countKey: 'announceCount',
  },
  {
    key: 'chat',
    title: '企业 IM',
    desc: '私聊与群聊',
    icon: 'chat-o',
    theme: 'chat',
    path: ROUTES.MESSAGING.CHAT_LIST,
    permission: 'system:chat:list',
    countKey: 'chatCount',
  },
  {
    key: 'inbox',
    title: '站内信',
    desc: '业务提醒与审批消息',
    icon: 'notes-o',
    theme: 'inbox',
    path: ROUTES.MESSAGING.INBOX_LIST,
    countKey: 'inboxCount',
  },
]
