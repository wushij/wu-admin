<template>
  <el-dialog
    v-model="visible"
    title="操作日志链锚"
    width="920px"
    destroy-on-close
    @open="handleOpen"
  >
    <div class="anchor-body">
      <InlineAlert
        type="info"
        compact
        title="链锚把一段日志区间的首尾哈希用 SM2 私钥签名后落库：哈希链只能发现篡改，链锚让「重算整条链」的行为也无法抵赖。"
      />

      <div class="anchor-toolbar">
        <el-button
          v-permission="'system:operLog:clear'"
          type="primary"
          :loading="sealing"
          @click="handleSeal"
        >
          立即封锚
        </el-button>
        <span class="anchor-hint">每日 01:00 自动封锚，01:30 自动巡检</span>
      </div>

      <el-alert
        v-if="verifyResult"
        :type="verifyResult.passed ? 'success' : 'error'"
        :title="verifyResult.message"
        show-icon
        class="anchor-result"
        @close="verifyResult = null"
      />

      <el-table
        v-loading="loading"
        :data="anchors"
        border
        stripe
        :header-cell-style="tableHeaderStyle"
      >
        <el-table-column label="链锚编号" min-width="150" align="center" header-align="center">
          <template #default="{ row }">
            <el-tooltip :content="row.anchorNo" placement="top">
              <span class="anchor-no">{{ shortAnchorNo(row.anchorNo) }}</span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="日志区间" min-width="140" align="center" header-align="center">
          <template #default="{ row }">#{{ row.startLogId }} ~ #{{ row.endLogId }}</template>
        </el-table-column>
        <el-table-column prop="logCount" label="条数" width="80" align="center" header-align="center" />
        <el-table-column label="类型" width="110" align="center" header-align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ anchorTypeLabel(row.anchorType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="SM2 版本" width="90" align="center" header-align="center">
          <template #default="{ row }">v{{ row.sm2KeyVersion }}</template>
        </el-table-column>
        <el-table-column prop="createTime" label="封存时间" width="170" align="center" header-align="center" />
        <el-table-column label="操作" width="100" fixed="right" align="center" header-align="center">
          <template #default="{ row }">
            <el-button
              type="primary"
              size="small"
              plain
              :loading="verifyingId === row.id"
              @click="handleVerify(row)"
            >
              验签
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <EmptyState
        v-if="!loading && anchors.length === 0"
        title="暂无链锚"
        description="点击「立即封锚」为当前日志生成第一条 SM2 链锚"
      />

      <el-pagination
        v-if="total > 0"
        v-model:current-page="query.pageNo"
        v-model:page-size="query.pageSize"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        class="table-pagination"
        @size-change="loadData"
        @current-change="loadData"
      />
    </div>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import EmptyState from '@/shared/ui/primitives/EmptyState.vue'
import InlineAlert from '@/shared/ui/primitives/InlineAlert.vue'
import {
  pageOperLogAnchor,
  sealOperLogAnchor,
  verifyOperLogAnchor,
  type AnchorVerifyResult,
  type OperLogAnchorVO,
} from '@/platform/support/operlog/api'

const props = defineProps<{ modelValue: boolean }>()
const emit = defineEmits<{ 'update:modelValue': [value: boolean] }>()

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})

const tableHeaderStyle = { textAlign: 'center' as const }

const loading = ref(false)
const sealing = ref(false)
const verifyingId = ref<number | null>(null)
const anchors = ref<OperLogAnchorVO[]>([])
const total = ref(0)
const verifyResult = ref<AnchorVerifyResult | null>(null)

const query = reactive({
  pageNo: 1,
  pageSize: 10,
})

const anchorTypeMap: Record<number, string> = {
  1: '例行巡检',
  2: '归档封存',
  3: '人工触发',
}

function anchorTypeLabel(type: number | undefined) {
  return type == null ? '例行巡检' : (anchorTypeMap[type] ?? '例行巡检')
}

function shortAnchorNo(anchorNo: string | undefined) {
  if (!anchorNo) return '—'
  return anchorNo.length > 14 ? `${anchorNo.slice(0, 14)}…` : anchorNo
}

async function loadData() {
  loading.value = true
  try {
    const res = await pageOperLogAnchor({ pageNo: query.pageNo, pageSize: query.pageSize })
    anchors.value = res.data?.list || []
    total.value = Number(res.data?.total) || 0
  } finally {
    loading.value = false
  }
}

function handleOpen() {
  query.pageNo = 1
  verifyResult.value = null
  loadData()
}

async function handleSeal() {
  sealing.value = true
  try {
    const res = await sealOperLogAnchor()
    if (res.data) {
      ElMessage.success(`已封存链锚：${res.data.logCount} 条日志`)
      query.pageNo = 1
      await loadData()
    } else {
      ElMessage.info('暂无新增日志，无需封锚')
    }
  } finally {
    sealing.value = false
  }
}

async function handleVerify(row: OperLogAnchorVO) {
  verifyingId.value = row.id
  verifyResult.value = null
  try {
    const res = await verifyOperLogAnchor(row.id)
    verifyResult.value = res.data || null
  } finally {
    verifyingId.value = null
  }
}
</script>

<style scoped lang="scss">
.anchor-body {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.anchor-toolbar {
  display: flex;
  align-items: center;
  gap: var(--space-3);
}

.anchor-hint {
  color: var(--color-text-secondary);
  font-size: 12px;
}

.anchor-result {
  margin: 0;
}

.anchor-no {
  font-family: var(--font-mono);
  font-size: 12px;
  color: var(--color-text-secondary);
}

.table-pagination {
  justify-content: flex-end;
}
</style>
