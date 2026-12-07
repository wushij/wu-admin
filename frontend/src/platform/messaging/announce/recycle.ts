import { Bell } from '@element-plus/icons-vue'
import type { RecycleContributor } from '@/shared/contracts/recycle'
import { getRecycleAnnouncePage, restoreAnnounce, deleteAnnouncePermanent } from './api'

/** announce 子域的回收站资源贡献 */
export const announceRecycleContributors: RecycleContributor[] = [
  {
    key: 'announce',
    label: '系统通知',
    icon: Bell,
    accent: 'announce',
    permission: 'system:announce:list',
    deletePermission: 'system:announce:delete',
    hint: '恢复后用户收件记录保留；已发布通知不会自动重新推送。',
    columns: [
      { prop: 'id', label: 'ID', width: 70 },
      { prop: 'title', label: '标题', minWidth: 180 },
      { prop: 'createName', label: '创建人', width: 110 },
      { prop: 'status', label: '状态', width: 90 },
      { prop: 'updateTime', label: '删除时间', width: 180 },
    ],
    searchFields: [{ key: 'title', label: '标题', placeholder: '请输入通知标题' }],
    fetchPage: (p) => getRecycleAnnouncePage(p as never) as unknown as Promise<never>,
    restore: restoreAnnounce,
    deletePermanent: deleteAnnouncePermanent,
  },
]
