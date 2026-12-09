<template>
  <div>
    <div class="table-filter-bar">
      <el-form :model="queryParams" inline class="inline-filter-form">
        <el-form-item label="主体 / IP">
          <el-input v-model="queryParams.ipaddr" placeholder="IP / 用户名 / user:ID" clearable style="width: 156px" />
        </el-form-item>
        <el-form-item label="事件类型">
          <el-select v-model="queryParams.eventType" placeholder="全部类型" clearable style="width: 136px">
            <el-option label="自动化爬虫 UA" value="UA_BLOCK" />
            <el-option label="重放攻击 (Nonce)" value="ANTI_REPLAY" />
            <el-option label="数字签名篡改" value="SIGN_FAIL" />
            <el-option label="密文篡改拦截" value="CRYPTO_TAMPER" />
            <el-option label="明文降级拦截" value="CRYPTO_DOWNGRADE" />
            <el-option label="CSRF 跨站拦截" value="CSRF_BLOCK" />
            <el-option label="触发限流拦截" value="RATE_LIMIT" />
            <el-option label="404 路径扫描" value="PATH_SCAN" />
            <el-option label="时间戳过期" value="TIMESTAMP_INVALID" />
            <el-option label="超大请求体" value="BODY_TOO_LARGE" />
            <el-option label="风控自动封禁" value="RISK_BLOCK" />
            <el-option label="蜜罐诱捕触发" value="HONEYPOT" />
            <el-option label="登录失败" value="LOGIN_FAIL" />
            <el-option label="验证码失败" value="CAPTCHA_FAIL" />
            <el-option label="滑块连续失败" value="CAPTCHA_ABUSE" />
            <el-option label="验证码爆破" value="CODE_BRUTE_FORCE" />
            <el-option label="越权探测" value="PERMISSION_DENIED" />
            <el-option label="翻页遍历" value="PAGE_SCAN" />
            <el-option label="批量导出" value="BULK_EXPORT" />
            <el-option label="风控挑战" value="RISK_CHALLENGE" />
            <el-option label="手动封禁主体" value="MANUAL_BLOCK" />
            <el-option label="手动解除封禁" value="MANUAL_UNBLOCK" />
          </el-select>
        </el-form-item>
        <el-form-item label="处置动作">
          <el-select v-model="queryParams.action" placeholder="全部动作" clearable style="width: 120px">
            <el-option label="已拦截 (阻断)" value="BLOCKED" />
            <el-option label="触发封禁" value="FORBIDDEN" />
            <el-option label="安全告警" value="WARNING" />
            <el-option label="要求验证" value="CHALLENGE" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="$emit('query')">搜索</el-button>
          <el-button :icon="Refresh" @click="$emit('reset')">重置</el-button>
          <el-button
            type="danger"
            plain
            :icon="Delete"
            v-permission="'system:security:clear'"
            @click="$emit('clearAll')"
          >
            清空事件
          </el-button>
          <el-button :icon="RefreshRight" @click="$emit('reload')">刷新</el-button>
        </el-form-item>
      </el-form>
    </div>

    <el-table
      v-if="eventList.length || loading"
      :data="eventList"
      v-loading="loading"
      border
      stripe
      class="security-table"
    >
      <el-table-column prop="id" label="ID" width="54" align="center" />
      <el-table-column label="风险主体 / IP" width="144" align="center">
        <template #default="{ row }">
          <div class="event-principal-cell">
            <div class="event-principal-main">
              <el-tag
                :type="principalLabel(row).isUser ? 'primary' : 'info'"
                size="small"
                effect="plain"
                class="event-principal-tag"
              >
                {{ principalLabel(row).isUser ? '账号' : 'IP' }}
              </el-tag>
              <el-link
                type="primary"
                underline="never"
                class="motion-tabular"
                :title="principalLabel(row).label"
                @click="$emit('filterByIp', row.principal || row.ipaddr)"
              >
                {{ principalLabel(row).label }}
              </el-link>
            </div>
            <div
              v-if="principalLabel(row).subIp"
              class="event-principal-sub motion-tabular"
            >
              {{ principalLabel(row).subIp }}
            </div>
          </div>
        </template>
      </el-table-column>
      <el-table-column prop="eventType" label="事件类型" width="118" align="center">
        <template #default="{ row }">
          <el-tag :type="getEventTypeTagType(row.eventType)" effect="light" size="small" class="event-type-tag">
            {{ formatEventTypeName(row.eventType) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="reason" label="触发规则与原因" min-width="115" show-overflow-tooltip />
      <el-table-column label="请求端点" min-width="115" show-overflow-tooltip>
        <template #default="{ row }">
          <span class="method-badge">{{ row.requestMethod }}</span>
          <span class="uri-text">{{ row.requestUri }}</span>
        </template>
      </el-table-column>
      <el-table-column label="风险分值" width="98" align="center">
        <template #default="{ row }">
          <span class="risk-delta motion-tabular">+{{ row.riskDelta }}</span>
          <span class="risk-total motion-tabular">({{ row.totalRiskScore }}分)</span>
        </template>
      </el-table-column>
      <el-table-column prop="action" label="处置结果" width="104" align="center">
        <template #default="{ row }">
          <el-tag :type="getActionTagType(row.action)" size="small">
            {{ formatAction(row.action) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="拦截时间" width="156" align="center">
        <template #default="{ row }">
          <span class="event-time-text motion-tabular">{{ formatEventTime(row.createTime) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="156" fixed="right" align="center">
        <template #default="{ row }">
          <div class="action-buttons">
            <el-button type="primary" plain size="small" @click="$emit('detail', row)">详情</el-button>
            <el-button
              type="danger"
              plain
              size="small"
              v-permission="'system:security:block'"
              @click="$emit('blockIp', row.principal || row.ipaddr)"
            >
              拉黑
            </el-button>
            <el-button
              type="danger"
              plain
              size="small"
              v-permission="'system:security:delete'"
              @click="$emit('deleteEvent', row)"
            >
              删除
            </el-button>
          </div>
        </template>
      </el-table-column>
    </el-table>

    <EmptyState v-else title="暂无安全拦截事件" description="系统当前运行平稳，未检测到异常拦截事件" />

    <el-pagination
      v-if="total > 0"
      v-model:current-page="queryParams.pageNo"
      v-model:page-size="queryParams.pageSize"
      :total="total"
      :page-sizes="[10, 20, 50, 100]"
      layout="total, sizes, prev, pager, next, jumper"
      class="table-pagination"
      @size-change="$emit('reload')"
      @current-change="$emit('reload')"
    />
  </div>
</template>

<script setup lang="ts">
import { Search, Refresh, RefreshRight, Delete } from '@element-plus/icons-vue'
import EmptyState from '@/shared/ui/primitives/EmptyState.vue'
import type { SecurityEventPageQuery, SecurityEventVO } from '@/platform/security/api'
import {
  formatEventTypeName,
  getEventTypeTagType,
  formatAction,
  getActionTagType,
  formatEventPrincipalLabel,
} from '../utils/securityLogFormatters'

const queryParams = defineModel<SecurityEventPageQuery>('queryParams', { required: true })

defineProps<{
  eventList: SecurityEventVO[]
  loading: boolean
  total: number
}>()

defineEmits<{
  query: []
  reset: []
  reload: []
  clearAll: []
  filterByIp: [ip: string]
  detail: [row: SecurityEventVO]
  blockIp: [ip: string]
  deleteEvent: [row: SecurityEventVO]
}>()

function formatEventTime(time?: string): string {
  return time ? time.replace('T', ' ') : '-'
}

/** 事件主体展示：账号主体优先显示后端回填的用户名，缺失时回退到账号 ID */
function principalLabel(row: SecurityEventVO) {
  return formatEventPrincipalLabel(row.principal, row.ipaddr, row.username, row.nickname)
}
</script>

<style scoped>
.table-filter-bar {
  background: var(--color-bg-subtle);
  border: 1px solid var(--color-border-subtle);
  border-radius: var(--radius-md);
  padding: var(--space-3) var(--space-4);
  margin-bottom: var(--space-4);
}

.inline-filter-form.el-form--inline {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-2) var(--space-3);
}

.inline-filter-form.el-form--inline .el-form-item {
  margin-right: 0;
  margin-bottom: 0;
}

.method-badge {
  display: inline-block;
  padding: 2px 8px;
  font-size: 11px;
  font-weight: 700;
  border-radius: var(--radius-pill);
  background: var(--color-bg-muted);
  color: var(--color-text-secondary);
  margin-right: 6px;
}

.uri-text {
  font-family: var(--font-mono);
  font-size: 12px;
}

.risk-delta {
  font-weight: 700;
  color: var(--color-danger);
  margin-right: 4px;
}

.risk-total {
  font-size: 12px;
  color: var(--color-text-secondary);
}

.event-principal-cell {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
}

.event-principal-main {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.event-principal-tag {
  padding: 0 5px;
  height: 18px;
  line-height: 16px;
}

.event-principal-sub {
  font-size: 11px;
  color: var(--color-text-muted);
}

.event-time-text {
  font-size: 12px;
  white-space: nowrap;
  color: var(--color-text-secondary);
}

.action-buttons {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-wrap: nowrap;
  white-space: nowrap;
  gap: 4px;
}

/* 操作列紧凑胶囊按钮：收窄内边距，保证三枚按钮同行不换行 */
.action-buttons :deep(.el-button) {
  margin-left: 0;
  padding: 0 8px;
  height: 24px;
  font-size: 11px;
}

/* 事件类型标签字号收紧，避免长文案在列内拥挤 */
.event-type-tag {
  --el-tag-font-size: 11px;
}
</style>
