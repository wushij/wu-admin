import { Menu as MenuIcon } from '@element-plus/icons-vue'
import type { RecycleContributor } from '@/shared/contracts/recycle'
import { getRecycleMenuPage, restoreMenu, deleteMenuPermanent } from './api'

/** menu 子域的回收站资源贡献 */
export const menuRecycleContributors: RecycleContributor[] = [
  {
    key: 'menu',
    label: '菜单',
    icon: MenuIcon,
    accent: 'menu',
    permission: 'system:menu:list',
    deletePermission: 'system:menu:delete',
    columns: [
      { prop: 'id', label: 'ID', width: 70 },
      { prop: 'name', label: '菜单名称', minWidth: 160 },
      { prop: 'path', label: '路由', width: 160 },
      { prop: 'permission', label: '权限标识', minWidth: 160 },
      { prop: 'updateTime', label: '删除时间', width: 180 },
    ],
    searchFields: [{ key: 'name', label: '菜单名', placeholder: '请输入菜单名称' }],
    fetchPage: (p) => getRecycleMenuPage(p as never) as unknown as Promise<never>,
    restore: restoreMenu,
    deletePermanent: deleteMenuPermanent,
  },
]
