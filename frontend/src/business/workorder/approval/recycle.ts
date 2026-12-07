import { Checked } from '@element-plus/icons-vue'
import type { RecycleContributor } from '@/shared/contracts/recycle'
import { getApprovalRecyclePage, restoreApproval, deleteApprovalPermanent } from './api'

/** approval 子域的回收站资源贡献 */
export const approvalRecycleContributors: RecycleContributor[] = [
  {
    key: 'approval',
    label: '审批',
    icon: Checked,
    accent: 'approval',
    permission: 'system:approval:list',
    deletePermission: 'system:approval:delete',
    columns: [
      { prop: 'formNo', label: '单号', width: 190 },
      { prop: 'title', label: '标题', minWidth: 160 },
      { prop: 'formType', label: '类型', width: 110, dictType: 'sys_approval_form_type', tag: true },
      { prop: 'updateTime', label: '删除时间', width: 180 },
    ],
    searchFields: [{ key: 'title', label: '标题', placeholder: '请输入审批标题' }],
    fetchPage: (p) => getApprovalRecyclePage(p as never) as unknown as Promise<never>,
    restore: restoreApproval,
    deletePermanent: deleteApprovalPermanent,
  },
]
