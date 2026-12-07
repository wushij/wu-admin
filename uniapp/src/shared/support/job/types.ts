/** 子域领域类型（从上帝类型文件拆解） */

export interface SysJob {
  id?: number
  jobName: string
  jobGroup?: string
  invokeTarget: string
  cronExpression: string
  misfirePolicy?: number
  concurrent?: number
  status?: number
  remark?: string
  createTime?: string
  nextFireTime?: string
  cronHint?: string
}

export interface SysJobLog {
  id: number
  jobName?: string
  jobGroup?: string
  jobMessage?: string
  status?: number
  exceptionInfo?: string
  startTime?: string
  stopTime?: string
  durationMs?: number
}

export interface JobOverview {
  totalJobs?: number
  runningJobs?: number
  pausedJobs?: number
  totalCount?: number
  successCount?: number
  failCount?: number
  successRate?: number
}

export interface JobPageQuery {
  pageNo?: number
  pageSize?: number
  jobName?: string
  jobGroup?: string
  status?: number | null
}
