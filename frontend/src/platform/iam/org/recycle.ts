import { OfficeBuilding, Briefcase } from '@element-plus/icons-vue'
import type { RecycleContributor } from '@/shared/contracts/recycle'
import { getRecycleDeptPage, restoreDept, deleteDeptPermanent } from './api/dept'
import { getRecyclePostPage, restorePost, deletePostPermanent } from './api/post'

/** org 子域的回收站资源贡献（部门 / 岗位） */
export const orgRecycleContributors: RecycleContributor[] = [
  {
    key: 'dept',
    label: '部门',
    icon: OfficeBuilding,
    accent: 'dept',
    permission: 'system:dept:list',
    deletePermission: 'system:dept:delete',
    columns: [
      { prop: 'id', label: 'ID', width: 70 },
      { prop: 'name', label: '部门名称', minWidth: 160 },
      { prop: 'leaderName', label: '负责人', width: 120 },
      { prop: 'updateTime', label: '删除时间', width: 180 },
    ],
    searchFields: [{ key: 'name', label: '部门名', placeholder: '请输入部门名称' }],
    fetchPage: (p) => getRecycleDeptPage(p as never) as unknown as Promise<never>,
    restore: restoreDept,
    deletePermanent: deleteDeptPermanent,
  },
  {
    key: 'post',
    label: '岗位',
    icon: Briefcase,
    accent: 'post',
    // 岗位无独立 list 菜单，与组织管理一致用 query（后端 hasRead 亦将 list 映射到 query）
    permission: 'system:post:query',
    deletePermission: 'system:post:delete',
    columns: [
      { prop: 'id', label: 'ID', width: 70 },
      { prop: 'postName', label: '岗位名称', minWidth: 140 },
      { prop: 'postCode', label: '岗位编码', width: 140 },
      { prop: 'updateTime', label: '删除时间', width: 180 },
    ],
    searchFields: [{ key: 'postName', label: '岗位名', placeholder: '请输入岗位名称' }],
    fetchPage: (p) => getRecyclePostPage(p as never) as unknown as Promise<never>,
    restore: restorePost,
    deletePermanent: deletePostPermanent,
  },
]
