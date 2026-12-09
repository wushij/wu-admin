import type { RecycleContributor } from '@/shared/contracts/recycle'
import { getRecycleJobPage, restoreJob, deleteJobPermanent } from '@/shared/support/job/api'
import { getRecycleFilePage, restoreFile, deleteFilePermanent } from '@/shared/support/file/api'

export const supportRecycleContributors: RecycleContributor[] = [
  {
    key: 'job',
    label: '定时任务',
    theme: 'job',
    icon: 'clock-o',
    listPerm: 'monitor:job:delete',
    deletePerm: 'monitor:job:delete',
    titleField: 'jobName',
    subField: 'jobGroup',
    subFieldLabel: '任务组',
    searchFields: [{ key: 'jobName', label: '任务名', placeholder: '请输入任务名称' }],
    detailFields: [
      { prop: 'id', label: 'ID' },
      { prop: 'jobName', label: '任务名称' },
      { prop: 'jobGroup', label: '任务组' },
      { prop: 'cronExpression', label: 'Cron' },
      { prop: 'updateTime', label: '删除时间', format: 'datetime' },
    ],
    fetchPage: (p) => getRecycleJobPage(p as never) as never,
    restore: restoreJob,
    deletePermanent: deleteJobPermanent,
  },
  {
    key: 'file',
    label: '文件',
    theme: 'file-store',
    icon: 'coupon-o',
    listPerm: 'sys:file:list',
    deletePerm: 'sys:file:delete',
    titleField: 'originalName',
    subField: 'fileSuffix',
    subFieldLabel: '后缀',
    searchFields: [{ key: 'originalName', label: '文件名', placeholder: '请输入文件名' }],
    detailFields: [
      { prop: 'id', label: 'ID' },
      { prop: 'originalName', label: '文件名' },
      { prop: 'fileSuffix', label: '后缀' },
      { prop: 'fileSize', label: '大小(B)', format: 'bytes' },
      { prop: 'updateTime', label: '删除时间', format: 'datetime' },
    ],
    thumb: { type: 'file' },
    fetchPage: (p) => getRecycleFilePage(p as never) as never,
    restore: restoreFile,
    deletePermanent: deleteFilePermanent,
  },
]
