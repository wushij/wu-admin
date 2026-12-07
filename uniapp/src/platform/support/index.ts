/**
 * platform/support 公开 Facade。
 *
 * 跨模块仅允许经本文件引用（R1），禁止深导子域内部文件（R2）。
 * 文件/任务数据层已下沉 shared/support；
 * 监控后台轮询位于主包 monitor/shared，不进入分包；
 * 文件预览实现保留在 support/file 分包内部。
 */
export { isUserCancelError } from '@/shared/utils/uni-error'
export * from '@/shared/support'
export {
  startMonitorBackground,
  stopMonitorBackground,
  resetMonitorBackground,
  onMonitorAppShow,
  onMonitorAppHide,
  isMonitorAdmin,
} from './monitor/shared/composables/useMonitorBackground'
