<template>
  <SliderCaptcha
    v-model:show="riskChallengeState.visible"
    scene="risk"
    @success="onSuccess"
    @close="onClose"
  />
</template>

<script setup lang="ts">
import { SliderCaptcha } from '@/platform/iam'
import type { SliderVerifyPayload } from '@/platform/iam'
import { cancelRiskChallenge, resolveRiskChallenge, riskChallengeState } from '@/app/risk-challenge'

function onSuccess(payload: SliderVerifyPayload) {
  resolveRiskChallenge(payload.token)
}

function onClose() {
  cancelRiskChallenge()
}
</script>
