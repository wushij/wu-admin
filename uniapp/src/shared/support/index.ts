/**
 * shared/support 公开出口。
 *
 * 定时任务与文件的数据访问层由主包（回收站注册）和多个分包共同使用，
 * UI 预览逻辑仍留在 support/file 分包内部。
 */
export {
  getJobOverview,
  getJobPage,
  getJobLogPage,
  createJob,
  updateJob,
  deleteJob,
  changeJobStatus,
  runJob,
  cleanJobLogs,
  getRecycleJobPage,
  restoreJob,
  deleteJobPermanent,
  getRecycleJobLogPage,
  restoreJobLog,
  deleteJobLogPermanent,
} from './job/api'
export * from './job/types'
export {
  getFileText,
  getFileGroupList,
  createFileGroup,
  updateFileGroup,
  deleteFileGroup,
  pageFileByGroup,
  uploadSysFile,
  deleteFile,
  deleteFileBatch,
  moveFiles,
  renameFile,
  getRecycleFilePage,
  restoreFile,
  deleteFilePermanent,
  type FileRecord,
  type FileGroupVO,
  type FileGroupListResult,
  type FileGroupSaveDTO,
} from './file/api'
export type { FilePageQuery } from './file/types'
