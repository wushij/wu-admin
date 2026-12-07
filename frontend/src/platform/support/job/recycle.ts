import { Timer, List } from '@element-plus/icons-vue'
import type { RecycleContributor } from '@/shared/contracts/recycle'
import {
  getRecycleJobPage,
  restoreJob,
  deleteJobPermanent,
  getRecycleJobLogPage,
  restoreJobLog,
  deleteJobLogPermanent,
} from './api'

/** job 子域的回收站资源贡献（定时任务 / 调度日志） */
export const jobRecycleContributors: RecycleContributor[] = [
  {
    key: 'job',
    label: '定时任务',
    icon: Timer,
    accent: 'job',
    permission: 'monitor:job:delete',
    deletePermission: 'monitor:job:delete',
    hint: '恢复后将重新注册 Quartz 调度；暂停状态的任务会以暂停方式恢复。',
    columns: [
      { prop: 'id', label: 'ID', width: 70 },
      { prop: 'jobName', label: '任务名称', minWidth: 160 },
      { prop: 'jobGroup', label: '任务组', width: 110 },
      { prop: 'cronExpression', label: 'Cron', minWidth: 140 },
      { prop: 'updateTime', label: '删除时间', width: 180 },
    ],
    searchFields: [
      { key: 'jobName', label: '任务名', placeholder: '请输入任务名称' },
      { key: 'jobGroup', label: '任务组', placeholder: '如 SYSTEM' },
    ],
    fetchPage: (p) => getRecycleJobPage(p as never) as unknown as Promise<never>,
    restore: restoreJob,
    deletePermanent: deleteJobPermanent,
  },
  {
    key: 'jobLog',
    label: '调度日志',
    icon: List,
    accent: 'job',
    permission: 'monitor:job:delete',
    deletePermission: 'monitor:job:delete',
    hint: '清空调度日志后会进入此处，可恢复后在调度日志中重新查看。',
    columns: [
      { prop: 'id', label: 'ID', width: 70 },
      { prop: 'jobName', label: '任务名称', minWidth: 160 },
      { prop: 'jobGroup', label: '任务组', width: 110 },
      { prop: 'startTime', label: '开始时间', minWidth: 170 },
      { prop: 'updateTime', label: '删除时间', width: 180 },
    ],
    searchFields: [{ key: 'jobName', label: '任务名', placeholder: '请输入任务名称' }],
    fetchPage: (p) => getRecycleJobLogPage(p as never) as unknown as Promise<never>,
    restore: restoreJobLog,
    deletePermanent: deleteJobLogPermanent,
  },
]
