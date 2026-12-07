import type { RouteRecordRaw } from 'vue-router'

/** chat 子域业务路由（企业 IM） */
export const chatRoutes: RouteRecordRaw[] = [
  {
    path: 'message/chat',
    name: 'MessageChat',
    component: () => import('./pages/index.vue'),
    meta: {
      title: '企业IM',
      icon: 'ChatDotRound',
      permission: 'system:chat:list',
      // 撑满型页面：主内容区高度受限，由页面内部自行滚动
      fillHeight: true,
      // IM 页会占用右下角输入区，隐藏 AI 悬浮入口避免遮挡
      hideAiAssistant: true,
    },
  },
]
