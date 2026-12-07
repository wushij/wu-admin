import type { RecycleContributor } from '@/shared/contracts/recycle'
import { announceRecycleContributors } from './announce/recycle'

/** messaging 模块回收站贡献聚合 */
export const messagingRecycleContributors: RecycleContributor[] = [...announceRecycleContributors]
