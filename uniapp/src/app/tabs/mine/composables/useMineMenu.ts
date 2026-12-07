import { computed } from 'vue'
import { ROUTES } from '@/shared/contracts/routes'
import { storeToRefs } from 'pinia'
import { MESSAGE_CHANNELS } from '@/platform/messaging'
import { usePermission } from '@/shared/session/permission/usePermission'
import { useMessageStore } from '@/platform/messaging'
import { getAppVersionName } from '@/shared/utils/app-version'
import type { IconName } from '@/shared/ui/icons/iconfont'

export type MineMenuTheme = 'indigo' | 'cyan' | 'violet' | 'slate' | 'amber' | 'emerald' | 'rose' | 'notice' | 'default'

export interface MineMenuItem {
  key: string
  icon: IconName
  label: string
  desc?: string
  path: string
  theme?: MineMenuTheme
  permission?: string
  badge?: number
}

export interface MineMenuGroup {
  key: string
  title: string
  items: MineMenuItem[]
}

export function useMineMenu() {
  const { hasPerm, filterByEnabledMenu } = usePermission()
  const messageStore = useMessageStore()
  const { inboxCount, announceCount, chatCount } = storeToRefs(messageStore)
  const versionName = getAppVersionName()

  const accountGroup = computed<MineMenuGroup>(() => ({
    key: 'account',
    title: '账号与安全',
    items: [
      {
        key: 'profile',
        icon: 'contact-o',
        label: '编辑资料',
        desc: '昵称、邮箱、头像',
        path: ROUTES.IAM.PROFILE,
        theme: 'indigo',
      },
      {
        key: 'password',
        icon: 'shield-o',
        label: '修改密码',
        desc: '密码与短信重置',
        path: ROUTES.IAM.PASSWORD,
        theme: 'violet',
      },
      {
        key: 'login-logs',
        icon: 'clock-o',
        label: '登录记录',
        desc: '最近登录活动',
        path: ROUTES.IAM.LOGIN_LOGS,
        theme: 'cyan',
      },
      {
        key: 'account',
        icon: 'manager-o',
        label: '账号概览',
        desc: '注册时间、最近登录 IP',
        path: ROUTES.IAM.ACCOUNT,
        theme: 'amber',
      },
      {
        key: 'about',
        icon: 'info-o',
        label: '关于应用',
        desc: `版本 ${versionName}`,
        path: ROUTES.IAM.ABOUT,
        theme: 'violet',
      },
    ],
  }))

  const messageGroup = computed<MineMenuGroup>(() => {
    const countMap = {
      inboxCount: inboxCount.value,
      announceCount: announceCount.value,
      chatCount: chatCount.value,
    }
    const items: MineMenuItem[] = filterByEnabledMenu(
      MESSAGE_CHANNELS.map((channel) => ({
        key: channel.key,
        icon: channel.icon,
        label: channel.title,
        desc: channel.desc,
        path: channel.path,
        permission: channel.permission,
        theme: (channel.theme === 'notice' || channel.theme === 'announce' ? 'rose' : channel.theme === 'chat' ? 'emerald' : 'amber') as MineMenuTheme,
        badge: countMap[channel.countKey] || 0,
      })),
    )
    return {
      key: 'message',
      title: '消息中心',
      items,
    }
  })

  const menuGroups = computed(() =>
    [accountGroup.value, messageGroup.value].filter((group) => group.items.length > 0),
  )

  return {
    menuGroups,
    hasPerm,
  }
}
