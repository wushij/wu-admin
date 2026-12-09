import { Timer } from '@element-plus/icons-vue'
import type { RecycleContributor } from '@/shared/contracts/recycle'
import { getRecycleJobPage, restoreJob, deleteJobPermanent } from './api'

/** job 子域的回收站资源贡献（定时任务） */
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
]
