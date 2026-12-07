import type { RecycleContributor } from '@/shared/contracts/recycle'
import { ticketRecycleContributors } from './ticket/recycle'
import { approvalRecycleContributors } from './approval/recycle'

/** workorder 模块回收站贡献聚合 */
export const workorderRecycleContributors: RecycleContributor[] = [
  ...ticketRecycleContributors,
  ...approvalRecycleContributors,
]
