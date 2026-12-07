import { beforeEach, describe, expect, it } from 'vitest'
import { defineComponent } from 'vue'
import {
  getRecycleContributor,
  getRecycleContributors,
  registerRecycleContributors,
  resetRecycleContributors,
  type RecycleContributor,
  type RecycleTypeKey,
} from '@/shared/contracts/recycle'

const Icon = defineComponent({})

function createContributor(key: RecycleTypeKey, label: string = key): RecycleContributor {
  return {
    key,
    label,
    icon: Icon,
    accent: 'user',
    permission: `${key}:list`,
    deletePermission: `${key}:delete`,
    columns: [{ prop: 'id', label: 'ID' }],
    fetchPage: async () => ({ code: 200, data: { list: [], total: 0 } }),
    restore: async () => undefined,
    deletePermanent: async () => undefined,
  }
}

describe('回收站 RecycleContributor SPI 注册表', () => {
  beforeEach(() => {
    resetRecycleContributors()
  })

  it('注册后可按 key 读取，并按 key 排序', () => {
    registerRecycleContributors([createContributor('user'), createContributor('announce')])
    const all = getRecycleContributors()
    expect(all.map((item) => item.key)).toEqual(['announce', 'user'])
    expect(getRecycleContributor('user')?.label).toBe('user')
    expect(getRecycleContributor('not-exist')).toBeUndefined()
  })

  it('重复注册同一 key 时后者覆盖前者', () => {
    registerRecycleContributors([createContributor('file', '旧文件')])
    registerRecycleContributors([createContributor('file', '新文件')])
    expect(getRecycleContributors()).toHaveLength(1)
    expect(getRecycleContributor('file')?.label).toBe('新文件')
  })

  it('reset 后注册表为空（测试隔离）', () => {
    registerRecycleContributors([createContributor('job')])
    resetRecycleContributors()
    expect(getRecycleContributors()).toHaveLength(0)
  })
})
