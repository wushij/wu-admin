/**
 * platform/messaging 公开 Facade。
 *
 * 跨模块仅允许经本文件引用（R1），禁止深导子域内部文件（R2）。
 * 消息数据层与状态已下沉 shared/messaging，供主包与各分包共享；
 * 全局通知组件属于 shared/ui 层，本文件仅做统一再导出。
 */
export { default as MessageNotification } from '@/shared/ui/feedback/MessageNotification.vue'
export { default as MessageListIcon } from '@/shared/ui/icons/MessageListIcon.vue'
export * from '@/shared/messaging'
