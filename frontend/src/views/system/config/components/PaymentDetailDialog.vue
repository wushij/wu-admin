<template>
  <el-dialog
    v-model="visible"
    title="订单与退款明细"
    width="680px"
    :lock-scroll="false"
  >
    <div v-loading="loading" class="detail-wrap">
      <template v-if="order">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="订单号" :span="2">
            <span class="mono-text">{{ order.orderNo }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="支付渠道">{{ payChannelText(order.payType) }}</el-descriptions-item>
          <el-descriptions-item label="订单状态">
            <el-tag :type="orderStatusTagType(order.status)" size="small" round>
              {{ orderStatusText(order.status) }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="实付金额">
            <span class="motion-tabular">¥{{ formatMoney(order.amount, order.amountCents) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="已退 / 可退">
            <span class="motion-tabular">
              ¥{{ formatMoney(order.refundedAmount, order.refundedCents) }}
              / ¥{{ formatMoney(order.refundableAmount, order.refundableCents) }}
            </span>
          </el-descriptions-item>
          <el-descriptions-item label="第三方交易号" :span="2">
            <span class="mono-text">{{ order.transactionId || '—' }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="创建时间">{{ order.createTime || '—' }}</el-descriptions-item>
          <el-descriptions-item label="支付时间">{{ order.paidTime || '—' }}</el-descriptions-item>
        </el-descriptions>

        <div class="detail-section-header">
          <span class="detail-section-title">退款记录明细</span>
          <div class="detail-section-actions">
            <el-button
              v-if="canEdit && (order.status === 'PENDING' || order.status === 'REFUNDING')"
              size="small"
              plain
              :loading="syncingOrderNo === order.orderNo"
              @click="$emit('syncOrder', order)"
            >
              刷新订单状态
            </el-button>
            <el-button
              v-if="canEdit && order.refundable"
              size="small"
              type="danger"
              plain
              @click="$emit('refund', order)"
            >
              发起原路退款
            </el-button>
          </div>
        </div>

        <el-table v-if="refunds.length" :data="refunds" size="small" stripe>
          <el-table-column prop="refundNo" label="退款单号" min-width="165" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="mono-text">{{ row.refundNo }}</span>
            </template>
          </el-table-column>
          <el-table-column label="金额" width="84">
            <template #default="{ row }">
              <span class="motion-tabular">¥{{ formatMoney(row.refundAmount, row.refundCents) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag :type="refundStatusTagType(row.status)" size="small" round>
                {{ refundStatusText(row.status) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="reason" label="原因 / 说明" min-width="140" show-overflow-tooltip>
            <template #default="{ row }">
              <span>{{ row.failMsg || row.reason || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="createTime" label="申请时间" width="146" show-overflow-tooltip />
          <el-table-column label="操作" width="88" fixed="right">
            <template #default="{ row }">
              <el-button
                v-if="canEdit && row.status === 'PROCESSING'"
                plain
                type="primary"
                size="small"
                :loading="refundActionLoadingNo === row.refundNo"
                @click="$emit('syncRefund', row)"
              >
                同步
              </el-button>
              <el-button
                v-else-if="canEdit && row.status === 'FAILED'"
                plain
                type="danger"
                size="small"
                :loading="refundActionLoadingNo === row.refundNo"
                @click="$emit('retryRefund', row)"
              >
                重试
              </el-button>
              <span v-else class="text-muted">—</span>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-else description="暂无退款记录" :image-size="56" />
      </template>
    </div>
  </el-dialog>
</template>

<script setup lang="ts">
import type { PayOrderRecord, PayRefundRecord } from '@/types/config'

const visible = defineModel<boolean>('visible', { required: true })

defineProps<{
  canEdit: boolean
  loading: boolean
  order: PayOrderRecord | null
  refunds: PayRefundRecord[]
  syncingOrderNo: string
  refundActionLoadingNo: string
  payChannelText: (payType?: string) => string
  orderStatusText: (status?: string) => string
  orderStatusTagType: (status?: string) => 'success' | 'warning' | 'danger' | 'info' | 'primary'
  refundStatusText: (status?: string) => string
  refundStatusTagType: (status?: string) => 'success' | 'warning' | 'danger' | 'info' | 'primary'
  formatMoney: (amount?: string, cents?: number) => string
}>()

defineEmits<{
  syncOrder: [order: PayOrderRecord]
  refund: [order: PayOrderRecord]
  syncRefund: [refund: PayRefundRecord]
  retryRefund: [refund: PayRefundRecord]
}>()
</script>

<style scoped>
.detail-wrap {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.detail-section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
}

.detail-section-title {
  font-size: var(--text-body);
  font-weight: 600;
  color: var(--color-text-primary);
}

.detail-section-actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
}

.mono-text {
  font-family: var(--font-mono);
  font-size: var(--text-caption);
}

.text-muted {
  color: var(--color-text-muted);
  font-size: var(--text-caption);
}
</style>
