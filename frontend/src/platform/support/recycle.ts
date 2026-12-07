import type { RecycleContributor } from '@/shared/contracts/recycle'
import { jobRecycleContributors } from './job/recycle'
import { fileRecycleContributors } from './file/recycle'
import { genRecycleContributors } from './gen/recycle'

/**
 * support 模块回收站贡献聚合。
 *
 * <p>回收中心宿主自身不贡献资源；各业务子域在自身目录维护 recycle.ts。</p>
 */
export const supportRecycleContributors: RecycleContributor[] = [
  ...jobRecycleContributors,
  ...fileRecycleContributors,
  ...genRecycleContributors,
]
