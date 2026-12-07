import { describe, expect, it } from 'vitest'
import {
  buildDeptLabels,
  buildDeptNodeMaps,
  buildDeptPath,
  collectDeptAncestorIds,
  flattenDeptRows,
  pruneDeptSubtree,
} from '@/shared/iam/org/dept-tree'
import type { DeptVO } from '@/shared/iam/org/types'

const tree: DeptVO[] = [
  {
    id: 1,
    name: '总部',
    children: [
      { id: 2, name: '研发部', parentId: 1 },
      { id: 3, name: '运营部', parentId: 1, children: [{ id: 4, name: '内容组', parentId: 3 }] },
    ],
  },
]

describe('platform/iam/org/dept-tree', () => {
  it('构建父子映射与路径', () => {
    const { idToNode, idToParent } = buildDeptNodeMaps(tree)
    expect(idToNode.size).toBe(4)
    expect(buildDeptPath(4, idToNode, idToParent)).toBe('总部 / 运营部 / 内容组')
  })

  it('展开树按层级输出行', () => {
    const rows = flattenDeptRows(tree, new Set([1, 3]))
    expect(rows.map((r) => r.name)).toEqual(['总部', '研发部', '运营部', '内容组'])
    expect(rows.find((r) => r.name === '内容组')?.level).toBe(2)
  })

  it('仅展开指定节点时隐藏子级', () => {
    const rows = flattenDeptRows(tree, new Set([1]))
    expect(rows.map((r) => r.name)).toEqual(['总部', '研发部', '运营部'])
  })

  it('剪枝排除指定子树', () => {
    const pruned = pruneDeptSubtree(tree, 3)
    expect(pruned[0].children?.map((c) => c.name)).toEqual(['研发部'])
  })

  it('收集祖先链与标签', () => {
    const { idToNode, idToParent } = buildDeptNodeMaps(tree)
    expect(collectDeptAncestorIds(4, idToParent)).toEqual([3, 1])
    expect(buildDeptLabels([2, 4], idToNode)).toEqual(['研发部', '内容组'])
  })
})
