import type { RecycleContributor } from '@/shared/contracts/recycle'
import { getRecycleAnnouncePage, restoreAnnounce, deleteAnnouncePermanent } from '@/shared/messaging/api/announce'

export const messagingRecycleContributors: RecycleContributor[] = [
  {
    key: 'announce',
    label: '系统通知',
    theme: 'notice',
    icon: 'bell',
    listPerm: 'system:announce:list',
    deletePerm: 'system:announce:delete',
    titleField: 'title',
    subField: 'createName',
    subFieldLabel: '创建人',
    searchFields: [{ key: 'title', label: '标题', placeholder: '请输入通知标题' }],
    detailFields: [
      { prop: 'id', label: 'ID' },
      { prop: 'title', label: '标题' },
      { prop: 'createName', label: '创建人' },
      { prop: 'status', label: '状态' },
      { prop: 'updateTime', label: '删除时间', format: 'datetime' },
    ],
    fetchPage: (p) => getRecycleAnnouncePage(p as never) as never,
    restore: restoreAnnounce,
    deletePermanent: deleteAnnouncePermanent,
  },
]
