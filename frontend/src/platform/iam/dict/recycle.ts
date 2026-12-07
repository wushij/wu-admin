import { Collection, List } from '@element-plus/icons-vue'
import type { RecycleContributor } from '@/shared/contracts/recycle'
import {
  getRecycleDictTypePage,
  restoreDictType,
  deleteDictTypePermanent,
  getRecycleDictDataPage,
  restoreDictData,
  deleteDictDataPermanent,
} from './api'

/** dict 子域的回收站资源贡献（字典类型 / 字典数据） */
export const dictRecycleContributors: RecycleContributor[] = [
  {
    key: 'dict',
    label: '字典类型',
    icon: Collection,
    accent: 'dict',
    permission: 'system:dict:list',
    deletePermission: 'system:dict:delete',
    hint: '恢复字典类型不会还原已级联删除的字典数据，需重新维护数据项。',
    columns: [
      { prop: 'id', label: 'ID', width: 70 },
      { prop: 'dictName', label: '字典名称', minWidth: 140 },
      { prop: 'dictType', label: '字典类型', width: 160 },
      { prop: 'updateTime', label: '删除时间', width: 180 },
    ],
    searchFields: [
      { key: 'dictName', label: '名称', placeholder: '字典名称' },
      { key: 'dictType', label: '类型', placeholder: '字典类型编码' },
    ],
    fetchPage: (p) => getRecycleDictTypePage(p as never) as unknown as Promise<never>,
    restore: restoreDictType,
    deletePermanent: deleteDictTypePermanent,
  },
  {
    key: 'dictData',
    label: '字典数据',
    icon: List,
    accent: 'dictData',
    permission: 'system:dict:list',
    deletePermission: 'system:dict:delete',
    hint: '恢复后字典缓存会自动刷新；若所属字典类型已删除，请先恢复字典类型。',
    columns: [
      { prop: 'id', label: 'ID', width: 70 },
      { prop: 'dictType', label: '字典类型', width: 160 },
      { prop: 'dictLabel', label: '标签', minWidth: 120 },
      { prop: 'dictValue', label: '键值', width: 120 },
      { prop: 'updateTime', label: '删除时间', width: 180 },
    ],
    searchFields: [
      { key: 'dictType', label: '类型', placeholder: '字典类型编码' },
      { key: 'dictLabel', label: '标签', placeholder: '字典标签' },
    ],
    fetchPage: (p) => getRecycleDictDataPage(p as never) as unknown as Promise<never>,
    restore: restoreDictData,
    deletePermanent: deleteDictDataPermanent,
  },
]
