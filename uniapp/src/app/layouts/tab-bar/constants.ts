import { ROUTES } from '@/shared/contracts/routes'
import type { IconName } from '@/shared/ui/icons/iconfont'

export interface TabBarItem {
  pagePath: string
  text: string
  icon: IconName
  iconActive: IconName
}

export const TAB_BAR_ITEMS: TabBarItem[] = [
  {
    pagePath: ROUTES.TABS.HOME,
    text: '首页',
    icon: 'home-o',
    iconActive: 'home',
  },
  {
    pagePath: ROUTES.TABS.WORK,
    text: '工作台',
    icon: 'apps-o',
    iconActive: 'apps-o',
  },
  {
    pagePath: ROUTES.TABS.MESSAGE,
    text: '消息',
    icon: 'chat-o',
    iconActive: 'chat',
  },
  {
    pagePath: ROUTES.TABS.MINE,
    text: '我的',
    icon: 'user-o',
    iconActive: 'user',
  },
]
