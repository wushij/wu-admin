import type { RecycleContributor } from '@/shared/contracts/recycle'
import { userRecycleContributors } from './user/recycle'
import { roleRecycleContributors } from './role/recycle'
import { menuRecycleContributors } from './menu/recycle'
import { orgRecycleContributors } from './org/recycle'
import { dictRecycleContributors } from './dict/recycle'

/**
 * iam 模块回收站贡献聚合。
 *
 * <p>各子域在自身目录维护 recycle.ts，本文件只做拼接，避免单文件随子域增多而膨胀。</p>
 */
export const iamRecycleContributors: RecycleContributor[] = [
  ...userRecycleContributors,
  ...roleRecycleContributors,
  ...menuRecycleContributors,
  ...orgRecycleContributors,
  ...dictRecycleContributors,
]
