<template>
  <SliderCaptcha
    v-model:show="riskChallengeState.visible"
    scene="risk"
    @success="handleSuccess"
    @close="handleClose"
  />
</template>

<script setup lang="ts">
import { SliderCaptcha } from '@/platform/iam'
import {
  riskChallengeState,
  resolveRiskChallenge,
  cancelRiskChallenge,
} from '../risk-challenge'

function handleSuccess(payload: { token: string; offsetX: number }) {
  resolveRiskChallenge(payload.token)
}

function handleClose() {
  // 成功回调已提前清空 pendingPromise，此处仅在用户手动取消时生效
  cancelRiskChallenge()
}
</script>
