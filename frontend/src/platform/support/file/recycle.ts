import { Folder } from '@element-plus/icons-vue'
import type { RecycleContributor } from '@/shared/contracts/recycle'
import { getRecycleFilePage, restoreFile, deleteFilePermanent } from './api'

/** file 子域的回收站资源贡献 */
export const fileRecycleContributors: RecycleContributor[] = [
  {
    key: 'file',
    label: '文件',
    icon: Folder,
    accent: 'file',
    permission: 'sys:file:list',
    deletePermission: 'sys:file:delete',
    hint: '删除后文件仍保留在磁盘；恢复前会校验磁盘文件是否存在。超过 30 天未处理的回收文件可由定时任务自动清盘。',
    columns: [
      { prop: 'id', label: 'ID', width: 70 },
      { prop: 'originalName', label: '文件名', minWidth: 180 },
      { prop: 'fileSuffix', label: '后缀', width: 80 },
      { prop: 'fileSize', label: '大小(B)', width: 100 },
      { prop: 'updateTime', label: '删除时间', width: 180 },
    ],
    searchFields: [{ key: 'originalName', label: '文件名', placeholder: '请输入文件名' }],
    fetchPage: (p) => getRecycleFilePage(p as never) as unknown as Promise<never>,
    restore: restoreFile,
    deletePermanent: deleteFilePermanent,
  },
]
