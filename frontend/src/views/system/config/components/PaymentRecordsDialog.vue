<template>
  <el-dialog
    v-model="visible"
    title="支付与退款记录"
    width="1020px"
    :lock-scroll="false"
    @opened="$emit('opened')"
  >
    <div class="pay-records-toolbar">
      <el-input
        v-model="search.orderNo"
        placeholder="订单号"
        clearable
        style="width: 210px"
        @keyup.enter="$emit('search')"
      />
      <el-select v-model="search.payType" placeholder="支付渠道" clearable style="width: 128px">
        <el-option label="微信支付" value="wechat" />
        <el-option label="支付宝" value="alipay" />
      </el-select>
      <el-select v-model="search.status" placeholder="订单状态" clearable style="width: 132px">
        <el-option label="待支付" value="PENDING" />
        <el-option label="已支付" value="PAID" />
        <el-option label="退款中" value="REFUNDING" />
        <el-option label="部分退款" value="PARTIAL_REFUNDED" />
        <el-option label="已退款" value="REFUNDED" />
      </el-select>
      <el-button type="primary" @click="$emit('search')">搜索</el-button>
      <el-button @click="$emit('reset')">重置</el-button>
      <div style="flex: 1" />
      <el-button plain @click="$emit('refresh')">
        <el-icon><Refresh /></el-icon>
        <span>刷新</span>
      </el-button>
    </div>

    <el-table v-loading="loading" :data="data" size="small" stripe max-height="440">
      <el-table-column prop="orderNo" label="订单号" min-width="196" show-overflow-tooltip>
        <template #default="{ row }">
          <span class="mono-text">{{ row.orderNo }}</span>
        </template>
      </el-table-column>
      <el-table-column label="渠道" width="102">
        <template #default="{ row }">
          <span class="channel-cell">
            <AiProviderIcon v-if="row.payType === 'wechat' || row.payType === 'alipay'" :provider="row.payType" :size="14" />
            <span>{{ payChannelText(row.payType) }}</span>
          </span>
        </template>
      </el-table-column>
      <el-table-column label="实付 / 已退" width="128">
        <template #default="{ row }">
          <div class="amount-cell motion-tabular">
            <span>¥{{ formatMoney(row.amount, row.amountCents) }}</span>
            <span v-if="(row.refundedCents ?? 0) > 0" class="amount-refunded">
              已退 ¥{{ formatMoney(row.refundedAmount, row.refundedCents) }}
            </span>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="96">
        <template #default="{ row }">
          <el-tag :type="orderStatusTagType(row.status)" size="small" round>
            {{ orderStatusText(row.status) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="transactionId" label="第三方流水号" min-width="170" show-overflow-tooltip>
        <template #default="{ row }">
          <span class="mono-text">{{ row.transactionId || '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="createTime" label="下单时间" width="156" show-overflow-tooltip />
      <el-table-column label="操作" width="200" fixed="right">
        <template #default="{ row }">
          <div class="table-action-row">
            <el-button plain size="small" @click="$emit('detail', row)">详情</el-button>
            <el-button
              v-if="canEdit && (row.status === 'PENDING' || row.status === 'REFUNDING')"
              plain
              type="primary"
              size="small"
              :loading="syncingOrderNo === row.orderNo"
              @click="$emit('sync', row)"
            >
              {{ row.status === 'PENDING' ? '查单' : '同步' }}
            </el-button>
            <el-button
              v-if="canEdit && row.refundable"
              plain
              type="danger"
              size="small"
              @click="$emit('refund', row)"
            >
              退款
            </el-button>
          </div>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="暂无支付订单记录" :image-size="72" />
      </template>
    </el-table>

    <div class="pay-records-pagination">
      <el-pagination
        v-model:current-page="pagination.page"
        v-model:page-size="pagination.size"
        :total="pagination.total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        background
        @current-change="$emit('pageChange')"
        @size-change="$emit('sizeChange')"
      />
    </div>
  </el-dialog>
</template>

<script setup lang="ts">
import { Refresh } from '@element-plus/icons-vue'
import AiProviderIcon from '@/components/AiProviderIcon.vue'
import type { PayOrderRecord } from '@/types/config'

const visible = defineModel<boolean>('visible', { required: true })
const pagination = defineModel<{ page: number; size: number; total: number }>('pagination', { required: true })
const search = defineModel<{ orderNo: string; payType: string; status: string }>('search', { required: true })

defineProps<{
  canEdit: boolean
  loading: boolean
  data: PayOrderRecord[]
  syncingOrderNo: string
  payChannelText: (payType?: string) => string
  orderStatusText: (status?: string) => string
  orderStatusTagType: (status?: string) => 'success' | 'warning' | 'danger' | 'info' | 'primary'
  formatMoney: (amount?: string, cents?: number) => string
}>()

defineEmits<{
  opened: []
  search: []
  reset: []
  refresh: []
  pageChange: []
  sizeChange: []
  sync: [order: PayOrderRecord]
  refund: [order: PayOrderRecord]
  detail: [order: PayOrderRecord]
}>()
</script>

<style scoped>
.pay-records-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-bottom: var(--space-3);
}

.pay-records-pagination {
  display: flex;
  justify-content: flex-start;
  margin-top: var(--space-3);
}

.mono-text {
  font-family: var(--font-mono);
  font-size: var(--text-caption);
}

.channel-cell {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.amount-cell {
  display: flex;
  flex-direction: column;
  line-height: 1.35;
}

.amount-refunded {
  font-size: var(--text-caption);
  color: var(--color-danger);
}

.table-action-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.table-action-row .el-button + .el-button {
  margin-left: 0;
}
</style>
