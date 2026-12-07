import { SetUp } from '@element-plus/icons-vue'
import type { RecycleContributor } from '@/shared/contracts/recycle'
import { getRecycleGenPage, restoreGenTable, deleteGenTablePermanent } from './api'

/** gen 子域的回收站资源贡献 */
export const genRecycleContributors: RecycleContributor[] = [
  {
    key: 'gen',
    label: '代码生成',
    icon: SetUp,
    accent: 'gen',
    permission: 'tool:gen:list',
    deletePermission: 'tool:gen:remove',
    hint: '恢复后将还原表配置与字段元数据；若同名表已重新导入，需先删除或彻底清理后再恢复。',
    columns: [
      { prop: 'id', label: 'ID', width: 70 },
      { prop: 'tableName', label: '表名', minWidth: 160 },
      { prop: 'tableComment', label: '表描述', minWidth: 140 },
      { prop: 'className', label: '类名', width: 140 },
      { prop: 'updateTime', label: '删除时间', width: 180 },
    ],
    searchFields: [{ key: 'tableName', label: '表名', placeholder: '请输入表名' }],
    fetchPage: (p) => getRecycleGenPage(p as never) as unknown as Promise<never>,
    restore: restoreGenTable,
    deletePermanent: deleteGenTablePermanent,
  },
]
