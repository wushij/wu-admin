<template>
  <el-dialog
    v-model="visible"
    title="发起原路退款"
    width="480px"
    :lock-scroll="false"
    :close-on-click-modal="false"
    destroy-on-close
  >
    <div v-if="order" class="refund-dialog-body">
      <div class="refund-order-summary">
        <div class="summary-row">
          <span class="summary-label">订单编号</span>
          <span class="summary-value mono-text">{{ order.orderNo }}</span>
        </div>
        <div class="summary-row">
          <span class="summary-label">支付渠道</span>
          <span class="summary-value">{{ payChannelText(order.payType) }}</span>
        </div>
        <div class="summary-row">
          <span class="summary-label">订单实付</span>
          <span class="summary-value motion-tabular">¥{{ formatMoney(order.amount, order.amountCents) }}</span>
        </div>
        <div class="summary-row">
          <span class="summary-label">剩余可退</span>
          <span class="summary-value summary-highlight motion-tabular">
            ¥{{ formatMoney(order.refundableAmount, order.refundableCents ?? order.amountCents) }}
          </span>
        </div>
      </div>

      <el-form label-position="top" @submit.prevent>
        <el-form-item label="退款金额（元）" required>
          <el-input
            v-model="form.refundAmount"
            class="refund-amount-input"
            placeholder="例如 0.01"
            clearable
            autocomplete="off"
          >
            <template #prefix>¥</template>
            <template #suffix>
              <el-button
                class="refund-full-btn"
                size="small"
                plain
                type="primary"
                @click="fillFullAmount"
              >
                全额
              </el-button>
            </template>
          </el-input>
        </el-form-item>
        <el-form-item label="退款原因">
          <el-input
            v-model="form.reason"
            type="textarea"
            :rows="3"
            maxlength="80"
            show-word-limit
            placeholder="请输入退款原因（不少于 2 字，最多 80 字）"
          />
        </el-form-item>
      </el-form>

      <el-alert
        type="warning"
        :closable="false"
        show-icon
        title="确认后将向微信支付/支付宝发起原路退款，资金退回后不可撤回。"
      />
    </div>

    <template #footer>
      <el-button :disabled="submitting" @click="visible = false">取消</el-button>
      <el-button type="danger" :loading="submitting" @click="$emit('confirm')">确认原路退款</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import type { PayOrderRecord } from '@/types/config'

const visible = defineModel<boolean>('visible', { required: true })
const form = defineModel<{ refundAmount: string; reason: string }>('form', { required: true })

const props = defineProps<{
  order: PayOrderRecord | null
  submitting: boolean
  payChannelText: (payType?: string) => string
  formatMoney: (amount?: string, cents?: number) => string
}>()

defineEmits<{
  confirm: []
}>()

function fillFullAmount() {
  if (!props.order) return
  form.value.refundAmount = props.formatMoney(
    props.order.refundableAmount,
    props.order.refundableCents ?? props.order.amountCents,
  )
}
</script>

<style scoped>
.refund-dialog-body {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.refund-order-summary {
  padding: var(--space-3) var(--space-4);
  background: var(--color-bg-subtle);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}

.refund-amount-input :deep(.el-input__wrapper) {
  border-radius: var(--radius-pill);
  padding-right: 4px;
}

.refund-amount-input :deep(.el-input__inner) {
  height: 30px;
}

.refund-amount-input :deep(.el-input__suffix) {
  gap: 0;
}

.refund-full-btn.el-button {
  flex-shrink: 0;
  height: 24px;
  margin-left: 4px;
  padding: 0 12px;
  border-radius: var(--radius-pill);
  font-size: var(--text-caption);
}

.summary-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  font-size: var(--text-body);
}

.summary-label {
  color: var(--color-text-secondary);
}

.summary-value {
  color: var(--color-text-primary);
  font-weight: 500;
}

.summary-highlight {
  color: var(--color-danger);
  font-weight: 600;
}

.mono-text {
  font-family: var(--font-mono);
  font-size: var(--text-caption);
}
</style>
