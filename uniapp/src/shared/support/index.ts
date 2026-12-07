/**
 * shared/support 公开出口。
 *
 * 定时任务与文件的数据访问层由主包（回收站注册）和多个分包共同使用，
 * UI 预览逻辑仍留在 support/file 分包内部。
 */
export * from './job/api'
export * from './job/types'
export * from './file/api'
export type { FilePageQuery } from './file/types'
