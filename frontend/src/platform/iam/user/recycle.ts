import { User } from '@element-plus/icons-vue'
import type { RecycleContributor } from '@/shared/contracts/recycle'
import { getRecycleUserPage, restoreUser, deleteUserPermanent } from './api'

/** user 子域的回收站资源贡献 */
export const userRecycleContributors: RecycleContributor[] = [
  {
    key: 'user',
    label: '用户',
    icon: User,
    accent: 'user',
    permission: 'system:user:list',
    deletePermission: 'system:user:delete',
    columns: [
      { prop: 'id', label: 'ID', width: 70 },
      { prop: 'username', label: '用户名', width: 120 },
      { prop: 'nickname', label: '昵称', width: 120 },
      { prop: 'mobile', label: '手机号', width: 130 },
      { prop: 'deptName', label: '部门', minWidth: 120 },
      { prop: 'updateTime', label: '删除时间', width: 180 },
    ],
    searchFields: [{ key: 'username', label: '用户名', placeholder: '请输入用户名' }],
    fetchPage: (p) => getRecycleUserPage(p as never) as unknown as Promise<never>,
    restore: restoreUser,
    deletePermanent: deleteUserPermanent,
  },
]
