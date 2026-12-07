/**
 * messaging 模块公开出口（跨模块只允许导入本文件）。
 *
 * <p>仅导出显式具名的最小 Facade：通知组件、消息 store、站内信/公告下拉查询与类型。</p>
 */
export { default as MessageNotification } from './notice/components/MessageNotification.vue'
export { useMessageStore } from './notice/stores/message'
export type { InboxNoticeItem } from './notice/stores/message'
export { getMyNoticeList, readNotice, readAllNotice } from './notice/api'
export { getMyAnnounce, readAnnounce, readAllAnnounce } from './announce/api'
export type { NoticeVO } from './notice/api'
export type { AnnounceMyVO, AnnounceVO } from './types'
