<template>
  <div>
    <!-- 事件详情抽屉 -->
    <el-drawer v-model="detailVisible" title="安全拦截事件详情" size="520px">
      <div v-if="activeEvent" class="detail-container">
        <el-descriptions :column="1" border>
          <el-descriptions-item label="事件 ID">{{ activeEvent.id }}</el-descriptions-item>
          <el-descriptions-item label="事件类型">
            <el-tag :type="getEventTypeTagType(activeEvent.eventType)">
              {{ formatEventTypeName(activeEvent.eventType) }} ({{ activeEvent.eventType }})
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="风险主体">
            {{ eventPrincipalLabel(activeEvent).label }}
            <span
              v-if="eventPrincipalLabel(activeEvent).isUser"
              class="principal-raw motion-tabular"
            >（{{ activeEvent.principal }}）</span>
          </el-descriptions-item>
          <el-descriptions-item label="客户端 IP">{{ activeEvent.ipaddr }}</el-descriptions-item>
          <el-descriptions-item label="请求端点">
            {{ activeEvent.requestMethod }} {{ activeEvent.requestUri }}
          </el-descriptions-item>
          <el-descriptions-item label="风险分值">
            本次增量 +{{ activeEvent.riskDelta }}，当前总计 {{ activeEvent.totalRiskScore }} 分
          </el-descriptions-item>
          <el-descriptions-item label="处置动作">
            <el-tag :type="getActionTagType(activeEvent.action)" size="small">
              {{ formatAction(activeEvent.action) }} ({{ activeEvent.action }})
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="拦截时间">{{ formatDateTimeDisplay(activeEvent.createTime) }}</el-descriptions-item>
          <el-descriptions-item label="详细触发原因">
            <span class="reason-danger">{{ activeEvent.reason }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="完整 User-Agent">
            <div class="ua-block">{{ activeEvent.userAgent || '无 User-Agent 头' }}</div>
          </el-descriptions-item>
        </el-descriptions>
      </div>
    </el-drawer>

    <!-- 风险主体事件抽屉 -->
    <el-drawer
      v-model="subjectEventsVisible"
      :title="`风险主体事件 - ${formatPrincipalDisplayName(activeSubject)}`"
      size="600px"
    >
      <div v-loading="subjectEventsLoading">
        <el-descriptions v-if="activeSubject" :column="2" border size="small" class="subject-summary">
          <el-descriptions-item label="风险主体" :span="2">
            {{ formatPrincipalDisplayName(activeSubject) }}
          </el-descriptions-item>
          <el-descriptions-item label="风险分">{{ activeSubject.riskScore }}</el-descriptions-item>
          <el-descriptions-item label="等级">{{ activeSubject.riskLevelText }}</el-descriptions-item>
          <el-descriptions-item label="窗口内事件">{{ activeSubject.eventCount }} 次</el-descriptions-item>
          <el-descriptions-item label="封禁状态">
            {{ activeSubject.blocked ? `剩余 ${formatRemainingSeconds(activeSubject.remainingSeconds)}` : '正常' }}
          </el-descriptions-item>
        </el-descriptions>
        <template v-if="subjectEvents.length">
          <el-table
            :data="pagedSubjectEvents"
            border
            stripe
            size="small"
            max-height="420"
            class="subject-events-table"
          >
            <el-table-column prop="eventType" label="类型" width="114" align="center">
              <template #default="{ row }">
                <el-tag :type="getEventTypeTagType(row.eventType)" size="small" class="compact-event-tag">
                  {{ formatEventTypeName(row.eventType) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="riskDelta" label="加分" width="52" align="center">
              <template #default="{ row }">
                <span class="motion-tabular">+{{ row.riskDelta }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="totalRiskScore" label="累计" width="52" align="center">
              <template #default="{ row }">
                <span class="motion-tabular">{{ row.totalRiskScore }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="reason" label="原因" min-width="146" show-overflow-tooltip />
            <el-table-column prop="createTime" label="时间" width="146" align="center">
              <template #default="{ row }">
                <span class="motion-tabular event-time-nowrap">{{ formatDateTimeDisplay(row.createTime) }}</span>
              </template>
            </el-table-column>
          </el-table>
          <el-pagination
            v-if="subjectEvents.length > subjectEventsPageSize"
            v-model:current-page="subjectEventsPageNo"
            :page-size="subjectEventsPageSize"
            :total="subjectEvents.length"
            layout="total, prev, pager, next"
            small
            class="subject-events-pagination"
          />
        </template>
        <EmptyState v-else title="暂无主体事件" description="该主体最近没有安全事件记录" />
      </div>
    </el-drawer>

    <!-- 手动封禁对话框 -->
    <el-dialog v-model="blockDialogVisible" title="手动封禁风险主体" width="460px">
      <el-form :model="blockForm" label-width="100px">
        <el-form-item label="目标主体" required>
          <el-input v-model="blockForm.ip" placeholder="IP 地址、用户名或 user:ID（如 zhangsan）" />
        </el-form-item>
        <el-form-item label="封禁时长">
          <el-select v-model="blockForm.duration" placeholder="请选择封禁时长" style="width: 100%">
            <el-option label="1 小时" :value="3600" />
            <el-option label="6 小时" :value="21600" />
            <el-option label="24 小时 (1天)" :value="86400" />
            <el-option label="7 天" :value="604800" />
            <el-option label="30 天" :value="2592000" />
          </el-select>
        </el-form-item>
        <el-form-item label="封禁原因">
          <el-input v-model="blockForm.reason" placeholder="例如：恶意扫描 / 批量刷接口" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="blockDialogVisible = false">取消</el-button>
        <el-button type="danger" @click="$emit('confirmBlock')">确认封禁</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import EmptyState from '@/shared/ui/primitives/EmptyState.vue'
import { computed, ref, watch } from 'vue'
import type { RiskSubjectVO, SecurityEventVO } from '@/platform/security/api'
import {
  formatEventTypeName,
  getEventTypeTagType,
  formatAction,
  getActionTagType,
  formatRemainingSeconds,
  formatPrincipalDisplayName,
  formatEventPrincipalLabel,
  formatDateTimeDisplay,
} from '../utils/securityLogFormatters'

const detailVisible = defineModel<boolean>('detailVisible', { default: false })
const subjectEventsVisible = defineModel<boolean>('subjectEventsVisible', { default: false })
const blockDialogVisible = defineModel<boolean>('blockDialogVisible', { default: false })
const blockForm = defineModel<{ ip: string; duration: number; reason: string }>('blockForm', {
  required: true,
})

const props = defineProps<{
  activeEvent: SecurityEventVO | null
  activeSubject: RiskSubjectVO | null
  subjectEvents: SecurityEventVO[]
  subjectEventsLoading: boolean
}>()

defineEmits<{
  confirmBlock: []
}>()

/** 主体事件抽屉每页条数（接口最多返回 50 条，此处前端分页展示） */
const subjectEventsPageSize = 10
const subjectEventsPageNo = ref(1)

const pagedSubjectEvents = computed(() => {
  const start = (subjectEventsPageNo.value - 1) * subjectEventsPageSize
  return props.subjectEvents.slice(start, start + subjectEventsPageSize)
})

// 抽屉每次打开或切换主体时回到第一页
watch([() => props.subjectEvents, subjectEventsVisible], () => {
  subjectEventsPageNo.value = 1
})

/** 详情展示主体：账号主体显示用户名，缺失时回退账号 ID */
function eventPrincipalLabel(event: SecurityEventVO | null) {
  return formatEventPrincipalLabel(event?.principal, event?.ipaddr, event?.username, event?.nickname)
}
</script>

<style scoped>
.reason-danger {
  color: var(--color-danger);
  font-weight: 600;
}

.principal-raw {
  color: var(--color-text-secondary);
  font-size: 12px;
}

.ua-block {
  font-family: var(--font-mono);
  font-size: 12px;
  background: var(--color-bg-subtle);
  border: 1px solid var(--color-border-subtle);
  padding: var(--space-2) var(--space-3);
  border-radius: var(--radius-sm);
  word-break: break-all;
  white-space: pre-wrap;
  max-height: 150px;
  overflow-y: auto;
}

.subject-summary {
  margin-bottom: var(--space-3);
}

.subject-events-table {
  width: 100%;
  font-size: 12px;
}

.subject-events-table :deep(.el-table__cell) {
  padding: 6px 4px;
}

.subject-events-table :deep(.cell) {
  padding: 0 6px;
  font-size: 12px;
  line-height: 1.4;
}

.compact-event-tag {
  font-size: 11px;
  height: 22px;
  line-height: 20px;
  padding: 0 6px;
}

.event-time-nowrap {
  white-space: nowrap;
  font-size: 11.5px;
}

.subject-events-pagination {
  display: flex;
  justify-content: center;
  margin-top: var(--space-3);
}
</style>
