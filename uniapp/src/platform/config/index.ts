/**
 * platform/config 公开 Facade。
 *
 * 跨模块仅允许经本文件引用（R1），禁止深导子域内部文件（R2）。
 */
export { default as WelcomeHero } from './dashboard/components/WelcomeHero.vue'
export { default as DataCard } from './dashboard/components/DataCard.vue'
export { default as ApprovalPendingCard } from './dashboard/components/ApprovalPendingCard.vue'
export { default as DashboardTodoCard } from './dashboard/components/DashboardTodoCard.vue'
export { default as RecentLoginList } from './dashboard/components/RecentLoginList.vue'
export { default as HomeActionRow } from './dashboard/components/HomeActionRow.vue'
export { useDashboard } from './dashboard/composables/useDashboard'
export { mobileStatCards, statValue, type StatCardConfig } from './dashboard/constants/statCards'
export { getDashboardStats, type DashboardStats, type RecentLogin } from './dashboard/api'
