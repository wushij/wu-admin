/**
 * 强类型路由常量表（唯一路径来源）。
 *
 * 业务代码严禁手写任何裸 `pages/`、`pages-sub/` 路径字符串；
 * pages.json 与本表由 check-modules.mjs R8 双向校验。
 */
export const ROUTES = {
  TABS: {
    HOME: '/app/tabs/home/index',
    WORK: '/app/tabs/work/index',
    MESSAGE: '/app/tabs/message/index',
    MINE: '/app/tabs/mine/index',
  },
  AUTH: {
    LOGIN: '/platform/iam/auth/pages/login',
    FORGOT_PASSWORD: '/platform/iam/auth/pages/forgot-password',
    REGISTER: '/platform/iam/auth/pages/register',
  },
  IAM: {
    PROFILE: '/platform/iam/profile/pages/profile',
    PASSWORD: '/platform/iam/profile/pages/password',
    MOBILE_BIND: '/platform/iam/profile/pages/mobile-bind',
    EMAIL_BIND: '/platform/iam/profile/pages/email-bind',
    LOGIN_LOGS: '/platform/iam/profile/pages/login-logs',
    ACCOUNT: '/platform/iam/profile/pages/account',
    ABOUT: '/platform/iam/profile/pages/about',
    USER_LIST: '/platform/iam/user/pages/index',
    USER_DETAIL: '/platform/iam/user/pages/detail',
    USER_EDIT: '/platform/iam/user/pages/edit',
    USER_SELECT: '/platform/iam/user/pages/select',
    ORG_LIST: '/platform/iam/org/pages/index',
    ORG_EDIT: '/platform/iam/org/pages/edit',
    ORG_TREE_SELECT: '/platform/iam/org/pages/tree-select',
    ROLE_LIST: '/platform/iam/role/pages/index',
    ROLE_EDIT: '/platform/iam/role/pages/edit',
    ROLE_MENU_ASSIGN: '/platform/iam/role/pages/menu-assign',
    MENU_LIST: '/platform/iam/menu/pages/index',
    MENU_EDIT: '/platform/iam/menu/pages/edit',
    DICT_LIST: '/platform/iam/dict/pages/index',
    DICT_DATA_LIST: '/platform/iam/dict/pages/data-list',
    DICT_TYPE_FORM: '/platform/iam/dict/pages/type-form',
    DICT_DATA_FORM: '/platform/iam/dict/pages/data-form',
  },
  CONFIG: {
    SETTINGS: '/platform/config/settings/pages/index',
    SMS_LOGS: '/platform/config/settings/pages/sms-logs',
    EMAIL_LOGS: '/platform/config/settings/pages/email-logs',
    LOGIN_LOG_LIST: '/platform/config/login-log/pages/index',
    LOGIN_LOG_DETAIL: '/platform/config/login-log/pages/detail',
  },
  PAYMENT: {
    RECORDS: '/business/payment/pages/index',
  },
  SECURITY: {
    LIST: '/platform/security/pages/index',
  },
  MESSAGING: {
    CHAT_LIST: '/platform/messaging/chat/pages/index',
    CHAT_DETAIL: '/platform/messaging/chat/pages/detail',
    CHAT_GROUP_FORM: '/platform/messaging/chat/pages/group-form',
    CHAT_GROUP_DETAIL: '/platform/messaging/chat/pages/group-detail',
    ANNOUNCE_LIST: '/platform/messaging/announce/pages/index',
    ANNOUNCE_DETAIL: '/platform/messaging/announce/pages/detail',
    ANNOUNCE_ADMIN_LIST: '/platform/messaging/announce/pages/admin-index',
    ANNOUNCE_ADMIN_DETAIL: '/platform/messaging/announce/pages/admin-detail',
    ANNOUNCE_ADMIN_FORM: '/platform/messaging/announce/pages/admin-form',
    INBOX_LIST: '/platform/messaging/notice/pages/inbox-index',
    INBOX_DETAIL: '/platform/messaging/notice/pages/inbox-detail',
  },
  SUPPORT: {
    FILE_LIST: '/platform/support/file/pages/index',
    FILE_PREVIEW: '/platform/support/file/pages/preview',
    RECYCLE_LIST: '/platform/support/recycle/pages/index',
    RECYCLE_DETAIL: '/platform/support/recycle/pages/detail',
    OPER_LOG_LIST: '/platform/support/operlog/pages/index',
    OPER_LOG_DETAIL: '/platform/support/operlog/pages/detail',
    MONITOR_SERVER: '/platform/support/monitor/server/pages/index',
    MONITOR_CACHE: '/platform/support/monitor/cache/pages/index',
    MONITOR_CACHE_KEY: '/platform/support/monitor/cache/pages/key',
    MONITOR_ONLINE: '/platform/support/monitor/online/pages/index',
    MONITOR_ONLINE_DETAIL: '/platform/support/monitor/online/pages/detail',
    MONITOR_API_ACCESS: '/platform/support/monitor/api-access/pages/index',
    JOB_LIST: '/platform/support/job/pages/index',
    JOB_FORM: '/platform/support/job/pages/form',
  },
  ASSISTANT: {
    MODEL_LIST: '/platform/assistant/model/pages/index',
    MODEL_FORM: '/platform/assistant/model/pages/form',
    KNOWLEDGE_LIST: '/platform/assistant/knowledge/pages/index',
    KNOWLEDGE_FORM: '/platform/assistant/knowledge/pages/form',
    KNOWLEDGE_DETAIL: '/platform/assistant/knowledge/pages/detail',
  },
  WORKORDER: {
    TICKET_LIST: '/business/workorder/ticket/pages/index',
    TICKET_DETAIL: '/business/workorder/ticket/pages/detail',
    TICKET_CREATE: '/business/workorder/ticket/pages/create',
    APPROVAL_LIST: '/business/workorder/approval/pages/index',
    APPROVAL_DETAIL: '/business/workorder/approval/pages/detail',
    APPROVAL_CREATE: '/business/workorder/approval/pages/create',
  },
} as const

export interface RouteMeta {
  /** H5 浅栈返回时的默认父页（替代原 nav-history 硬编码 EXPLICIT_PARENT） */
  parent?: string
  /** H5 F5 刷新后是否需触发浅栈重建 */
  needsStackRebuild?: boolean
  isTab?: boolean
  isAuth?: boolean
  isPicker?: boolean
  /** 是否为新建/编辑表单页（离开时 redirect 到列表，避免 H5 历史栈残留） */
  isForm?: boolean
}

const tabMeta = (): RouteMeta => ({ isTab: true })
const authMeta = (): RouteMeta => ({ isAuth: true })
const pageMeta = (parent: string, extra: Partial<RouteMeta> = {}): RouteMeta => ({
  parent,
  needsStackRebuild: true,
  ...extra,
})

/** 供 nav-history / navigate-back / nav-from / launch-route / route-guard 统一消费 */
export const ROUTE_META: Record<string, RouteMeta> = {
  [ROUTES.TABS.HOME]: tabMeta(),
  [ROUTES.TABS.WORK]: tabMeta(),
  [ROUTES.TABS.MESSAGE]: tabMeta(),
  [ROUTES.TABS.MINE]: tabMeta(),

  [ROUTES.AUTH.LOGIN]: authMeta(),
  [ROUTES.AUTH.FORGOT_PASSWORD]: authMeta(),
  [ROUTES.AUTH.REGISTER]: authMeta(),

  [ROUTES.IAM.PROFILE]: pageMeta(ROUTES.TABS.MINE),
  [ROUTES.IAM.PASSWORD]: pageMeta(ROUTES.TABS.MINE),
  [ROUTES.IAM.MOBILE_BIND]: pageMeta(ROUTES.IAM.PROFILE),
  [ROUTES.IAM.EMAIL_BIND]: pageMeta(ROUTES.IAM.PROFILE),
  [ROUTES.IAM.LOGIN_LOGS]: pageMeta(ROUTES.TABS.MINE),
  [ROUTES.IAM.ACCOUNT]: pageMeta(ROUTES.TABS.MINE),
  [ROUTES.IAM.ABOUT]: pageMeta(ROUTES.TABS.MINE),
  [ROUTES.IAM.USER_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.IAM.USER_DETAIL]: pageMeta(ROUTES.IAM.USER_LIST),
  [ROUTES.IAM.USER_EDIT]: pageMeta(ROUTES.IAM.USER_LIST, { isForm: true }),
  [ROUTES.IAM.USER_SELECT]: pageMeta(ROUTES.TABS.WORK, { isPicker: true }),
  [ROUTES.IAM.ORG_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.IAM.ORG_EDIT]: pageMeta(ROUTES.IAM.ORG_LIST, { isForm: true }),
  [ROUTES.IAM.ORG_TREE_SELECT]: pageMeta(ROUTES.TABS.WORK, { isPicker: true }),
  [ROUTES.IAM.ROLE_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.IAM.ROLE_EDIT]: pageMeta(ROUTES.IAM.ROLE_LIST, { isForm: true }),
  [ROUTES.IAM.ROLE_MENU_ASSIGN]: pageMeta(ROUTES.IAM.ROLE_LIST),
  [ROUTES.IAM.MENU_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.IAM.MENU_EDIT]: pageMeta(ROUTES.IAM.MENU_LIST, { isForm: true }),
  [ROUTES.IAM.DICT_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.IAM.DICT_DATA_LIST]: pageMeta(ROUTES.IAM.DICT_LIST),
  [ROUTES.IAM.DICT_TYPE_FORM]: pageMeta(ROUTES.IAM.DICT_LIST, { isForm: true }),
  [ROUTES.IAM.DICT_DATA_FORM]: pageMeta(ROUTES.IAM.DICT_LIST, { isForm: true }),

  [ROUTES.CONFIG.SETTINGS]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.CONFIG.SMS_LOGS]: pageMeta(ROUTES.CONFIG.SETTINGS),
  [ROUTES.CONFIG.EMAIL_LOGS]: pageMeta(ROUTES.CONFIG.SETTINGS),
  [ROUTES.CONFIG.LOGIN_LOG_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.CONFIG.LOGIN_LOG_DETAIL]: pageMeta(ROUTES.CONFIG.LOGIN_LOG_LIST),

  [ROUTES.PAYMENT.RECORDS]: pageMeta(ROUTES.CONFIG.SETTINGS),

  [ROUTES.SECURITY.LIST]: pageMeta(ROUTES.TABS.WORK),

  [ROUTES.MESSAGING.CHAT_LIST]: pageMeta(ROUTES.TABS.MESSAGE),
  [ROUTES.MESSAGING.CHAT_DETAIL]: pageMeta(ROUTES.MESSAGING.CHAT_LIST),
  [ROUTES.MESSAGING.CHAT_GROUP_FORM]: pageMeta(ROUTES.MESSAGING.CHAT_LIST, { isForm: true }),
  [ROUTES.MESSAGING.CHAT_GROUP_DETAIL]: pageMeta(ROUTES.MESSAGING.CHAT_LIST),
  [ROUTES.MESSAGING.ANNOUNCE_LIST]: pageMeta(ROUTES.TABS.MESSAGE),
  [ROUTES.MESSAGING.ANNOUNCE_DETAIL]: pageMeta(ROUTES.MESSAGING.ANNOUNCE_LIST),
  [ROUTES.MESSAGING.ANNOUNCE_ADMIN_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.MESSAGING.ANNOUNCE_ADMIN_DETAIL]: pageMeta(ROUTES.MESSAGING.ANNOUNCE_ADMIN_LIST),
  [ROUTES.MESSAGING.ANNOUNCE_ADMIN_FORM]: pageMeta(ROUTES.MESSAGING.ANNOUNCE_ADMIN_LIST, { isForm: true }),
  [ROUTES.MESSAGING.INBOX_LIST]: pageMeta(ROUTES.TABS.MESSAGE),
  [ROUTES.MESSAGING.INBOX_DETAIL]: pageMeta(ROUTES.MESSAGING.INBOX_LIST),

  [ROUTES.SUPPORT.FILE_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.SUPPORT.FILE_PREVIEW]: pageMeta(ROUTES.SUPPORT.FILE_LIST),
  [ROUTES.SUPPORT.RECYCLE_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.SUPPORT.RECYCLE_DETAIL]: pageMeta(ROUTES.SUPPORT.RECYCLE_LIST),
  [ROUTES.SUPPORT.OPER_LOG_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.SUPPORT.OPER_LOG_DETAIL]: pageMeta(ROUTES.SUPPORT.OPER_LOG_LIST),
  [ROUTES.SUPPORT.MONITOR_SERVER]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.SUPPORT.MONITOR_CACHE]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.SUPPORT.MONITOR_CACHE_KEY]: pageMeta(ROUTES.SUPPORT.MONITOR_CACHE),
  [ROUTES.SUPPORT.MONITOR_ONLINE]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.SUPPORT.MONITOR_ONLINE_DETAIL]: pageMeta(ROUTES.SUPPORT.MONITOR_ONLINE),
  [ROUTES.SUPPORT.MONITOR_API_ACCESS]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.SUPPORT.JOB_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.SUPPORT.JOB_FORM]: pageMeta(ROUTES.SUPPORT.JOB_LIST, { isForm: true }),

  [ROUTES.ASSISTANT.MODEL_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.ASSISTANT.MODEL_FORM]: pageMeta(ROUTES.ASSISTANT.MODEL_LIST, { isForm: true }),
  [ROUTES.ASSISTANT.KNOWLEDGE_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.ASSISTANT.KNOWLEDGE_FORM]: pageMeta(ROUTES.ASSISTANT.KNOWLEDGE_LIST, { isForm: true }),
  [ROUTES.ASSISTANT.KNOWLEDGE_DETAIL]: pageMeta(ROUTES.ASSISTANT.KNOWLEDGE_LIST),

  [ROUTES.WORKORDER.TICKET_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.WORKORDER.TICKET_DETAIL]: pageMeta(ROUTES.WORKORDER.TICKET_LIST),
  [ROUTES.WORKORDER.TICKET_CREATE]: pageMeta(ROUTES.WORKORDER.TICKET_LIST, { isForm: true }),
  [ROUTES.WORKORDER.APPROVAL_LIST]: pageMeta(ROUTES.TABS.WORK),
  [ROUTES.WORKORDER.APPROVAL_DETAIL]: pageMeta(ROUTES.WORKORDER.APPROVAL_LIST),
  [ROUTES.WORKORDER.APPROVAL_CREATE]: pageMeta(ROUTES.WORKORDER.APPROVAL_LIST, { isForm: true }),
}

/** 判断路径是否命中某个路由元数据（自动补前导 /） */
export function getRouteMeta(path: string): RouteMeta | undefined {
  const normalized = path.startsWith('/') ? path : `/${path}`
  return ROUTE_META[normalized.split('?')[0]]
}
