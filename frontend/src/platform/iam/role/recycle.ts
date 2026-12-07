import { UserFilled } from '@element-plus/icons-vue'
import type { RecycleContributor } from '@/shared/contracts/recycle'
import { getRecycleRolePage, restoreRole, deleteRolePermanent } from './api'

/** role 子域的回收站资源贡献 */
export const roleRecycleContributors: RecycleContributor[] = [
  {
    key: 'role',
    label: '角色',
    icon: UserFilled,
    accent: 'role',
    permission: 'system:role:list',
    deletePermission: 'system:role:delete',
    columns: [
      { prop: 'id', label: 'ID', width: 70 },
      { prop: 'name', label: '角色名称', minWidth: 140 },
      { prop: 'code', label: '角色编码', width: 140 },
      { prop: 'updateTime', label: '删除时间', width: 180 },
    ],
    fetchPage: (p) => getRecycleRolePage(p as never) as unknown as Promise<never>,
    restore: restoreRole,
    deletePermanent: deleteRolePermanent,
  },
]
