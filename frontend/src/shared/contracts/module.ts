import type { RouteRecordRaw } from 'vue-router'
import type { RecycleContributor } from './recycle'

/**
 * 前端业务模块自注册契约。
 *
 * <p>每个 {@code src/platform/<ctx>} 与 {@code src/business/<ctx>} 目录必须提供
 * {@code module.ts}，由 {@code app/router} 通过 {@code import.meta.glob} 自动聚合，
 * 新增模块无需修改任何全局文件。</p>
 */
export interface AppModule {
  /** 模块名，必须与所在目录名完全一致（如 'iam'、'workorder'） */
  name: string
  /** 挂在 Layout children 下的业务路由，path 不带前导 '/' */
  routes?: RouteRecordRaw[]
  /** 顶级无 Layout 全屏路由（如 iam 的 /login、/register），path 带前导 '/' */
  publicRoutes?: RouteRecordRaw[]
  /** 可选：向回收中心贡献本模块的软删资源项（SPI 反转依赖） */
  recycleContributors?: RecycleContributor[]
}
